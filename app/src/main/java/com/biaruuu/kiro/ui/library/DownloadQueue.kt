package com.biaruuu.kiro.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Downloads
import com.biaruuu.kiro.data.EpisodeTitles
import com.biaruuu.kiro.ui.components.KiroDialog
import com.biaruuu.kiro.ui.components.KiroMenu
import com.biaruuu.kiro.ui.components.KiroMenuItem
import com.biaruuu.kiro.ui.components.KiroToast
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.KiroBackground
import com.biaruuu.kiro.ui.theme.KiroBlue

private val QMuted = Color(0xFFA0A0A0)
private val QStrip = Color(0xFF141519)
private val QDivider = Color(0xFF242529)
private val QTrack = Color(0xFF3A3A3D)
private val QRed = Color(0xFFE94529)
private val QDeleteRed = Color(0xFFEE4325)

internal fun speedText(bps: Long): String = when {
    bps >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f MB/s", bps / 1_000_000.0)
    bps >= 1_000 -> "${bps / 1_000} KB/s"
    else -> "$bps B/s"
}

internal fun etaText(seconds: Long): String = when {
    seconds < 0 -> ""
    seconds < 60 -> "${seconds}s left"
    seconds < 3600 -> "${seconds / 60}m ${seconds % 60}s left"
    else -> "${seconds / 3600}h ${(seconds % 3600) / 60}m left"
}

/**
 * Strip above the Downloads grid: a progress ring with the number of running downloads, what is happening,
 * and a way into the queue page. Hidden when nothing is running or failed. (Guessed design, no reference.)
 */
@Composable
internal fun QueueBanner(onOpen: () -> Unit) {
    val queue by Downloads.queue.collectAsState()
    val active = queue.filter { it.active }
    val failed = queue.count { it.failed }
    if (active.isEmpty() && failed == 0) return
    val allPaused = active.isNotEmpty() && active.all { it.paused }
    val speed = active.sumOf { it.speed }
    val left = active.filter { it.downloading }.maxOfOrNull { it.secondsLeft } ?: -1L
    val titleSp = fitSp("Legendary Class", 105.5f, CrBody, FontWeight.Normal)
    val lineSp = fitSp("E1 • Dub Italiano | Sub", 119.5f, CrBody, FontWeight.Normal)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).background(QStrip)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                if (active.isNotEmpty()) {
                    val overall = (active.map { it.percent }.average().toFloat() / 100f).coerceIn(0.03f, 1f)
                    CircularProgressIndicator(
                        progress = { overall }, color = if (allPaused) QMuted else KiroBlue, trackColor = QTrack,
                        strokeWidth = 3.dp, modifier = Modifier.size(32.dp),
                    )
                    Text("${active.size}", color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                } else {
                    Text("!", color = QRed, fontFamily = CrBody, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                val head = when {
                    active.isEmpty() -> "$failed download${if (failed == 1) "" else "s"} failed"
                    allPaused -> "Downloads paused"
                    else -> "Downloading ${active.size} episode${if (active.size == 1) "" else "s"}"
                }
                Text(
                    head, color = if (active.isEmpty()) QRed else Color.White, fontFamily = CrBody, fontSize = titleSp, lineHeight = 20.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val sub = buildList {
                    if (speed > 0) add(speedText(speed))
                    if (left >= 0) add(etaText(left))
                    if (active.isNotEmpty() && failed > 0) add("$failed failed")
                }.joinToString(" • ")
                if (sub.isNotEmpty()) {
                    Text(sub, color = QMuted, fontFamily = CrBody, fontSize = lineSp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(painterResource(R.drawable.fluent_chevron_right_regular), null, tint = QMuted, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(QDivider))
    }
}

/** The Download Queue page (route "dq"). Guessed design in the same language as My Lists and History. */
@Composable
fun DownloadQueueScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val queue by Downloads.queue.collectAsState()
    val active = queue.filter { it.active }
    val allPaused = active.isNotEmpty() && active.all { it.paused }
    var cancelTarget by remember { mutableStateOf<Downloads.Item?>(null) }
    var cancelAll by remember { mutableStateOf(false) }
    var headerMenu by remember { mutableStateOf(false) }

    com.biaruuu.kiro.ui.theme.CrunchyrollType {
        Box(modifier.background(KiroBackground), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 700.dp).fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                ListsPageHeader(title = "Download Queue", back = true, onClose = onBack) {
                    if (queue.isNotEmpty()) {
                        Box(Modifier.size(48.dp)) {
                            Box(
                                Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { headerMenu = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                            KiroMenu(expanded = headerMenu, onDismiss = { headerMenu = false }, offset = DpOffset((-148).dp, 0.dp)) {
                                KiroMenuItem("Cancel All", QRed) { headerMenu = false; cancelAll = true }
                            }
                        }
                    }
                }
                if (queue.isEmpty()) {
                    ListsEmptyState(R.drawable.ic_empty_screen, "Nothing is downloading.", "Episodes you download will show up here.", null)
                } else {
                    // Summary row: 47 dp. Left: what is going on. Right: Pause All / Resume All (same style as Manage).
                    Row(Modifier.fillMaxWidth().height(47.dp).padding(start = 16.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        val speed = active.sumOf { it.speed }
                        val summary = buildList {
                            add("${queue.size} in queue")
                            if (speed > 0) add(speedText(speed))
                        }.joinToString(" • ")
                        Text(
                            summary, color = QMuted, fontFamily = CrBody, fontSize = fitSp("E1 • Dub Italiano | Sub", 119.5f, CrBody, FontWeight.Normal),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        if (active.isNotEmpty()) {
                            Text(
                                if (allPaused) "Resume All" else "Pause All", color = KiroBlue, fontFamily = CrBody, fontWeight = FontWeight.Bold,
                                fontSize = fitSp("Manage", 47.5f, CrBody, FontWeight.Bold),
                                modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    if (allPaused) Downloads.resumeAll(context) else Downloads.pauseAll(context)
                                },
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(QDivider))
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(queue, key = { _, d -> d.id }) { i, d ->
                            QueueRow(
                                d, position = queue.take(i + 1).count { it.active }, activeCount = active.size,
                                onCancel = { cancelTarget = d },
                            )
                        }
                    }
                }
            }
        }

        cancelTarget?.let { d ->
            KiroDialog(
                title = "Cancel download?",
                body = "Episode ${d.episode} of ${d.title} will stop downloading and what was saved will be deleted.",
                confirmLabel = "Remove", confirmColor = QDeleteRed,
                onCancel = { cancelTarget = null },
                onConfirm = {
                    Downloads.remove(context, d.animeId, d.episode)
                    cancelTarget = null
                    KiroToast.show("Download removed")
                },
            )
        }
        if (cancelAll) {
            KiroDialog(
                title = "Cancel all downloads?",
                body = "Everything in the queue will stop and what was saved will be deleted.",
                confirmLabel = "Remove All", confirmColor = QDeleteRed,
                onCancel = { cancelAll = false },
                onConfirm = {
                    queue.forEach { Downloads.remove(context, it.animeId, it.episode) }
                    cancelAll = false
                    KiroToast.show("Downloads removed")
                },
            )
        }
    }
}

@Composable
private fun QueueRow(d: Downloads.Item, position: Int, activeCount: Int, onCancel: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val pct = d.percent.toInt().coerceIn(0, 100)
    val seriesSp = fitSp("Overgeared", 64.5f, CrBody, FontWeight.Normal)
    val epSp = fitSp("Legendary Class", 105.5f, CrBody, FontWeight.Normal)
    val lineSp = fitSp("E1 • Dub Italiano | Sub", 119.5f, CrBody, FontWeight.Normal)
    val name = EpisodeTitles.clean(d.episodeTitle, d.episode) ?: EpisodeTitles.cached(d.animeId, d.episode) ?: "Episode ${d.episode}"
    val status = when {
        d.failed -> "Failed • tap to retry"
        d.paused -> "Paused • $pct%"
        d.queued -> "Queued • #$position"
        d.waitingForNetwork -> "Waiting for Wi-Fi"
        d.downloading -> buildList {
            add("Downloading"); add("$pct%")
            if (d.speed > 0) add(speedText(d.speed))
            etaText(d.secondsLeft).takeIf { it.isNotEmpty() }?.let { add(it) }
        }.joinToString(" • ")
        else -> "Starting…"
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 90.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (d.failed) Downloads.retry(context, d)
            },
    ) {
        Box(Modifier.width(160.dp).height(90.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF1B1B20))) {
            AsyncImage(
                model = d.thumb.ifEmpty { d.poster }.ifEmpty { null }, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
            if (!d.failed) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(QTrack))
                Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth((d.percent / 100f).coerceIn(0.02f, 1f)).height(3.dp)
                        .background(if (d.paused || d.queued || d.waitingForNetwork) QMuted else KiroBlue),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Spacer(Modifier.height(2.dp))
            Text(d.title, color = QMuted, fontFamily = CrBody, fontSize = seriesSp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(name, color = Color.White, fontFamily = CrBody, fontSize = epSp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                status, color = if (d.failed) QRed else if (d.downloading) KiroBlue else QMuted, fontFamily = CrBody,
                fontSize = lineSp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.requiredSize(40.dp).offset(x = 8.dp)) {
            Box(
                Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { menu = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = QMuted, modifier = Modifier.size(26.dp))
            }
            KiroMenu(expanded = menu, onDismiss = { menu = false }, offset = DpOffset((-156).dp, 0.dp)) {
                if (d.failed) {
                    KiroMenuItem("Retry") { menu = false; Downloads.retry(context, d) }
                } else {
                    KiroMenuItem(if (d.paused) "Resume" else "Pause") {
                        menu = false
                        if (d.paused) Downloads.resume(context, d.id) else Downloads.pause(context, d.id)
                    }
                    if (position > 1) KiroMenuItem("Download First") { menu = false; Downloads.prioritize(context, d.id) }
                    if (position > 1) KiroMenuItem("Move Up") { menu = false; Downloads.move(context, d.id, -1) }
                    if (position < activeCount) KiroMenuItem("Move Down") { menu = false; Downloads.move(context, d.id, 1) }
                }
                KiroMenuItem("Cancel Download", QRed) { menu = false; onCancel() }
            }
        }
    }
}
