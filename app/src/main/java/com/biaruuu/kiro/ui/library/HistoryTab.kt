package com.biaruuu.kiro.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.biaruuu.kiro.ui.components.fitSp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.WatchHistory
import com.biaruuu.kiro.data.WatchedStore
import com.biaruuu.kiro.ui.components.KiroMenu
import com.biaruuu.kiro.ui.components.KiroMenuItem
import com.biaruuu.kiro.ui.components.KiroShare
import com.biaruuu.kiro.ui.components.KiroToast
import com.biaruuu.kiro.ui.theme.KiroBlue
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand

private val HistoryRed = Color(0xFFE94529)
private val HistoryTeal = Color(0xFF2BBDBC)
private val HistorySurface = Color(0xFF242529)

/** The bar that replaces the bottom navigation while History is in Select mode. KiroApp draws it. */
object HistorySelect {
    class Bar(val count: Int, val onRemove: () -> Unit)

    val bar = mutableStateOf<Bar?>(null)
}

@Composable
fun HistorySelectBar(bar: HistorySelect.Bar) {
    Row(
        Modifier.fillMaxWidth().background(HistorySurface).navigationBarsPadding().height(56.dp).padding(start = 16.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val none = bar.count == 0
        val barSp = fitSp("Nothing is selected", 126f, FontFamily.Default, FontWeight.Normal)
        val removeSp = fitSp("Remove", 44.5f, FontFamily.Default, FontWeight.Medium)
        Text(
            if (none) "Nothing is selected" else if (bar.count == 1) "1 item selected" else "${bar.count} items selected",
            color = if (none) ListMuted else Color.White, fontFamily = FontFamily.Default, fontSize = barSp, modifier = Modifier.weight(1f),
        )
        Text(
            "Remove", color = if (none) ListMuted else HistoryRed, fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = removeSp,
            modifier = Modifier.clickable(
                enabled = !none, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = bar.onRemove,
            ).padding(vertical = 12.dp),
        )
    }
}

private fun key(e: WatchHistory.Entry) = "${e.animeId}:${e.episode}"

@Composable
internal fun HistoryTab(
    entries: List<WatchHistory.Entry>,
    dubIds: Set<Int>,
    active: Boolean,
    onChanged: () -> Unit,
    onPlay: (Int, Int) -> Unit,
    onOpenAnime: (Int) -> Unit,
    onBrowse: () -> Unit,
) {
    val context = LocalContext.current
    var selecting by remember { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<String>() }
    var manage by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    fun leave() { selecting = false; picked.clear() }

    fun removeAndUndo(gone: List<WatchHistory.Entry>) {
        if (gone.isEmpty()) return
        WatchHistory.removeMany(context, gone)
        onChanged()
        KiroToast.show(
            if (gone.size == 1) "Removed from history" else "${gone.size} items removed from history",
            KiroToast.Kind.Info, "Undo",
        ) { WatchHistory.restoreMany(context, gone); onChanged() }
    }

    // Select mode is local state: Back and Cancel only leave it. It also ends when another tab is shown or History empties.
    BackHandler(enabled = active && selecting) { leave() }
    LaunchedEffect(active, entries.isEmpty()) { if (!active || entries.isEmpty()) leave() }
    val selectedEntries = entries.filter { key(it) in picked }
    LaunchedEffect(selecting, picked.size, active) {
        HistorySelect.bar.value =
            if (active && selecting) HistorySelect.Bar(picked.size) { removeAndUndo(entries.filter { key(it) in picked }); leave() } else null
    }
    DisposableEffect(Unit) { onDispose { HistorySelect.bar.value = null } }

    if (entries.isEmpty()) {
        ListsEmptyState(
            R.drawable.ic_empty_screen, "Make history… with history.", "Start watching to fill this feed.", "Browse All",
            onButton = onBrowse, titleFit = 194f, subFit = 190f, gaps = Triple(23, 4, 29),
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        // ---- Manage / Cancel row: 48 dp between two #242529 dividers ----
        Box(Modifier.fillMaxWidth().height(48.dp)) {
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).width(80.dp).fillMaxHeight48()) {
                Text(
                    if (selecting) "Cancel" else "Manage", color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Bold,
                    fontSize = fitSp("Manage", 45.5f, CrBody, FontWeight.Bold),
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (selecting) leave() else manage = true
                        },
                )
                KiroMenu(expanded = manage, onDismiss = { manage = false }, offset = DpOffset((-116).dp, (-11.5).dp)) {
                    KiroMenuItem("Select") { manage = false; selecting = true }
                    KiroMenuItem("Clear History", HistoryRed) { manage = false; confirmClear = true }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(ListDivider))

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(entries, key = { key(it) }) { e ->
                HistoryCard(
                    e, dubbed = e.animeId in dubIds, selecting = selecting, selected = key(e) in picked,
                    onClick = {
                        if (selecting) { if (!picked.remove(key(e))) picked.add(key(e)) } else onPlay(e.animeId, e.episode)
                    },
                    onSeriesInfo = { onOpenAnime(e.animeId) },
                    onShare = { KiroShare.open(e.animeId, e.title, e.image ?: e.thumb) },
                    onRemove = { removeAndUndo(listOf(e)) },
                )
            }
        }
    }

    if (confirmClear) {
        Dialog(onDismissRequest = { confirmClear = false }) {
            val dTitle = fitSp("Clear Your History and", 217.5f, CrBrand, FontWeight.Bold)
            val dBody = fitSp("This will permanently delete your", 243f, CrBody, FontWeight.Normal)
            val dBtn = fitSp("Clear History", 86.5f, CrBody, FontWeight.Bold)
            Column(Modifier.width(294.dp).clip(RoundedCornerShape(4.dp)).background(HistorySurface).padding(top = 24.dp, bottom = 10.dp)) {
                Text(
                    "Clear Your History and Viewing Progress?", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                    fontSize = dTitle, lineHeight = 23.sp, modifier = Modifier.padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "This will permanently delete your entire History and reset your progress in all videos. This can't be undone.",
                    color = Color.White, fontFamily = CrBody, fontSize = dBody, lineHeight = 23.sp, modifier = Modifier.padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(26.dp))
                Row(Modifier.fillMaxWidth().padding(end = 9.dp), horizontalArrangement = Arrangement.End) {
                    Text(
                        "Cancel", color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Bold, fontSize = dBtn,
                        modifier = Modifier.clickable { confirmClear = false }.padding(8.dp),
                    )
                    Spacer(Modifier.width(11.dp))
                    Text(
                        "Clear History", color = KiroBlue, fontFamily = CrBody, fontWeight = FontWeight.Bold, fontSize = dBtn,
                        modifier = Modifier.clickable {
                            confirmClear = false
                            WatchHistory.clear(context)
                            onChanged()
                            KiroToast.show("Your history was cleared", KiroToast.Kind.Info)
                        }.padding(8.dp),
                    )
                }
            }
        }
    }
}

private fun Modifier.fillMaxHeight48() = this.height(48.dp)

@Composable
private fun HistoryCard(
    e: WatchHistory.Entry, dubbed: Boolean, selecting: Boolean, selected: Boolean,
    onClick: () -> Unit, onSeriesInfo: () -> Unit, onShare: () -> Unit, onRemove: () -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val watched = remember(e) {
        e.progress() >= 0.93f || e.episode in WatchedStore.watchedEpisodes(context, e.animeId)
    }
    val dim = selecting && !selected
    val seriesSp = fitSp("Overgeared", 64.5f, CrBody, FontWeight.Normal)
    val epSp = fitSp("Legendary Class", 105.5f, CrBody, FontWeight.Normal)
    val lineSp = fitSp("E1 • Dub Italiano | Sub", 119.5f, CrBody, FontWeight.Normal)
    val textAlpha = if (dim) 0.5f else 1f
    Column(
        Modifier.fillMaxWidth().height(167.5.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF1B1B20))) {
            AsyncImage(
                model = e.thumb ?: e.image, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (dim) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
            if (watched) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(end = 4.5.dp, bottom = 7.dp).height(17.5.dp)
                        .clip(RoundedCornerShape(1.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Watched", color = Color.White, fontFamily = CrBody, fontSize = fitSp("Watched", 41.5f, CrBody, FontWeight.Normal), maxLines = 1)
                }
            } else if (e.progress() > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(e.progress()).height(3.dp).background(KiroBlue))
            }
            if (selecting) {
                Box(
                    Modifier.padding(start = 4.dp, top = 4.dp).size(20.dp)
                        .background(if (selected) Color(0xFF001B1B) else Color.Black)
                        .border(BorderStroke(2.dp, if (selected) HistoryTeal else Color.White)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(painterResource(R.drawable.fluent_checkmark_regular), null, tint = HistoryTeal, modifier = Modifier.size(14.dp))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(77.5.dp)) {
            Text(
                e.title, color = Color(0xFFA0A0A0).copy(alpha = textAlpha), fontFamily = CrBody, fontSize = seriesSp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.offset(y = 2.5.dp).height(24.dp).fillMaxWidth().wrapCenter(),
            )
            Text(
                e.epTitle.ifBlank { "Episode ${e.episode}" }, color = Color.White.copy(alpha = textAlpha), fontFamily = CrBody, fontSize = epSp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.offset(y = 24.dp).height(24.dp).fillMaxWidth().wrapCenter(),
            )
            Text(
                if (dubbed) "E${e.episode} • Dub Filipino | Sub" else "E${e.episode} • Sub",
                color = Color(0xFFA0A0A0).copy(alpha = textAlpha), fontFamily = CrBody, fontSize = lineSp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.offset(y = 44.dp).height(24.dp).fillMaxWidth(0.82f).wrapCenter(),
            )
            Box(Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = 35.dp).size(40.dp)) {
                Box(
                    Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        if (!selecting) menu = true
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = Color(0xFFA0A0A0).copy(alpha = textAlpha), modifier = Modifier.size(24.dp))
                }
                KiroMenu(expanded = menu, onDismiss = { menu = false }, offset = DpOffset((-130).dp, 0.dp)) {
                    KiroMenuItem("Series Info") { menu = false; onSeriesInfo() }
                    KiroMenuItem("Share") { menu = false; onShare() }
                    KiroMenuItem("Remove from History", HistoryRed) { menu = false; onRemove() }
                }
            }
        }
    }
}

private fun Modifier.wrapCenter(): Modifier = this.then(Modifier.wrapContentHeight(Alignment.CenterVertically))
