package com.biaruuu.kiro.ui.wrapped

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Wrapped
import com.biaruuu.kiro.ui.components.KiroToast
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.KiroBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The full-screen feed: swipe up for the next page. [sample] shows made-up numbers. */
@Composable
fun WrappedStory(year: Int, sample: Boolean = false, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val prefs = remember { context.getSharedPreferences("kiro_wrapped", Context.MODE_PRIVATE) }
        var muted by remember { mutableStateOf(prefs.getBoolean("muted", false)) }
        var painter by remember { mutableStateOf<WrappedPainter?>(null) }
        var data by remember { mutableStateOf<Wrapped.Data?>(null) }
        var sharing by remember { mutableStateOf(false) }
        var visible by remember { mutableStateOf(true) }
        val sound = remember { WrappedSound(context, muted) }
        // With animations turned off in the phone's settings, each page appears already finished.
        val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }

        LaunchedEffect(year, sample) {
            val loaded = withContext(Dispatchers.IO) { if (sample) Wrapped.sample(year) else Wrapped.load(context, year) }
            val art = WrappedArt.load(context, loaded)
            painter = WrappedPainter(context, loaded, art)
            data = loaded
        }
        DisposableEffect(Unit) { onDispose { sound.release() } }
        // Music and animation stop when Kiro leaves the screen, including behind the share sheet.
        val owner = LocalLifecycleOwner.current
        DisposableEffect(owner) {
            val watcher = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) visible = false
                if (event == Lifecycle.Event.ON_RESUME) visible = true
            }
            owner.lifecycle.addObserver(watcher)
            onDispose { owner.lifecycle.removeObserver(watcher) }
        }

        val d = data
        val pages = remember(d) { d?.let { Page.of(it) }.orEmpty() }
        val pager = rememberPagerState { pages.size }
        val current = pager.currentPage
        // How far each page's animation has played. A page restarts when it is scrolled to.
        val clocks = remember(pages) { List(pages.size) { mutableFloatStateOf(0f) } }
        val running = pages.isNotEmpty() && visible && !sharing
        SideEffect {
            sound.muted = muted
            sound.playing = running
        }

        var cued by remember { mutableIntStateOf(0) }
        var shownPage by remember { mutableIntStateOf(-1) }
        LaunchedEffect(current, running, pages) {
            val page = pages.getOrNull(current) ?: return@LaunchedEffect
            val clock = clocks.getOrNull(current) ?: return@LaunchedEffect
            if (shownPage != current) {
                shownPage = current
                clock.floatValue = 0f
                cued = 0
            }
            if (!running) return@LaunchedEffect
            sound.playing = true
            val cues = page.card.cues(d ?: return@LaunchedEffect).sortedBy { it.first }
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                clock.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                last = now
                while (cued < cues.size && cues[cued].first <= clock.floatValue) sound.play(cues[cued++].second)
            }
        }

        var topHeight by remember { mutableIntStateOf(0) }
        var bottomHeight by remember { mutableIntStateOf(0) }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val ready = painter
            if (ready == null || pages.isEmpty()) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = KiroBlue)
                    Text("Getting your year ready…", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
                }
            } else {
                VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { number ->
                    val page = pages[number]
                    Canvas(Modifier.fillMaxSize()) {
                        val moment = if (still) Card.SETTLED else clocks[number].floatValue
                        drawIntoCanvas {
                            // Clipped, so effects never spill onto the page above or below.
                            val canvas = it.nativeCanvas
                            canvas.save()
                            canvas.clipRect(0f, 0f, this.size.width, this.size.height)
                            ready.draw(canvas, this.size.width, this.size.height, page, moment, topHeight.toFloat(), bottomHeight.toFloat())
                            canvas.restore()
                        }
                    }
                }
            }

            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().onSizeChanged { topHeight = it.height }
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically,
            ) {
                if (pages.size > 1) {
                    Text("${current + 1} / ${pages.size}", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(end = 4.dp))
                }
                Box(
                    Modifier.size(48.dp).clickable { muted = !muted; prefs.edit().putBoolean("muted", muted).apply() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(if (muted) R.drawable.fluent_speaker_mute_filled else R.drawable.fluent_speaker_filled),
                        if (muted) "Turn sound on" else "Turn sound off", tint = Color.White, modifier = Modifier.size(24.dp),
                    )
                }
                Box(Modifier.size(48.dp).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.fluent_dismiss_regular), "Close", tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }

            val page = pages.getOrNull(current)
            val canShare = painter != null && page != null && page.card != Card.EMPTY
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().onSizeChanged { bottomHeight = it.height },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                run {
                    val bounce = rememberInfiniteTransition(label = "swipe")
                    val lift by bounce.animateFloat(0f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "lift")
                    Text("︿  Swipe up", color = Color.White, fontSize = 12.sp, modifier = Modifier.graphicsLayer {
                        // Kept in place on the last page too, so the layout doesn't jump.
                        alpha = if (current < pages.lastIndex) 1f else 0f
                        translationY = -lift * 6.dp.toPx()
                    })
                }
                Box(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 480.dp).fillMaxWidth().height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (canShare) KiroBlue else Color(0xFF1C1D22))
                        .clickable(enabled = canShare && !sharing) {
                            val from = painter ?: return@clickable
                            val shown = page ?: return@clickable
                            sharing = true
                            scope.launch {
                                val picture = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
                                from.draw(android.graphics.Canvas(picture), 1080f, 1920f, shown, Card.SETTLED, forShare = true)
                                share(context, picture, year, current)
                                sharing = false
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (sharing) "Preparing…" else "Share this card", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** Saves the card as a PNG and hands it to the phone's share sheet, so any app that takes pictures can get it. */
private suspend fun share(context: Context, picture: Bitmap, year: Int, index: Int) {
    try {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            File(dir, "kiro-wrapped-$year-${index + 1}.png").also { f -> f.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "My $year Kiro Wrapped")
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, null))
    } catch (_: Exception) {
        KiroToast.show("Couldn't share the card", KiroToast.Kind.Error)
    }
}
