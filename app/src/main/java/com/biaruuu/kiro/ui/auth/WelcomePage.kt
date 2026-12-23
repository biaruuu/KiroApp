package com.biaruuu.kiro.ui.auth

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.Connectivity
import com.biaruuu.kiro.ui.components.approved
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

private const val WALL_SIZE = 18
private val SheetColor = Color(0xFF101114)

/** Genres kept off the sign-in screen, which anyone who opens the app sees. */
private val hiddenGenres = setOf("Ecchi", "Hentai")

/** Posters from the same public, disk-cached Home query the app uses, even during offline startup. */
@Composable
private fun welcomeShows(): List<Anime> {
    val context = LocalContext.current.applicationContext
    val online by Connectivity.online.collectAsStateWithLifecycle()
    var shows by remember { mutableStateOf(emptyList<Anime>()) }
    LaunchedEffect(online) {
        Connectivity.start(context)
        if (!online && shows.isNotEmpty()) return@LaunchedEffect
        try {
            val home = AniListRepository.loadHome()
            val all = (home.hero + home.sections.flatMap { it.items })
                .distinctBy { it.id }
                .filter { anime -> anime.posterUrl != null && anime.genres.none { it in hiddenGenres } }
            if (all.isNotEmpty()) shows = all
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // No cached Home feed yet. The Kiro brand and sign-in still work.
        }
    }
    return approved(shows).take(WALL_SIZE)
}

/** Loads the posters a few at a time, so the wall fills in instead of waiting for all of them. */
@Composable
private fun wallPosters(): List<Bitmap> {
    val context = LocalContext.current.applicationContext
    val urls = welcomeShows().mapNotNull { it.posterUrl }
    var posters by remember { mutableStateOf(emptyList<Bitmap>()) }
    LaunchedEffect(urls) {
        val loaded = ArrayList<Bitmap>()
        for (group in urls.chunked(6)) {
            loaded += coroutineScope {
                group.map { url ->
                    async {
                        val request = ImageRequest.Builder(context).data(url).allowHardware(false).size(320, 480).build()
                        ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                    }
                }.awaitAll().filterNotNull()
            }
            if (loaded.isNotEmpty()) posters = loaded.toList()
        }
    }
    return posters
}

/** Tilted columns of posters sliding up and down past each other, as in Kiro Wrapped. */
@Composable
private fun PosterWall(modifier: Modifier = Modifier) {
    val posters = wallPosters()
    val owner = LocalLifecycleOwner.current
    val seconds = remember { mutableFloatStateOf(0f) }
    // Only moves while the screen is showing, and not at all when the phone's animations are off.
    LaunchedEffect(owner) {
        if (!ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                seconds.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                last = now
            }
        }
    }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(posters.isNotEmpty()) { if (posters.isNotEmpty()) fade.animateTo(1f, tween(700)) }
    val shaders = remember(posters) { posters.map { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val matrix = remember { Matrix() }
    val box = remember { RectF() }
    Canvas(modifier) {
        if (posters.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        // About two and a half posters across a phone, never wider than 180 dp on a tablet.
        val cell = minOf(w / 2.6f, 180.dp.toPx())
        val tall = cell * 1.5f
        val gap = cell * 0.08f
        val step = tall + gap
        val spread = h * 0.2f // extra room so the tilt leaves no empty corners
        val columns = ((w + spread * 2f) / (cell + gap)).toInt() + 1
        val period = posters.size * step
        drawIntoCanvas { target ->
            val canvas = target.nativeCanvas
            canvas.save()
            canvas.rotate(-10f, w / 2f, h / 2f)
            paint.alpha = (fade.value * 255).toInt()
            for (column in 0 until columns) {
                val x = -spread + column * (cell + gap)
                val direction = if (column % 2 == 0) 1f else -1f
                val move = (seconds.floatValue * cell * 0.16f * direction).mod(period)
                var row = ((move - spread) / step).toInt() - 2
                while (true) {
                    val y = row * step - move
                    if (y > h + spread) break
                    val index = (row + column * 5).mod(posters.size)
                    val picture = posters[index]
                    val scale = maxOf(cell / picture.width, tall / picture.height)
                    matrix.setScale(scale, scale)
                    matrix.postTranslate(x + (cell - picture.width * scale) / 2f, y + (tall - picture.height * scale) / 2f)
                    shaders[index].setLocalMatrix(matrix)
                    paint.shader = shaders[index]
                    box.set(x, y, x + cell, y + tall)
                    canvas.drawRoundRect(box, cell * 0.08f, cell * 0.08f, paint)
                    row++
                }
            }
            paint.shader = null
            canvas.restore()
        }
    }
}

/** The big cat and name over the posters. */
@Composable
private fun WelcomeLogo(height: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    // Smaller on short screens so it never runs into the status bar or the sheet.
    val mark = (height * 0.34f).coerceIn(44.dp, 112.dp)
    val enter = remember { Animatable(if (ValueAnimator.areAnimatorsEnabled()) 0f else 1f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    Column(
        modifier.graphicsLayer {
            alpha = enter.value
            scaleX = 0.8f + 0.2f * enter.value
            scaleY = 0.8f + 0.2f * enter.value
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(R.drawable.ic_kiro_mark), null, Modifier.size(mark), tint = KiroBlue)
        Text("Kiro", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
            fontSize = (mark.value * 0.62f).sp, lineHeight = (mark.value * 0.74f).sp)
        if (height > 260.dp) {
            Text("Your anime, all in one place", Modifier.padding(horizontal = 16.dp), color = Color(0xFFE0E1E6),
                fontFamily = CrBody, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
        }
    }
}

/** The sign-in screen: a moving wall of posters, the Kiro logo, and a sheet with the sign-in buttons. */
@Composable
internal fun WelcomePage(ready: Boolean, panel: @Composable ColumnScope.() -> Unit) {
    val rise = remember { Animatable(if (ready || !ValueAnimator.areAnimatorsEnabled()) 1f else 0f) }
    LaunchedEffect(ready) { if (ready) rise.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val wide = maxWidth > maxHeight * 1.2f
        val fullHeight = maxHeight
        PosterWall(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(
            Brush.verticalGradient(0f to Color.Black.copy(alpha = .55f), .4f to Color.Black.copy(alpha = .45f), 1f to Color.Black.copy(alpha = .92f)),
        ))
        val sheet: @Composable (Modifier, RoundedCornerShape) -> Unit = { modifier, shape ->
            Column(
                modifier.graphicsLayer { translationY = (1f - rise.value) * size.height }
                    .clip(shape).background(SheetColor).verticalScroll(rememberScrollState())
                    .navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 10.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.padding(bottom = 16.dp).size(width = 40.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF3A3B42)))
                panel()
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { WelcomeLogo(fullHeight * 0.8f) }
                Box(Modifier.weight(1f).fillMaxHeight().padding(12.dp), contentAlignment = Alignment.Center) {
                    sheet(Modifier.widthIn(max = 460.dp).fillMaxWidth(), RoundedCornerShape(28.dp))
                }
            }
        } else {
            Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                // The logo takes what the sheet leaves; the sheet scrolls if it would leave less than this.
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    WelcomeLogo(maxHeight)
                }
                sheet(
                    Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = fullHeight * 0.72f),
                    RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                )
            }
        }
    }
}
