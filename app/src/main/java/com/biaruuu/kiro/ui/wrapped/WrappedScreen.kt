package com.biaruuu.kiro.ui.wrapped

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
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

/** The full-screen story. Tap right or left to move, hold to pause. [sample] shows made-up numbers. */
@Composable
fun WrappedStory(year: Int, sample: Boolean = false, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val prefs = remember { context.getSharedPreferences("kiro_wrapped", Context.MODE_PRIVATE) }
        var muted by remember { mutableStateOf(prefs.getBoolean("muted", false)) }
        var painter by remember { mutableStateOf<WrappedPainter?>(null) }
        var data by remember { mutableStateOf<Wrapped.Data?>(null) }
        var index by remember { mutableIntStateOf(0) }
        var held by remember { mutableStateOf(false) }
        var sharing by remember { mutableStateOf(false) }
        var visible by remember { mutableStateOf(true) }
        val time = remember { mutableFloatStateOf(0f) }
        val sound = remember { WrappedSound(context, muted) }
        // With animations turned off in the phone's settings, each card appears already finished.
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
        val cards = remember(d) { d?.let { Card.of(it) }.orEmpty() }
        val card = cards.getOrNull(index)
        val running = card != null && visible && !held && !sharing
        SideEffect {
            sound.muted = muted
            sound.playing = running
        }

        // The story's clock: moves the animation, plays each sound on time and turns the page.
        var cued by remember { mutableIntStateOf(0) }
        fun goTo(next: Int) {
            index = next
            time.floatValue = 0f
            cued = 0
        }
        LaunchedEffect(index, running, cards.size) {
            if (!running) return@LaunchedEffect
            sound.playing = true
            val shown = card ?: return@LaunchedEffect
            val cues = shown.cues(d ?: return@LaunchedEffect).sortedBy { it.first }
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                time.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                last = now
                while (cued < cues.size && cues[cued].first <= time.floatValue) sound.play(cues[cued++].second)
                // The last card stays until closed.
                if (time.floatValue >= shown.seconds && index < cards.lastIndex) {
                    goTo(index + 1)
                    break
                }
            }
        }

        var topHeight by remember { mutableIntStateOf(0) }
        var bottomHeight by remember { mutableIntStateOf(0) }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val ready = painter
            if (ready == null || card == null) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = KiroBlue)
                    Text("Getting your year ready…", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
                }
            } else {
                Canvas(
                    Modifier.fillMaxSize().pointerInput(cards.size) {
                        detectTapGestures(
                            onPress = { held = true; tryAwaitRelease(); held = false },
                            // Present so a long hold only pauses and does not count as a tap.
                            onLongPress = {},
                            onTap = { at ->
                                val next = if (at.x < this.size.width / 3f) maxOf(0, index - 1) else minOf(maxOf(0, cards.lastIndex), index + 1)
                                if (next != index) goTo(next)
                            },
                        )
                    },
                ) {
                    val moment = if (still) Card.SETTLED else time.floatValue
                    drawIntoCanvas {
                        ready.draw(it.nativeCanvas, this.size.width, this.size.height, card, moment, topHeight.toFloat(), bottomHeight.toFloat())
                    }
                }
            }

            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().onSizeChanged { topHeight = it.height }, horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(maxOf(1, cards.size)) { i ->
                        Box(
                            Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).drawBehind {
                                val part = when {
                                    i < index -> 1f
                                    i > index -> 0f
                                    else -> (time.floatValue / (cards.getOrNull(i)?.seconds ?: 1f)).coerceIn(0f, 1f)
                                }
                                drawRect(Color.White.copy(alpha = 0.3f))
                                drawRect(Color.White, size = this.size.copy(width = this.size.width * part))
                            },
                        )
                    }
                }
                Row(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.End) {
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
            }

            val canShare = painter != null && card != null && card != Card.EMPTY
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().onSizeChanged { bottomHeight = it.height }, contentAlignment = Alignment.Center) {
                Box(
                    Modifier.padding(16.dp).widthIn(max = 480.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp))
                        .background(if (canShare) KiroBlue else Color(0xFF1C1D22))
                        .clickable(enabled = canShare && !sharing) {
                            val from = painter ?: return@clickable
                            val shown = card ?: return@clickable
                            sharing = true
                            scope.launch {
                                val picture = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
                                from.draw(android.graphics.Canvas(picture), 1080f, 1920f, shown, Card.SETTLED, forShare = true)
                                share(context, picture, year, index)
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
