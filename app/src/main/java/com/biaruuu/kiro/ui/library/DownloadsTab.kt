package com.biaruuu.kiro.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Downloads
import com.biaruuu.kiro.ui.components.KiroDialog
import com.biaruuu.kiro.ui.components.KiroMenu
import com.biaruuu.kiro.ui.components.KiroMenuItem
import com.biaruuu.kiro.ui.components.KiroToast
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue

private val DlRed = Color(0xFFE94529)
private val DlDeleteRed = Color(0xFFEE4325)
private val DlTeal = Color(0xFF2BBDBC)
private val DlMuted = Color(0xFFA0A0A0)

/** One series in the Downloads grid: only the finished episodes count. */
private class DlSeries(val animeId: Int, val title: String, val poster: String, val count: Int, val newest: Long)

/**
 * My Lists > Downloads: a 2-column grid of series ("N Episodes"), newest download first.
 * Manage -> Select / Delete All Downloads; the ⋮ on a card opens or deletes that series.
 */
@Composable
internal fun DownloadsTab(
    active: Boolean,
    onOpenDownloads: (Int) -> Unit,
    onOpenQueue: () -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val items by Downloads.items.collectAsState()
    val series = remember(items) {
        items.filter { it.completed }.groupBy { it.animeId }.values
            .map { eps ->
                val f = eps.first()
                DlSeries(f.animeId, f.title, f.poster, eps.size, eps.maxOf { it.addedAt })
            }
            .sortedWith(compareByDescending<DlSeries> { it.newest }.thenBy { it.title })
    }
    var selecting by remember { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<Int>() }
    var manage by remember { mutableStateOf(false) }
    var deleteIds by remember { mutableStateOf<List<Int>?>(null) }

    fun leave() { selecting = false; picked.clear() }

    BackHandler(enabled = active && selecting) { leave() }
    LaunchedEffect(active, series.isEmpty()) { if (!active || series.isEmpty()) leave() }
    LaunchedEffect(selecting, picked.size, active) {
        if (active) {
            HistorySelect.bar.value =
                if (selecting) HistorySelect.Bar(picked.size) { deleteIds = picked.toList() } else null
        }
    }
    DisposableEffect(Unit) { onDispose { if (HistorySelect.bar.value != null && selecting) HistorySelect.bar.value = null } }

    Column(Modifier.fillMaxSize()) {
        QueueBanner(onOpenQueue)
        if (series.isEmpty()) {
            ListsEmptyState(R.drawable.ic_empty_screen, "No downloads yet.", "Download episodes to watch offline.", null)
        } else {
            // ---- Manage block: 51.5 dp from the tab divider to the first poster, no second divider ----
            // Manage ink: right edge 22.5 dp from the screen edge, vertical centre 27.5 dp below the tab divider.
            Box(Modifier.fillMaxWidth().height(51.5.dp)) {
                Box(Modifier.align(Alignment.TopEnd).padding(top = 17.5.dp, end = 21.5.dp).width(46.dp).height(20.dp)) {
                    Text(
                        if (selecting) "Cancel" else "Manage", color = KiroBlue, fontFamily = CrBody, fontWeight = FontWeight.Bold,
                        fontSize = fitSp("Manage", 42.5f, CrBody, FontWeight.Bold), lineHeight = 20.sp,
                        modifier = Modifier.align(Alignment.CenterEnd)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                if (selecting) leave() else manage = true
                            },
                    )
                    KiroMenu(expanded = manage, onDismiss = { manage = false }, offset = DpOffset((-150).dp, (-6).dp)) {
                        KiroMenuItem("Select") { manage = false; selecting = true }
                        KiroMenuItem("Delete All Downloads", DlRed) { manage = false; deleteIds = series.map { it.animeId } }
                    }
                }
            }

            val titleSp = fitSp("Jujutsu Kaisen", 94f, CrBody, FontWeight.Normal)
            val subSp = fitSp("2 Episodes", 63.5f, CrBody, FontWeight.Normal)
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(series, key = { it.animeId }) { s ->
                    DownloadCard(
                        s, titleSp, subSp, selecting = selecting, selected = s.animeId in picked,
                        onClick = {
                            if (selecting) { if (!picked.remove(s.animeId)) picked.add(s.animeId) } else onOpenDownloads(s.animeId)
                        },
                        onOpen = { onOpenDownloads(s.animeId) },
                        onDelete = { deleteIds = listOf(s.animeId) },
                    )
                }
            }
        }
    }

    deleteIds?.let { ids ->
        KiroDialog(
            title = "Delete downloads?",
            body = if (ids.size == 1) "All downloaded episodes of this series will be deleted from your phone."
                else "All downloaded episodes of these ${ids.size} series will be deleted from your phone.",
            confirmLabel = "Delete", confirmColor = DlDeleteRed,
            onCancel = { deleteIds = null },
            onConfirm = {
                ids.forEach { Downloads.removeSeries(context, it) }
                deleteIds = null
                leave()
                onChanged()
                KiroToast.show("Downloads deleted")
            },
        )
    }
}

@Composable
private fun DownloadCard(
    s: DlSeries, titleSp: androidx.compose.ui.unit.TextUnit, subSp: androidx.compose.ui.unit.TextUnit,
    selecting: Boolean, selected: Boolean, onClick: () -> Unit, onOpen: () -> Unit, onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val dim = selecting && !selected
    val alpha = if (dim) 0.5f else 1f
    Column(
        Modifier.fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        // 2:3 poster (reference 242 x 361 px at 1.379 px/dp)
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp)).background(Color(0xFF1B1B20))) {
            AsyncImage(model = s.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (dim) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
            if (selecting) {
                Box(
                    Modifier.padding(start = 4.dp, top = 4.dp).size(20.dp)
                        .background(if (selected) Color(0xFF001B1B) else Color.Black)
                        .border(BorderStroke(2.dp, if (selected) DlTeal else Color.White)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(painterResource(R.drawable.fluent_checkmark_regular), null, tint = DlTeal, modifier = Modifier.size(14.dp))
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            s.title, color = Color.White.copy(alpha = alpha), fontFamily = CrBody, fontSize = titleSp, lineHeight = 20.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().height(20.dp),
        )
        Spacer(Modifier.height(5.5.dp))
        Box(Modifier.fillMaxWidth().height(20.dp)) {
            Text(
                "${s.count} ${if (s.count == 1) "Episode" else "Episodes"}", color = DlMuted.copy(alpha = alpha), fontFamily = CrBody,
                fontSize = subSp, lineHeight = 20.sp, maxLines = 1, modifier = Modifier.align(Alignment.CenterStart),
            )
            // ⋮ centre is 15.6 dp from the card's right edge
            Box(Modifier.align(Alignment.CenterEnd).offset(x = 4.4.dp).requiredSize(40.dp)) {
                Box(
                    Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        if (!selecting) menu = true
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = DlMuted.copy(alpha = alpha), modifier = Modifier.size(23.dp))
                }
                KiroMenu(expanded = menu, onDismiss = { menu = false }, offset = DpOffset((-130).dp, 0.dp)) {
                    KiroMenuItem("Open") { menu = false; onOpen() }
                    KiroMenuItem("Delete Downloads", DlRed) { menu = false; onDelete() }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
