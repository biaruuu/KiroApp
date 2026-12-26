package com.biaruuu.kiro.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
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
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.Catalog
import com.biaruuu.kiro.data.Connectivity
import com.biaruuu.kiro.ui.components.TitleCardArt
import com.biaruuu.kiro.ui.components.approved
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

private const val WALL_SIZE = 30
/** The longest the loading screen waits for the posters before showing the sign-in buttons anyway. */
private const val LOADING_LIMIT_MS = 12_000L
/** A little under five card widths, so five posters show across a phone. */
private const val COLUMNS_ACROSS = 4.7f
private val SheetColor = Color(0xFF101114)

/** Genres kept off the sign-in screen, which anyone who opens the app sees. */
private val hiddenGenres = setOf("Ecchi", "Hentai")

/** The finished wall, so going to Log In and back shows the same posters. */
private var wallCache: List<Bitmap> = emptyList()

/** Posters from the same public, disk-cached Home query the app uses, even during offline startup. */
@Composable
private fun welcomeShows(): List<Anime> {
    val context = LocalContext.current.applicationContext
    val online by Connectivity.online.collectAsStateWithLifecycle()
    var shows by remember { mutableStateOf(emptyList<Anime>()) }
    LaunchedEffect(online) {
        Connectivity.start(context)
        if (!online && shows.isNotEmpty()) return@LaunchedEffect
        if (shows.isNotEmpty()) return@LaunchedEffect
        try {
            val home = withTimeoutOrNull(4_000L) { Catalog.homeContent().firstOrNull { it != null } }
                ?: AniListRepository.loadHome()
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

/**
 * Builds all the poster cards (art plus title logo), then hands them over together: adding them a few at a time
 * made every tile on the wall change picture. Cards are made at the size they are shown, so they stay sharp.
 */
@Composable
private fun wallPosters(progress: (Float) -> Unit): List<Bitmap> {
    val context = LocalContext.current.applicationContext
    var posters by remember { mutableStateOf(wallCache) }
    if (posters.isNotEmpty()) return posters
    val shows = welcomeShows()
    LaunchedEffect(shows.isNotEmpty()) {
        if (shows.isEmpty()) return@LaunchedEffect
        val metrics = context.resources.displayMetrics
        val width = minOf(metrics.widthPixels / COLUMNS_ACROSS, 170f * metrics.density).toInt().coerceIn(300, 480)
        val gate = Semaphore(8)
        var finished = 0
        val loaded = coroutineScope {
            shows.map { anime ->
                async {
                    gate.withPermit {
                        // Kiro's database first, then TMDB, the same as the details page.
                        val meta = try {
                            withTimeoutOrNull(3_000L) { AniListRepository.tmdbMeta(anime) }
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            null
                        }
                        val card = withTimeoutOrNull(6_000L) {
                            TitleCardArt.card(context, meta, anime.posterUrl, anime.displayTitle, width)
                        }
                        finished++
                        progress(finished / shows.size.toFloat())
                        card
                    }
                }
            }.awaitAll().filterNotNull()
        }
        if (loaded.isNotEmpty()) {
            wallCache = loaded
            posters = loaded
        }
    }
    return posters
}

/** Tilted columns of posters sliding up and down past each other, as in Kiro Wrapped. */
@Composable
private fun PosterWall(posters: List<Bitmap>, modifier: Modifier = Modifier) {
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
        // Five across a phone; on a tablet the cards stop growing at 170 dp and more columns appear.
        val cell = minOf(w / COLUMNS_ACROSS, 170.dp.toPx())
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
                val move = (seconds.floatValue * cell * 0.26f * direction).mod(period)
                var row = ((move - spread) / step).toInt() - 2
                while (true) {
                    val y = row * step - move
                    if (y > h + spread) break
                    val index = (row + column * 7).mod(posters.size)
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

/** The Kiro cat breathing inside a turning blue ring, with how much of the poster wall is ready. */
@Composable
private fun WelcomeLoading(progress: Float) {
    val moving = remember { ValueAnimator.areAnimatorsEnabled() }
    val loop = rememberInfiniteTransition(label = "loading")
    val turn by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "turn")
    val breathe by loop.animateFloat(0.92f, 1.04f, infiniteRepeatable(tween(850, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    val shown by animateFloatAsState(progress, tween(250), label = "progress")
    Column(
        // Takes every touch, so nothing behind it can be pressed by accident.
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(148.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val line = 4.dp.toPx()
                val inset = line / 2f
                val ring = Size(size.width - line, size.height - line)
                drawCircle(KiroBlue.copy(alpha = .16f), radius = (size.minDimension - line) / 2f, style = Stroke(line))
                drawArc(KiroBlue, if (moving) turn - 90f else -90f, 90f, false, Offset(inset, inset), ring,
                    style = Stroke(line, cap = StrokeCap.Round))
            }
            Icon(
                painterResource(R.drawable.ic_kiro_mark), null,
                Modifier.size(84.dp).graphicsLayer {
                    val scale = if (moving) breathe else 1f
                    scaleX = scale
                    scaleY = scale
                },
                tint = KiroBlue,
            )
        }
        Text("Kiro", Modifier.padding(top = 18.dp), color = Color.White, fontFamily = CrBrand,
            fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp)
        Text("Loading your anime…", Modifier.padding(top = 6.dp), color = Color(0xFFB5B6BC),
            fontFamily = CrBody, fontSize = 14.sp, lineHeight = 20.sp)
        Box(Modifier.padding(top = 18.dp).width(180.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF242529))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(shown.coerceIn(0f, 1f)).background(KiroBlue))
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
        // A soft dark patch keeps the logo readable over bright posters.
        modifier.background(Brush.radialGradient(listOf(Color.Black.copy(alpha = .8f), Color.Transparent))).padding(24.dp).graphicsLayer {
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
    val rise = remember { Animatable(if ((ready && wallCache.isNotEmpty()) || !ValueAnimator.areAnimatorsEnabled()) 1f else 0f) }
    var progress by remember { mutableFloatStateOf(0f) }
    val posters = wallPosters { progress = it }
    var waitedEnough by remember { mutableStateOf(false) }
    LaunchedEffect(ready) {
        if (ready) {
            delay(LOADING_LIMIT_MS)
            waitedEnough = true
        }
    }
    // The page appears with its posters in place; a slow or missing connection never keeps anyone out.
    val loaded = posters.isNotEmpty() || waitedEnough
    LaunchedEffect(ready, loaded) { if (ready && loaded) rise.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val wide = maxWidth > maxHeight * 1.2f
        val fullHeight = maxHeight
        PosterWall(posters, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(
            Brush.verticalGradient(0f to Color.Black.copy(alpha = .35f), .45f to Color.Black.copy(alpha = .3f), 1f to Color.Black.copy(alpha = .88f)),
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
        AnimatedVisibility(!loaded, enter = EnterTransition.None, exit = fadeOut(tween(450))) {
            WelcomeLoading(progress)
        }
    }
}
