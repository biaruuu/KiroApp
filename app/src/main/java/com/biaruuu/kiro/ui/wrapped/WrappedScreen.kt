package com.biaruuu.kiro.ui.wrapped

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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

private const val CARD_MS = 6000

/** The full-screen story. Tap right or left to move, hold to pause. [sample] shows made-up numbers. */
@Composable
fun WrappedStory(year: Int, sample: Boolean = false, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var data by remember { mutableStateOf<Wrapped.Data?>(null) }
        var posters by remember { mutableStateOf<List<Bitmap?>>(emptyList()) }
        var index by remember { mutableIntStateOf(0) }
        var held by remember { mutableStateOf(false) }
        var sharing by remember { mutableStateOf(false) }
        LaunchedEffect(year, sample) {
            val loaded = withContext(Dispatchers.IO) { if (sample) Wrapped.sample(year) else Wrapped.load(context, year) }
            posters = WrappedCards.posters(context, loaded)
            data = loaded
        }

        Column(
            Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val d = data
            val cards = remember(d) { d?.let { WrappedCards.cards(it) }.orEmpty() }
            val card = cards.getOrNull(index)
            val progress = remember(index, cards.size) { Animatable(0f) }
            // The last card stays until closed.
            LaunchedEffect(index, held, cards.size) {
                if (!held && index < cards.lastIndex) {
                    progress.animateTo(1f, tween((CARD_MS * (1f - progress.value)).toInt(), easing = LinearEasing))
                    index++
                }
            }

            Row(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(maxOf(1, cards.size)) { i ->
                    Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.25f))) {
                        val fill = if (i < index || index == cards.lastIndex) 1f else if (i == index) progress.value else 0f
                        Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(Color.White))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(48.dp).padding(end = 4.dp), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.size(48.dp).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.fluent_dismiss_regular), "Close", tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }

            val bitmap = remember(d, card, posters) { if (d != null && card != null) WrappedCards.draw(context, card, d, posters) else null }
            Box(
                Modifier.weight(1f).fillMaxWidth().pointerInput(cards.size) {
                    detectTapGestures(
                        onPress = { held = true; tryAwaitRelease(); held = false },
                        // Present so a long hold only pauses and does not count as a tap.
                        onLongPress = {},
                        onTap = { at ->
                            index = if (at.x < size.width / 3f) maxOf(0, index - 1) else minOf(maxOf(0, cards.lastIndex), index + 1)
                        },
                    )
                },
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap == null) CircularProgressIndicator(color = KiroBlue)
                else Crossfade(bitmap, label = "wrapped card") { shown ->
                    Image(shown.asImageBitmap(), contentDescription = "Kiro Wrapped card", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                }
            }

            val canShare = bitmap != null && card != WrappedCards.Card.EMPTY
            Box(
                Modifier.padding(16.dp).widthIn(max = 480.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp))
                    .background(if (canShare) KiroBlue else Color(0xFF1C1D22))
                    .clickable(enabled = canShare && !sharing) {
                        val picture = bitmap ?: return@clickable
                        sharing = true
                        scope.launch {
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
