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
import com.biaruuu.kiro.data.ShowStatus
import com.biaruuu.kiro.data.WatchHistory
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
    val saved: Boolean,
    val status: String?,
    val watchedAt: Long,
    val subtitle: String,
)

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
            map[e.id] = WatchRow(e.id, e.title, e.posterUrl, e.addedAt, e.score, true, ShowStatus.get(context, e.id), byId[e.id]?.updatedAt ?: 0L, subtitleFor(e.id))
        }
        ShowStatus.ALL.forEach { s ->
            ShowStatus.entries(context, s).forEach { e ->
                if (!map.containsKey(e.id)) {
                    map[e.id] = WatchRow(e.id, e.title, e.posterUrl, e.addedAt, e.score, false, s, byId[e.id]?.updatedAt ?: 0L, subtitleFor(e.id))
                }
            }
        }
        map.values.toList()
    }
    val sortKey = remember(viewVersion) { LibraryPrefs.sort(context) }
    val order = remember(viewVersion) { LibraryPrefs.order(context) }
    val filter = remember(viewVersion) { LibraryPrefs.filter(context) }
    val shown = remember(rows, sortKey, order, filter) {
        val filtered = rows.filter {
            when (filter) {
                0 -> true
                1 -> it.saved
                else -> it.status == ShowStatus.ALL[filter - 2]
            }
        }
        when (sortKey) {
            LibraryPrefs.SORT_WATCHED -> filtered.sortedByDescending { it.watchedAt }.let { if (order == 1) it.reversed() else it }
            LibraryPrefs.SORT_ADDED -> filtered.sortedByDescending { it.addedAt }.let { if (order == 1) it.reversed() else it }
            LibraryPrefs.SORT_ALPHA -> filtered.sortedBy { it.title.lowercase() }.let { if (order == 1) it.reversed() else it }
            LibraryPrefs.SORT_RATING -> filtered.sortedByDescending { it.score }.let { if (order == 1) it.reversed() else it }
            else -> filtered.sortedByDescending { maxOf(it.addedAt, it.watchedAt) }
        }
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
        // ---- Tabs ----
        Row(
            Modifier.fillMaxWidth().height(48.dp).horizontalScroll(rememberScrollState()).padding(start = 7.5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TabNames.forEachIndexed { i, label ->
                val selected = pager.currentPage == i
                Box(
                    Modifier.fillMaxHeight().clickable { scope.launch { pager.animateScrollToPage(i) } }.padding(horizontal = 8.5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = if (selected) Color.White else ListMuted, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = tabSp, maxLines = 1)
                    if (selected) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(KiroBlue))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(ListDivider))

        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            when (page) {
                TAB_WATCHLIST -> {
                    if (shown.isEmpty()) {
                        if (rows.isEmpty()) {
                            ListsEmptyState(R.drawable.ic_empty_screen, "Your Watchlist needs some love.", "Let's fill it up with awesome anime.", "Browse All", onButton = onBrowse)
                        } else {
                            ListsEmptyState(R.drawable.ic_empty_screen, "Nothing matches this filter.", "Try a different filter.", "Change filter", onButton = { onOpenRoute("ls:filter") })
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(LibraryPrefs.sortTitles[sortKey], color = Color.White, fontFamily = CrBody, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp).weight(1f))
                                Box(Modifier.size(38.dp).clickable { onOpenRoute("ls:sort") }, contentAlignment = Alignment.Center) {
                                    Icon(painterResource(R.drawable.ic_sort_bars), "Sort", tint = Color.White, modifier = Modifier.size(24.dp))
                                }
                                Box(Modifier.size(32.dp).clickable { onOpenRoute("ls:filter") }, contentAlignment = Alignment.Center) {
                                    Icon(
                                        painterResource(R.drawable.ic_sliders), "Filter",
                                        tint = if (filter != 0) KiroBlue else Color.White, modifier = Modifier.size(24.dp),
                                    )
                                }
                                Spacer(Modifier.width(5.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                items(shown, key = { it.id }) { r ->
                                    val removeFromWatchlist = {
                                        MyListStore.remove(context, r.id)
                                        ShowStatus.clear(context, r.id)
                                        version++
                                        KiroToast.show("Removed from Watchlist")
                                    }
                                    PosterRow(
                                        title = r.title, poster = r.poster, subtitle = r.subtitle,
                                        chips = if (r.id in dubIds) "Subtitled | FIL Dub" else "Subtitled",
                                        saved = r.saved,
                                        onHeart = {
                                            if (!com.biaruuu.kiro.data.CloudSync.allowed(context)) {
                                                com.biaruuu.kiro.data.CloudSync.requireLogin(context)
                                            } else {
                                                MyListStore.setSaved(context, r.id, r.title, r.poster, r.score, !r.saved)
                                                version++
                                                KiroToast.show(if (r.saved) "Removed from Watchlist" else "Added to Watchlist")
                                            }
                                        },
                                        menu = listOf(
                                            MenuAction("Open") { onOpenAnime(r.id) },
                                            MenuAction("Remove from Watchlist") { removeFromWatchlist() },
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
                                    chips = if (e.animeId in dubIds) "Subtitled | FIL Dub" else "Subtitled",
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
                                        chips = null,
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
