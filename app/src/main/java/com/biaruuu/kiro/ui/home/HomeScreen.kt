package com.biaruuu.kiro.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.asPaddingValues
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.ui.components.AnimeRow
import com.biaruuu.kiro.ui.components.ErrorState
import com.biaruuu.kiro.ui.components.RankedRow
import com.biaruuu.kiro.ui.components.HomeSkeleton
import com.biaruuu.kiro.ui.theme.LocalDimens

@Composable
fun HomeScreen(
    listState: LazyListState,
    onAnimeClick: (Anime) -> Unit,
    onPlay: (Anime) -> Unit,
    onContinue: (Int, Int) -> Unit,
    onNotifications: () -> Unit,
    onSchedule: () -> Unit = {},
    onSearch: () -> Unit = {},
    modifier: Modifier = Modifier,
    hasUnread: Boolean = false,
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val moreRows by viewModel.more.collectAsStateWithLifecycle()
    val dims = LocalDimens.current
    val history = rememberWatchHistory()

    // "Because you watched ..." rows, from what was watched most recently.
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val watchedVersion by com.biaruuu.kiro.data.WatchedStore.version.collectAsState()
    // The single latest thing watched or finished decides the recommendations.
    val seeds = remember(history, watchedVersion) {
        val recent = ArrayList<Triple<Long, Int, String>>()
        history.take(2).forEach { recent.add(Triple(it.updatedAt, it.animeId, it.title)) }
        com.biaruuu.kiro.data.WatchedStore.completed(appContext).take(1).forEach { recent.add(Triple(it.at, it.id, it.title)) }
        recent.sortedByDescending { it.first }.map { it.second to it.third }.distinctBy { it.first }
    }
    // Tagalog Dubbed: the Filipino dub library kept in the admin panel.
    val dubShows by com.biaruuu.kiro.data.TagalogDub.shows.collectAsState()
    LaunchedEffect(Unit) { com.biaruuu.kiro.data.TagalogDub.warm() }
    var because by remember { mutableStateOf<List<com.biaruuu.kiro.data.BecauseYouWatched.Row>>(emptyList()) }
    LaunchedEffect(seeds) {
        because = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.biaruuu.kiro.data.BecauseYouWatched.load(appContext, seeds)
        }
    }

    when (val current = state) {
        HomeUiState.Loading -> HomeSkeleton(modifier = modifier)

        is HomeUiState.Error -> ErrorState(
            message = current.message,
            onRetry = viewModel::load,
            modifier = modifier,
        )

        is HomeUiState.Success -> Box(modifier = modifier.fillMaxSize()) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val hazeState = remember { HazeState() }
        val blurOn = remember { !com.biaruuu.kiro.data.CrashLog.blurDisabled(appContext) }
        val favouriteIds = remember(history, watchedVersion) {
            val ids = HashSet<Int>()
            com.biaruuu.kiro.data.MyListStore.all(appContext).forEach { ids.add(it.id) }
            history.forEach { ids.add(it.animeId) }
            ids
        }
        // Row models, in the order Crunchyroll shows them: trending, latest, top picks, Filipino dubs, then the rest.
        val rows = remember(current, moreRows, dubShows, because, favouriteIds) {
            val out = ArrayList<HomeRow>()
            val main = current.content.sections
            val extra = moreRows
            val trending = main.firstOrNull()
            val latest = extra.firstOrNull { it.title == "Latest Releases" }
            val used = HashSet<String>()
            fun add(title: String, key: String, items: List<Anime>, ranked: Boolean = false) {
                if (items.isNotEmpty() && used.add(key)) out.add(HomeRow(key, title, items, ranked))
            }
            if (trending != null) add(rowTitle(trending.title), trending.title, trending.items, trending.isRanked)
            if (latest != null) add(rowTitle(latest.title), latest.title, latest.items)
            val pool = (main + extra).flatMap { it.items }.distinctBy { it.id }
            add("Top Picks for You", "top-picks", topPicks(pool, favouriteIds, main.firstOrNull { it.title == "Popular Right Now" }?.items.orEmpty()))
            add("Filipino Dubs Now on Kiro", "tagalog-dubbed", dubShows)
            because.forEach { add(it.title, "by:" + it.title, it.items) }
            (main + extra).forEach { add(rowTitle(it.title), it.title, it.items, it.isRanked && it !== trending) }
            out
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().then(if (blurOn) Modifier.hazeSource(state = hazeState) else Modifier),
            contentPadding = PaddingValues(
                top = if (current.content.hero.isEmpty()) WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HomeTopBarHeight else 0.dp,
                bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(dims.rowSpacing),
        ) {
            if (current.content.hero.isNotEmpty()) {
                item(key = "hero", contentType = "hero") {
                    HeroCarousel(heroes = current.content.hero, onPlay = onPlay)
                }
            }
            if (history.isNotEmpty()) {
                item(key = "continue", contentType = "continue") {
                    ContinueWatchingRow(items = history, onContinue = onContinue)
                }
            }
            items(rows, key = { it.key }, contentType = { "row" }) { row ->
                AnimeRow(title = row.title, items = row.items, onAnimeClick = onAnimeClick)
            }
        }
        // Transparent over the hero, solid black once the page has scrolled past most of it.
        val solidBar by remember(listState) {
            derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > with(density) { 260.dp.toPx() } }
        }
        HomeTopBar(
            solid = solidBar,
            onSchedule = onSchedule,
            onNotifications = onNotifications,
            onSearch = onSearch,
            hasUnread = hasUnread,
            hazeState = hazeState,
            blur = blurOn,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        }
    }
}

private class HomeRow(val key: String, val title: String, val items: List<Anime>, val ranked: Boolean)

/** Section names as they read on the home page. */
private fun rowTitle(title: String): String = when (title) {
    "Trending Now" -> "Trending Anime on Kiro"
    "Latest Releases" -> "Latest Releases on Kiro"
    "Popular Right Now" -> "Popular on Kiro"
    "Airing This Season" -> "New Episodes on Kiro"
    else -> title
}

/**
 * "Top Picks for You": titles from the loaded rows that share the most genres with what the user saved or
 * watched. Without any such history it falls back to what is popular.
 */
private fun topPicks(pool: List<Anime>, likedIds: Set<Int>, popular: List<Anime>): List<Anime> {
    val liked = pool.filter { it.id in likedIds }
    if (liked.isEmpty()) return popular
    val weight = HashMap<String, Int>()
    liked.forEach { a -> a.genres.forEach { g -> weight[g] = (weight[g] ?: 0) + 1 } }
    val ranked = pool.filter { it.id !in likedIds }
        .map { a -> a to a.genres.sumOf { weight[it] ?: 0 } }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .map { it.first }
        .take(20)
    // Saved titles lead the row, like the reference, followed by the closest matches.
    return (liked.take(3) + ranked).distinctBy { it.id }.ifEmpty { popular }
}

/** A slim row of section names under the banner: tap one to jump there; the one in view is highlighted. */
@Composable
private fun SectionChips(anchors: List<Pair<String, Int>>, listState: LazyListState, onJump: (Int) -> Unit) {
    if (anchors.size < 2) return
    val dims = LocalDimens.current
    val active by remember(listState) {
        derivedStateOf {
            val first = listState.firstVisibleItemIndex
            anchors.lastOrNull { it.second <= first + 1 }?.second ?: -1
        }
    }
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = PaddingValues(horizontal = dims.gutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(anchors.size, key = { anchors[it].first }) { i ->
            val (name, index) = anchors[i]
            val on = index == active
            Box(
                Modifier
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .background(if (on) Color.White else com.biaruuu.kiro.ui.theme.KiroSurface)
                    .clickable { onJump(index) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                androidx.compose.material3.Text(
                    name, color = if (on) Color.Black else Color.White.copy(alpha = 0.78f), fontSize = 13.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, maxLines = 1,
                )
            }
        }
    }
}
