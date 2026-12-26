package com.biaruuu.kiro.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.biaruuu.kiro.data.*
import com.biaruuu.kiro.ui.components.ErrorState
import com.biaruuu.kiro.ui.components.HomeSkeleton
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.search.BrowseCard
import com.biaruuu.kiro.ui.search.CardActions
import com.biaruuu.kiro.ui.search.rememberCardActions
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

@Composable
fun HomeScreen(
    listState: LazyListState,
    onAnimeClick: (Anime) -> Unit,
    visible: Boolean,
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
    val latest by viewModel.latest.collectAsStateWithLifecycle()
    val recentHistory = com.biaruuu.kiro.ui.components.permitted(rememberWatchHistory(visible), { it.animeId })

    // "Because you watched ..." rows, from what was watched most recently.
    val appContext = LocalContext.current
    val watchedVersion by WatchedStore.version.collectAsStateWithLifecycle()
    val watched = remember(watchedVersion) { WatchedStore.watchedByTitle(appContext) }
    val history = remember(recentHistory, watched) {
        recentHistory.filter { it.canResume() && it.episode !in watched[it.animeId].orEmpty() }.distinctBy { it.animeId }
    }
    // The single latest thing watched or finished decides the recommendations.
    val seeds = remember(history, watchedVersion) {
        val recent = ArrayList<Triple<Long, Int, String>>()
        history.take(2).forEach { recent.add(Triple(it.updatedAt, it.animeId, it.title)) }
        com.biaruuu.kiro.data.WatchedStore.completed(appContext).take(1).forEach { recent.add(Triple(it.at, it.id, it.title)) }
        recent.sortedByDescending { it.first }.map { it.second to it.third }.distinctBy { it.first }
    }
    // Tagalog Dubbed: the Filipino dub library kept in the admin panel.
    val dubShows by TagalogDub.shows.collectAsStateWithLifecycle()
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
            val density = LocalDensity.current
            val hazeState = remember { HazeState() }
            val blurOn = remember { !CrashLog.blurDisabled(appContext) }
            val dubIds = remember(dubShows) { dubShows.mapTo(HashSet()) { it.id } }
            val actions = rememberCardActions(onAnimeClick, onContinue, dubIds)
            val started = remember(history, watchedVersion) {
                watched.keys + history.map { it.animeId }
            }
            val rows = remember(current, moreRows, latest, dubShows, because, started, history, actions.inList) {
                val out = ArrayList<HomeRow>()
                val main = current.content.sections
                val sections = main + moreRows
                val pool = sections.flatMap { it.items }.distinctBy { it.id }
                val liked = started + actions.inList
                val weights = liked.mapNotNull { AnimeCache.get(it) }.flatMap { it.genres }.groupingBy { it }.eachCount()
                val popularIds = main.firstOrNull { it.title == "Popular Right Now" }?.items.orEmpty().map { it.id }.toSet()
                val binge = pool.filter { it.status == "FINISHED" && it.episodes > 1 && it.id !in started }
                    .sortedByDescending { anime ->
                        anime.averageScore + anime.genres.sumOf { weights[it] ?: 0 }.coerceAtMost(20) +
                            (if (anime.id in popularIds) 5 else 0)
                    }
                    .take(16)
                val fresh = (latest + pool.filter { it.status == "RELEASING" })
                    .distinctBy { it.id }.filter { it.id !in started }
                // Interleave genres without reshuffling when Home recomposes.
                val variety = fresh.filterNot { a -> binge.any { it.id == a.id } }.distinctBy { it.genres.firstOrNull() }
                fun add(key: String, title: String, shows: List<Anime>) {
                    if (shows.isNotEmpty()) out.add(HomeRow(key, title, shows.distinctBy { it.id }))
                }
                val trending = main.firstOrNull { it.title == "Trending Now" }?.items.orEmpty()
                add("trending", "Trending Anime on Kiro", trending)
                add("latest", "Latest Releases on Kiro", latest)
                add("fil", "Filipino Dubs Now on Kiro", dubShows)
                add("binge", "Binge-worthy Anime For You", binge)
                add("new", "Start Something New", (variety + fresh).distinctBy { it.id }.take(16))
                if (history.isNotEmpty()) out.add(HomeRow("continue", "Continue Watching", emptyList()))
                add("picks", "Top Picks for You", topPicks(pool, liked,
                    main.firstOrNull { it.title == "Popular Right Now" }?.items.orEmpty()))
                because.forEach { add("by:" + it.title, it.title, it.items) }
                sections.filterNot { it.title in setOf("Trending Now", "Binge-worthy Anime", "Start Something New") }
                    .forEach { add(it.title, rowTitle(it.title), it.items) }
                out.distinctBy { it.key }
            }
            val heroes = com.biaruuu.kiro.ui.components.approved(current.content.hero.distinctBy { it.id }).take(6)
            val allowed = com.biaruuu.kiro.ui.components.approved(rows.flatMap { it.items }.distinctBy { it.id }).mapTo(HashSet()) { it.id }
            val safeRows = rows.mapNotNull { row ->
                val filtered = row.items.filter { it.id in allowed }
                if (row.key == "continue" || filtered.isNotEmpty()) HomeRow(row.key,row.title,filtered) else null
            }
            val heroVisible by remember(listState, visible) {
                derivedStateOf { visible && listState.firstVisibleItemIndex == 0 && !listState.isScrollInProgress }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().then(if (blurOn) Modifier.hazeSource(state = hazeState) else Modifier),
                contentPadding = PaddingValues(
                    top = if (heroes.isEmpty()) WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HomeTopBarHeight else 0.dp,
                    bottom = 40.dp,
                ),
            ) {
                if (heroes.isNotEmpty()) {
                    item(key = "hero", contentType = "hero") {
                        Column {
                            HeroCarousel(heroes, current.content.aired, history, actions, heroVisible, onContinue)
                            Spacer(Modifier.height(30.dp))
                        }
                    }
                }
                items(safeRows, key = { it.key }, contentType = { "row" }) { row ->
                    HomeShelf(row, actions, history, onContinue)
                }
            }
            val range = with(density) { 104.dp.toPx() }
            HomeTopBar(
                opacity = {
                    if (heroes.isEmpty() || listState.firstVisibleItemIndex > 0) 1f
                    else (listState.firstVisibleItemScrollOffset / range).coerceIn(0f, 1f)
                },
                onSchedule = onSchedule, onNotifications = onNotifications, onSearch = onSearch,
                hasUnread = hasUnread, hazeState = hazeState, blur = blurOn,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

private class HomeRow(val key: String, val title: String, val items: List<Anime>)

@Composable
private fun HomeShelf(row: HomeRow, actions: CardActions, history: List<WatchHistory.Entry>, play: (Int, Int) -> Unit) {
    val heading = fitSp("Binge-worthy Anime For You", 249f, CrBrand, FontWeight.Bold)
    val title = fitSp("Attack on Titan", 98f, CrBody, FontWeight.Normal)
    val chip = fitSp("EN", 14.5f, CrBody, FontWeight.Normal)
    Column {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(43.dp).padding(bottom = 8.dp),
            contentAlignment = Alignment.CenterStart) {
            Text(row.title, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = heading,
                lineHeight = 24.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (row.key == "continue") {
                items(history, key = { it.animeId }) { entry ->
                    Column(Modifier.width(180.dp).clickable { play(entry.animeId, entry.episode) }.padding(bottom = 16.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF242529))) {
                            AsyncImage(entry.thumb ?: entry.image, entry.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(entry.progress()).height(3.dp).background(KiroBlue))
                        }
                        Text("E${entry.episode} · ${entry.title}", Modifier.padding(top = 8.dp), color = Color.White,
                            fontFamily = CrBody, fontSize = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else {
                items(row.items, key = { it.id }) { anime ->
                    Box(Modifier.width(140.dp)) {
                        BrowseCard(a = anime, subtitle = null, inList = anime.id in actions.inList,
                            dubbed = anime.id in actions.dubIds, actions = actions,
                            titleSp = title, subtitleSp = 12.sp, chipSp = chip)
                    }
                }
            }
        }
    }
}

/** Section names as they read on the home page. */
private fun rowTitle(title: String): String = when (title) {
    "Trending Now" -> "Trending Anime on Kiro"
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
