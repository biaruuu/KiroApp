package com.biaruuu.kiro.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.MyListStore
import com.biaruuu.kiro.data.WatchHistory
import com.biaruuu.kiro.ui.components.KiroShare
import com.biaruuu.kiro.ui.components.KiroToast
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import kotlinx.coroutines.launch

private val TabNames = listOf("Watchlist", "Kirolists", "History", "Downloads")
private const val TAB_WATCHLIST = 0
private const val TAB_KIROLISTS = 1
private const val TAB_HISTORY = 2
private const val TAB_DOWNLOADS = 3

private class WatchRow(
    val id: Int,
    val title: String,
    val poster: String,
    val addedAt: Long,
    val score: Int,
    val fav: Boolean,
    val format: String,
    val updated: Long,
    val watchedAt: Long,
    val subtitle: String,
)

private fun Modifier.androidx_onPlaced(f: (Float, Float) -> Unit): Modifier =
    this.onGloballyPositioned { f(it.positionInRoot().x, it.size.width.toFloat()) }

private class Confirm(val title: String, val body: String, val action: String, val onConfirm: () -> Unit)

/**
 * My Lists: Watchlist, Kirolists, History and Downloads. Sort, filter and the Kirolist pages open as full pages
 * through [onOpenRoute] ("ls:sort", "ls:filter", "kl:create", "kl:rename:ID", "kl:open:ID").
 */
@Composable
fun LibraryScreen(
    onOpenAnime: (Int) -> Unit,
    onContinue: (animeId: Int, episode: Int) -> Unit,
    refreshKey: Int,
    modifier: Modifier = Modifier,
    onOpenDownloads: (Int) -> Unit = {},
    openDownloadsKey: Int = 0,
    onOpenRoute: (String) -> Unit = {},
    onSearch: () -> Unit = {},
    onBrowse: () -> Unit = {},
) {
    val context = LocalContext.current
    val pager = rememberPagerState(pageCount = { TabNames.size })
    // The offline banner (and starting offline) lands here on the Downloads tab.
    LaunchedEffect(openDownloadsKey) { if (openDownloadsKey > 0) pager.scrollToPage(TAB_DOWNLOADS) }
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var showQueue by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    val cloud by com.biaruuu.kiro.data.CloudSync.version.collectAsState()
    val watchedVersion by com.biaruuu.kiro.data.WatchedStore.version.collectAsState()
    val viewVersion by LibraryPrefs.version.collectAsState()
    val dubShows by com.biaruuu.kiro.data.TagalogDub.shows.collectAsState()
    val dubIds = remember(dubShows) { dubShows.map { it.id }.toSet() }

    val history = remember(refreshKey, version, cloud) { WatchHistory.all(context) }
    val rows = remember(refreshKey, version, cloud, watchedVersion) {
        val byId = history.associateBy { it.animeId }
        val map = LinkedHashMap<Int, WatchRow>()
        fun subtitleFor(id: Int): String {
            val h = byId[id]
            return when {
                com.biaruuu.kiro.data.WatchedStore.isCompleted(context, id) -> "Rewatch: E1"
                h != null -> "Resume Watching: E${h.episode}"
                else -> "Start Watching: E1"
            }
        }
        MyListStore.all(context).forEach { e ->
            map[e.id] = WatchRow(e.id, e.title, e.posterUrl, e.addedAt, e.score, e.fav, e.format, e.updated, byId[e.id]?.updatedAt ?: 0L, subtitleFor(e.id))
        }
        map.values.toList()
    }
    val sortKey = remember(viewVersion) { LibraryPrefs.sort(context) }
    val order = remember(viewVersion) { LibraryPrefs.order(context) }
    val filters = remember(viewVersion) { LibraryPrefs.filters(context) }
    val shown = remember(rows, sortKey, order, filters, dubIds) {
        val filtered = rows.filter {
            (!filters.favoritesOnly || it.fav) &&
                when (filters.type) {
                    1 -> it.format != "MOVIE"
                    2 -> it.format == "MOVIE"
                    else -> true
                } &&
                when (filters.language) {
                    1 -> it.id !in dubIds
                    2 -> it.id in dubIds
                    else -> true
                }
        }
        fun <T : Comparable<T>> List<WatchRow>.newest(key: (WatchRow) -> T) =
            sortedByDescending(key).let { if (order == 1) it.reversed() else it }
        when (sortKey) {
            LibraryPrefs.UPDATED -> filtered.newest { if (it.updated > 0L) it.updated else it.addedAt }
            LibraryPrefs.WATCHED -> filtered.newest { it.watchedAt }
            LibraryPrefs.ADDED -> filtered.newest { it.addedAt }
            LibraryPrefs.ALPHA -> filtered.sortedBy { it.title.lowercase() }.let { if (order == 1) it.reversed() else it }
            else -> filtered.sortedByDescending { maxOf(it.addedAt, it.watchedAt, it.updated) }
        }
    }

    // Titles saved before 1.0.57 do not know if they are a movie or when AniList last updated them: fetch it once.
    LaunchedEffect(rows.size, cloud) {
        val missing = rows.filter { it.format.isEmpty() || it.updated == 0L }.map { it.id }
        if (missing.isEmpty()) return@LaunchedEffect
        val got = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.biaruuu.kiro.data.AniListExtra.meta(missing)
        } ?: return@LaunchedEffect
        if (got.isEmpty()) return@LaunchedEffect
        val ids = got.keys.toIntArray()
        MyListStore.applyMeta(context, ids, Array(ids.size) { got.getValue(ids[it]).first }, LongArray(ids.size) { got.getValue(ids[it]).second })
        version++
    }

    val titleSp = fitSp("My Lists", 79.5f, CrBrand, FontWeight.Bold)
    val tabSp = fitSp("Watchlist", 55f, CrBrand, FontWeight.Bold)

    Column(modifier = modifier.statusBarsPadding()) {
        // ---- Header ----
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("My Lists", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = titleSp, modifier = Modifier.padding(start = 16.dp).weight(1f))
            Box(Modifier.size(48.dp).clickable(onClick = onSearch), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.fluent_search_regular), "Search", tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(4.dp))
        }
        // ---- Tabs: each box is exactly its text + 17 dp; the blue line slides under the selected one and sits on the divider ----
        val density = androidx.compose.ui.platform.LocalDensity.current
        val lefts = remember { androidx.compose.runtime.mutableStateListOf(0f, 0f, 0f, 0f) }
        val widths = remember { androidx.compose.runtime.mutableStateListOf(0f, 0f, 0f, 0f) }
        val cur = pager.currentPage
        val frac = pager.currentPageOffsetFraction
        val target = (if (frac > 0f) cur + 1 else if (frac < 0f) cur - 1 else cur).coerceIn(0, TabNames.lastIndex)
        val p = kotlin.math.abs(frac).coerceIn(0f, 1f)
        val lineX = androidx.compose.ui.util.lerp(lefts[cur], lefts[target], p)
        val lineW = androidx.compose.ui.util.lerp(widths[cur], widths[target], p)
        var tabsRootX by remember { mutableFloatStateOf(0f) }
        Box(Modifier.fillMaxWidth().onGloballyPositioned { tabsRootX = it.positionInRoot().x }) {
            Column {
                Row(
                    Modifier.fillMaxWidth().height(48.dp).horizontalScroll(rememberScrollState()).padding(start = 7.5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TabNames.forEachIndexed { i, label ->
                        val selected = cur == i
                        Box(
                            Modifier.fillMaxHeight()
                                .androidx_onPlaced { l, w -> lefts[i] = l; widths[i] = w }
                                .clickable { scope.launch { pager.animateScrollToPage(i) } }.padding(horizontal = 8.5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, color = if (selected) Color.White else ListMuted, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = tabSp, maxLines = 1)
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(ListDivider))
            }
            Box(
                Modifier.align(Alignment.BottomStart)
                    .offset { androidx.compose.ui.unit.IntOffset((lineX - tabsRootX).roundToInt(), 0) }
                    .width(with(density) { lineW.toDp() })
                    .height(2.dp).background(KiroBlue),
            )
        }

        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            when (page) {
                TAB_WATCHLIST -> {
                    if (rows.isEmpty()) {
                        ListsEmptyState(R.drawable.ic_empty_screen, "Your Watchlist needs some love.", "Let's fill it up with awesome anime.", "Browse All", onButton = onBrowse)
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(LibraryPrefs.option(sortKey).title, color = Color.White, fontFamily = CrBody, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp).weight(1f))
                                Box(Modifier.size(38.dp).clickable { onOpenRoute("ls:sort") }, contentAlignment = Alignment.Center) {
                                    Icon(painterResource(R.drawable.ic_sort_bars), "Sort", tint = Color.White, modifier = Modifier.size(24.dp))
                                }
                                Box(Modifier.size(32.dp).clickable { onOpenRoute("ls:filter") }, contentAlignment = Alignment.Center) {
                                    Icon(
                                        painterResource(R.drawable.ic_sliders), "Filter",
                                        tint = if (filters.active) KiroBlue else Color.White, modifier = Modifier.size(24.dp),
                                    )
                                }
                                Spacer(Modifier.width(5.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            if (shown.isEmpty()) {
                                ListsEmptyState(
                                    R.drawable.ic_empty_screen, "No results", "Try changing your filters.", "Reset filters",
                                    onButton = { LibraryPrefs.saveFilters(context, LibraryPrefs.Filters()) },
                                )
                            } else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                items(shown, key = { it.id }) { r ->
                                    val removeFromWatchlist = {
                                        MyListStore.remove(context, r.id)
                                        version++
                                        KiroToast.show("Removed from Watchlist")
                                    }
                                    var heart by remember(r.id, r.fav) { mutableStateOf(r.fav) }
                                    PosterRow(
                                        modifier = Modifier.animateItem(),
                                        title = r.title, poster = r.poster, subtitle = r.subtitle,
                                        dubbed = r.id in dubIds,
                                        saved = heart,
                                        onHeart = {
                                            val now = !heart
                                            MyListStore.setFavorite(context, r.id, now)
                                            heart = now
                                            KiroToast.show(if (now) "Added to Favorites" else "Removed from Favorites")
                                        },
                                        menu = listOf(
                                            MenuAction("Remove from Watchlist") { removeFromWatchlist() },
                                            MenuAction("Series Info") { onOpenAnime(r.id) },
                                            MenuAction("Share") { KiroShare.open(r.id, r.title, r.poster) },
                                        ),
                                        onLongClick = {
                                            confirm = Confirm("Remove from Watchlist?", "\"${r.title}\" will be removed from your Watchlist.", "Remove") { removeFromWatchlist() }
                                        },
                                        onClick = { onOpenAnime(r.id) },
                                    )
                                }
                            }
                        }
                    }
                }

                TAB_KIROLISTS -> KirolistsTab(
                    onOpen = { onOpenRoute("kl:open:$it") },
                    onCreate = { onOpenRoute("kl:create") },
                    onRename = { onOpenRoute("kl:rename:$it") },
                )

                TAB_HISTORY -> {
                    if (history.isEmpty()) {
                        ListsEmptyState(R.drawable.ic_empty_screen, "Nothing watched yet.", "Episodes you watch will show up here.", null)
                    } else {
                        LazyColumn(contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(history, key = { it.animeId }) { e ->
                                PosterRow(
                                    title = e.title, poster = e.image ?: e.thumb ?: "",
                                    subtitle = "Resume Watching: E${e.episode}",
                                    dubbed = e.animeId in dubIds,
                                    menu = listOf(
                                        MenuAction("Open") { onOpenAnime(e.animeId) },
                                        MenuAction("Remove from history") {
                                            WatchHistory.remove(context, e.animeId)
                                            version++
                                            KiroToast.show("Removed from history")
                                        },
                                    ),
                                    onClick = { onOpenAnime(e.animeId) },
                                )
                            }
                        }
                    }
                }

                else -> {
                    val downloads by com.biaruuu.kiro.data.Downloads.items.collectAsState()
                    val groups = remember(downloads) { downloads.groupBy { it.animeId }.values.toList() }
                    Column(Modifier.fillMaxSize()) {
                        QueueBanner { showQueue = true }
                        if (groups.isEmpty()) {
                            ListsEmptyState(R.drawable.ic_empty_screen, "No downloads yet.", "Download episodes to watch offline.", null)
                        } else {
                            LazyColumn(contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                items(groups, key = { it.first().animeId }) { eps ->
                                    val first = eps.first()
                                    PosterRow(
                                        title = first.title, poster = first.poster,
                                        subtitle = "${eps.size} ${if (eps.size == 1) "Episode" else "Episodes"} • ${sizeLabel(eps.sumOf { it.bytes })}",
                                        dubbed = null,
                                        menu = listOf(
                                            MenuAction("Open") { onOpenDownloads(first.animeId) },
                                            MenuAction("Delete downloads") {
                                                confirm = Confirm("Delete downloads?", "All downloaded episodes of \"${first.title}\" will be deleted from your phone.", "Delete") {
                                                    com.biaruuu.kiro.data.Downloads.removeSeries(context, first.animeId)
                                                    version++
                                                    KiroToast.show("Downloads deleted")
                                                }
                                            },
                                        ),
                                        onClick = { onOpenDownloads(first.animeId) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQueue) DownloadQueueSheet(onDismiss = { showQueue = false })

    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = Color(0xFF26262B),
            title = { Text(c.title, color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.SemiBold, fontSize = 18.sp) },
            text = { Text(c.body, color = ListSoft, fontFamily = CrBody, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { c.onConfirm(); confirm = null }) {
                    Text(c.action, color = DeleteRed, fontFamily = CrBody, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel", color = Color.White, fontFamily = CrBody) } },
        )
    }
}

private fun sizeLabel(bytes: Long): String =
    if (bytes >= 1_000_000_000L) String.format(java.util.Locale.US, "%.1f GB", bytes / 1e9)
    else String.format(java.util.Locale.US, "%d MB", (bytes / 1_000_000L).coerceAtLeast(if (bytes > 0) 1 else 0))
