package com.biaruuu.kiro.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biaruuu.kiro.ui.components.TitleArtPoster
import androidx.compose.ui.graphics.StrokeCap
import com.biaruuu.kiro.ui.library.HistoryTeal
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.CloudSync
import com.biaruuu.kiro.data.MyListStore
import com.biaruuu.kiro.data.NewEpisode
import com.biaruuu.kiro.data.SearchHistory
import com.biaruuu.kiro.data.SortOrder
import com.biaruuu.kiro.data.TagalogDub
import com.biaruuu.kiro.data.WatchHistory
import com.biaruuu.kiro.data.WatchedStore
import com.biaruuu.kiro.ui.components.ErrorState
import com.biaruuu.kiro.ui.components.KiroMenu
import com.biaruuu.kiro.ui.components.KiroMenuItem
import com.biaruuu.kiro.ui.components.KiroShare
import com.biaruuu.kiro.ui.components.KiroToast
import com.biaruuu.kiro.ui.components.MarkWatched
import com.biaruuu.kiro.ui.components.MessageState
import com.biaruuu.kiro.ui.components.SearchSkeleton
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.library.ListDivider
import com.biaruuu.kiro.ui.library.ListMuted
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Lets other screens (Home, My Lists) ask the Browse tab to open straight into search. */
object BrowseSignals {
    val pendingSearch = MutableStateFlow(false)
}

private val BrowseTabs = listOf("All Anime", "Simulcasts", "Anime Genres")
private val TileSurface = Color(0xFF141519)

/** What a card's ⋮ menu can do. */
internal class CardActions(
    val inList: Set<Int>,
    val dubIds: Set<Int>,
    val open: (Anime) -> Unit,
    val toggleList: (Anime) -> Unit,
    val watchNow: (Anime) -> Unit,
    val share: (Anime) -> Unit,
    val mark: (Anime, Boolean) -> Unit,
    val isCompleted: (Anime) -> Boolean,
)

@Composable
internal fun rememberCardActions(
    onAnimeClick: (Anime) -> Unit,
    onPlay: (Int, Int) -> Unit,
    dubIds: Set<Int>,
    refreshKey: Int = 0,
): CardActions {
    val context = LocalContext.current
    var listVersion by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val unsubscribe = MyListStore.observe(context) { listVersion++ }
        onDispose { unsubscribe.run() }
    }
    val inList = remember(refreshKey, listVersion) { MyListStore.all(context).map { it.id }.toSet() }

    return CardActions(
        inList = inList,
        dubIds = dubIds,
        open = onAnimeClick,
        toggleList = { a ->
            if (!CloudSync.allowed(context)) {
                CloudSync.requireLogin(context)
            } else {
                val now = MyListStore.toggle(context, a)
                KiroToast.show(if (now) "Added to Watchlist" else "Removed from Watchlist")
            }
        },
        watchNow = { a ->
            var ep = WatchHistory.all(context).firstOrNull { it.animeId == a.id }?.episode ?: 0
            if (ep <= 0) {
                val seen = WatchedStore.watchedEpisodes(context, a.id)
                ep = 1
                while (ep in seen && (a.episodes <= 0 || ep < a.episodes)) ep++
            }
            onPlay(a.id, ep)
        },
        share = { a -> KiroShare.open(a.id, a.displayTitle, a.posterUrl) },
        mark = { a, completed ->
            if (completed) {
                WatchedStore.clear(context, a.id)
                KiroToast.show("${a.displayTitle} marked as unwatched.")
            } else {
                MarkWatched.series(context, a.id, a.displayTitle, a.posterUrl ?: "")
            }
        },
        isCompleted = { a -> WatchedStore.isCompleted(context, a.id) },
    )
}

/**
 * Browse: All Anime (2-column poster grid with Sort / Filter pages), Simulcasts (airing now) and Anime Genres.
 * The search icon opens the search field with recents and suggestions.
 */
@Composable
fun BrowseScreen(
    gridState: LazyGridState,
    onAnimeClick: (Anime) -> Unit,
    onPlay: (Int, Int) -> Unit,
    onOpenRoute: (String) -> Unit,
    refreshKey: Int,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sim by viewModel.simulcasts.collectAsStateWithLifecycle()
    val dubAll by TagalogDub.shows.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { TagalogDub.warm() }
    val dubIds = remember(dubAll) { dubAll.map { it.id }.toSet() }

    val actions = rememberCardActions(onAnimeClick, onPlay, dubIds, refreshKey)

    // "Dubbed" shows the Filipino dub list (already on the device) narrowed by the same genre/format/search.
    val dubMode = state.language == 2 && !state.showingNew
    val shown = remember(state.results, state.language, state.genre, state.format, state.query, state.sort, dubAll) {
        if (!dubMode) {
            state.results
        } else {
            val q = state.query.trim().lowercase()
            dubAll.filter { a ->
                state.genre.let { g -> g == null || g in a.genres } &&
                    (state.format == 0 || (state.format == 2) == (a.format == "MOVIE")) &&
                    (q.isEmpty() || listOfNotNull(a.titleEnglish, a.titleRomaji).any { it.lowercase().contains(q) })
            }.let { l ->
                when (state.sort) {
                    SortOrder.ALPHABETICAL -> l.sortedBy { it.displayTitle.lowercase() }
                    SortOrder.RECENT -> l.sortedByDescending { it.seasonYear }
                    else -> l
                }
            }
        }
    }

    var searching by rememberSaveable { mutableStateOf(false) }
    var genreName by rememberSaveable { mutableStateOf<String?>(null) }
    var shelf by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = genreCatalog.firstOrNull { it.name == genreName }
    val pages = rememberSaveableStateHolder()
    val back: () -> Unit = { if (shelf != null) shelf = null else genreName = null }
    BackHandler(enabled = !searching && selected != null && refreshKey == 0, onBack = back)
    val wantSearch by BrowseSignals.pendingSearch.collectAsState()
    LaunchedEffect(wantSearch) {
        if (wantSearch) {
            searching = true
            BrowseSignals.pendingSearch.value = false
        }
    }

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        if (searching) {
            SearchMode(
                viewModel = viewModel, shown = shown, dubMode = dubMode, gridState = gridState,
                actions = actions, backEnabled = refreshKey == 0, onClose = { searching = false },
            )
        } else if (selected != null) {
            val section = shelf
            pages.SaveableStateProvider("genre/${selected.name}/$section") {
                GenreDestination(selected, section, actions, refreshKey == 0, back,
                    onSearch = { searching = true }, onViewAll = { shelf = it })
            }
        } else {
            pages.SaveableStateProvider("tabs") {
                BrowseTabsAndPages(
                    viewModel = viewModel, shown = shown, dubMode = dubMode, gridState = gridState, sim = sim,
                    actions = actions, onSearch = { searching = true }, onOpenRoute = onOpenRoute,
                    onPick = { genreName = it },
                )
            }
        }
    }
}

@Composable
private fun BrowseTabsAndPages(
    viewModel: SearchViewModel,
    shown: List<Anime>,
    dubMode: Boolean,
    gridState: LazyGridState,
    sim: FeedState,
    actions: CardActions,
    onSearch: () -> Unit,
    onOpenRoute: (String) -> Unit,
    onPick: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pager = rememberPagerState(pageCount = { BrowseTabs.size })
    val scope = rememberCoroutineScope()
    val simGrid = rememberLazyGridState()
    val simSeason by viewModel.simSeason.collectAsStateWithLifecycle()
    LaunchedEffect(simSeason) { simGrid.requestScrollToItem(0) }
    val titleSp = fitSp("Browse", 67f, CrBrand, FontWeight.Bold)
    val tabSp = fitSp("Watchlist", 55f, CrBrand, FontWeight.Bold)

    // ---- Header: title + search icon (no cast icon) ----
    Row(Modifier.fillMaxWidth().height(56.dp).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Browse", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = titleSp, modifier = Modifier.padding(start = 16.dp).weight(1f))
        Box(Modifier.size(48.dp).clickable(onClick = onSearch), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.fluent_search_regular), "Search", tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(4.dp))
    }

    // ---- Tabs: same build as My Lists; the blue line slides under the selected tab and sits on the divider ----
    val density = LocalDensity.current
    val lefts = remember { mutableStateListOf(0f, 0f, 0f) }
    val widths = remember { mutableStateListOf(0f, 0f, 0f) }
    val cur = pager.currentPage
    val frac = pager.currentPageOffsetFraction
    val target = (if (frac > 0f) cur + 1 else if (frac < 0f) cur - 1 else cur).coerceIn(0, BrowseTabs.lastIndex)
    val p = abs(frac).coerceIn(0f, 1f)
    val lineX = lerp(lefts[cur], lefts[target], p)
    val lineW = lerp(widths[cur], widths[target], p)
    var tabsRootX by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxWidth().onGloballyPositioned { tabsRootX = it.positionInRoot().x }) {
        Column {
            Row(
                Modifier.fillMaxWidth().height(47.dp).horizontalScroll(rememberScrollState()).padding(start = 7.5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BrowseTabs.forEachIndexed { i, label ->
                    val selected = cur == i
                    Box(
                        Modifier.fillMaxHeight()
                            .onGloballyPositioned { lefts[i] = it.positionInRoot().x; widths[i] = it.size.width.toFloat() }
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
                .offset { IntOffset((lineX - tabsRootX).roundToInt(), 0) }
                .width(with(density) { lineW.toDp() })
                .height(2.dp).background(KiroBlue),
        )
    }

    HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
        when (page) {
            0 -> BrowseResults(viewModel, state, shown, dubMode, gridState, actions) {
                BrowseListHeader(
                    sort = state.sort,
                    filteredBy = filteredByText(state.genre, state.format, state.language),
                    onClearFilters = {
                        viewModel.applyFilters(0, 0)
                        viewModel.setGenre(null)
                        gridState.requestScrollToItem(0)
                    },
                    onSort = { onOpenRoute("bsort") },
                    onFilter = { onOpenRoute("bfilter") },
                )
            }
            1 -> {
                LaunchedEffect(Unit) { viewModel.loadSimulcasts() }
                FeedGrid(
                    sections = plainResults(sim.items), loading = sim.loading, loadingMore = sim.loadingMore, error = sim.error, loaded = sim.loaded,
                    gridState = simGrid, onLoadMore = viewModel::loadMoreSimulcasts, onRetry = { viewModel.loadSimulcasts(force = true) },
                    actions = actions, header = { SeasonHeader(simSeason.label) { onOpenRoute("bseason") } },
                )
            }
            else -> GenreTiles(onPick)
        }
    }
}

/** The search field, recents / suggestions while typing, and the results grid after you search. */
@Composable
private fun ColumnScope.SearchMode(
    viewModel: SearchViewModel,
    shown: List<Anime>,
    dubMode: Boolean,
    gridState: LazyGridState,
    actions: CardActions,
    backEnabled: Boolean,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    var recents by remember { mutableStateOf(SearchHistory.all(context)) }
    val requester = remember { FocusRequester() }

    fun close() {
        viewModel.clearQuery()
        focusManager.clearFocus()
        onClose()
    }
    BackHandler(enabled = backEnabled) { if (focused) focusManager.clearFocus() else close() }
    LaunchedEffect(Unit) {
        delay(60)
        try { requester.requestFocus() } catch (_: Exception) { }
    }

    fun pick(text: String) {
        viewModel.onQueryChange(text)
        viewModel.submit()
        recents = SearchHistory.add(context, text)
        focusManager.clearFocus()
    }

    SearchField(
        value = state.query,
        focused = focused,
        onFocusChange = { focused = it },
        onValueChange = viewModel::onQueryChange,
        onClear = viewModel::clearQuery,
        onSearch = {
            if (state.query.isNotBlank()) recents = SearchHistory.add(context, state.query)
            viewModel.submit()
            focusManager.clearFocus()
        },
        onCancel = { close() },
        focusRequester = requester,
    )
    Divider()
    Box(Modifier.weight(1f).fillMaxWidth()) {
        if (focused) {
            SearchOverlay(
                query = state.query,
                suggestions = com.biaruuu.kiro.ui.components.approved(state.results).map { it.displayTitle }.distinct().take(8),
                recents = recents,
                onPick = ::pick,
                onRemove = { recents = SearchHistory.remove(context, it) },
                onClearAll = { recents = SearchHistory.clear(context) },
            )
        } else {
            BrowseResults(viewModel, state, shown, dubMode, gridState, actions, header = null)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Grid + cards
// ---------------------------------------------------------------------------------------------

internal data class FeedCard(val anime: Anime, val subtitle: String? = null)
internal data class FeedSection(val title: String?, val cards: List<FeedCard>)

@Composable
internal fun plainResults(items: List<Anime>) = remember(items) {
    if (items.isEmpty()) emptyList() else listOf(FeedSection(null, items.distinctBy { it.id }.map { FeedCard(it) }))
}

private const val DAY_SEC = 86400L

internal fun episodeAge(seconds: Long): String {
    if (seconds < 60) return "Just now"
    val (count, unit) = when {
        seconds < 3600 -> seconds / 60 to "minute"
        seconds < DAY_SEC -> seconds / 3600 to "hour"
        seconds < 14 * DAY_SEC -> seconds / DAY_SEC to "day"
        else -> seconds / (7 * DAY_SEC) to "week"
    }
    return "$count $unit${if (count == 1L) "" else "s"} ago"
}

internal fun episodeSections(
    episodes: List<NewEpisode>, now: Long, matches: (Anime) -> Boolean = { true },
): List<FeedSection> {
    // groupBy preserves the order of the newest-first schedules and omits empty sections.
    return episodes.asSequence()
        .filter { matches(it.anime) && now - it.airedAtSec < 30 * DAY_SEC }
        .groupBy { episode ->
            when {
                now - episode.airedAtSec < DAY_SEC -> "Last 24 Hours"
                now - episode.airedAtSec < 7 * DAY_SEC -> "Last 7 Days"
                else -> "Last 30 Days"
            }
        }.map { (title, entries) ->
            FeedSection(title, entries.map { FeedCard(it.anime, episodeAge(now - it.airedAtSec)) })
        }
}

@Composable
private fun BrowseResults(
    viewModel: SearchViewModel,
    state: SearchUiState,
    shown: List<Anime>,
    dubMode: Boolean,
    gridState: LazyGridState,
    actions: CardActions,
    header: (@Composable () -> Unit)?,
) {
    if (!state.showingNew) {
        FeedGrid(
            sections = plainResults(shown),
            loading = !dubMode && state.loading,
            loadingMore = !dubMode && state.loadingMore,
            error = if (dubMode) null else state.error,
            loaded = dubMode || state.loaded,
            gridState = gridState,
            onLoadMore = { if (!dubMode) viewModel.loadMore() },
            onRetry = viewModel::retry,
            actions = actions, header = header,
        )
        return
    }

    val feed by viewModel.newEpisodes.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadNewEpisodes() }
    val now by produceState(System.currentTimeMillis() / 1000) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis() / 1000
        }
    }
    val sections = remember(feed.items, now, state.genre, state.format, state.language, actions.dubIds) {
        episodeSections(feed.items, now) { state.matchesEpisode(it, actions.dubIds) }
    }
    // A page can contain only duplicates or no filter matches. Keep paging even without a grid.
    val needsMore = sections.isEmpty() && feed.hasNext && feed.error == null &&
        (state.language != 2 || actions.dubIds.isNotEmpty())
    LaunchedEffect(needsMore, feed.page) {
        if (needsMore) viewModel.loadMoreNewEpisodes()
    }
    FeedGrid(
        sections = sections,
        loading = sections.isEmpty() && (feed.loading || needsMore),
        loadingMore = sections.isNotEmpty() && feed.loading,
        error = feed.error, loaded = feed.page > 0 || feed.error != null,
        gridState = gridState, actions = actions, header = header,
        onLoadMore = viewModel::loadMoreNewEpisodes, onRetry = viewModel::loadMoreNewEpisodes,
        page = feed.page,
    )
}

@Composable
internal fun FeedGrid(
    sections: List<FeedSection>,
    loading: Boolean,
    loadingMore: Boolean,
    error: String?,
    loaded: Boolean,
    gridState: LazyGridState,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    actions: CardActions,
    header: (@Composable () -> Unit)?,
    page: Int = 0,
) {
    val allowed = com.biaruuu.kiro.ui.components.approved(sections.flatMap { group -> group.cards.map { it.anime } }).mapTo(HashSet()) { it.id }
    val filtered = sections.map { section -> section.copy(cards=section.cards.filter { it.anime.id in allowed }) }.filter { it.cards.isNotEmpty() }
    if (filtered.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            if (header != null) Box(Modifier.padding(horizontal = 16.dp)) { header() }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    loading || !loaded -> SearchSkeleton(columns = 2)
                    error != null -> ErrorState(message = error, onRetry = onRetry)
                    else -> MessageState(title = "No results", subtitle = "Try a different title, genre or filter.")
                }
            }
        }
        return
    }

    val nearEnd by remember(gridState) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 9
        }
    }
    LaunchedEffect(nearEnd, sections.sumOf { it.cards.size }, page) {
        if (nearEnd && error == null) onLoadMore()
    }

    val titleSp = fitSp("Attack on Titan", 98f, CrBody, FontWeight.Normal)
    val subtitleSp = fitSp("15 hours ago", 68f, CrBody, FontWeight.Normal)
    val headingSp = fitSp("Last 24 Hours", 100f, CrBody, FontWeight.Normal)
    val chipSp = fitSp("EN", 14.5f, CrBody, FontWeight.Normal)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = maxWidth
        val posterW = (screenW - 40.dp) / 2
        // Align each 196 dp popup to its outer edge, relative to the 40 dp button's left.
        // Use the same rounded offset as the button so the menu doesn't overshoot by a pixel.
        val buttonInset = 40.dp - with(LocalDensity.current) { MoreOffsetX.roundToPx().toDp() }
        val dx0 = -(16.dp + posterW - buttonInset)
        val dx1 = (screenW - 196.dp) - (screenW - 16.dp - buttonInset)
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (header != null) item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
            filtered.forEachIndexed { sectionIndex, section ->
                if (section.title != null) {
                    item(key = section.title, span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            Modifier.fillMaxWidth().padding(top = if (sectionIndex == 0) 8.dp else 12.dp, bottom = 9.dp)
                                .height(20.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(section.title, color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Normal,
                                fontSize = headingSp, lineHeight = 20.sp, maxLines = 1)
                        }
                    }
                }
                // Each full-width heading restarts the columns, even after an odd-sized section.
                itemsIndexed(section.cards, key = { _, card -> card.anime.id }) { index, card ->
                    BrowseCard(
                        a = card.anime, subtitle = card.subtitle,
                        inList = card.anime.id in actions.inList,
                        dubbed = card.anime.id in actions.dubIds,
                        menuDx = if (index % 2 == 0) dx0 else dx1,
                        actions = actions,
                        titleSp = titleSp, subtitleSp = subtitleSp, chipSp = chipSp,
                    )
                }
            }
            if (loadingMore) {
                item(key = "more", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = KiroBlue, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
                }
            } else if (error != null && page > 0) {
                item(key = "retry", span = { GridItemSpan(maxLineSpan) }) {
                    ErrorState(message = error, onRetry = onRetry)
                }
            }
        }
        if (loading) {
            LinearProgressIndicator(
                color = KiroBlue, trackColor = Color.Transparent,
                modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
            )
        }
    }
}

private val MoreOffsetX = 9.75.dp

@Composable
private fun WatchlistRibbon(modifier: Modifier) {
    Canvas(modifier) {
        val d = density
        val edge = size.width
        drawPath(Path().apply {
            moveTo(edge - 28 * d, 0f)
            lineTo(edge, 0f)
            lineTo(edge, 28 * d)
            close()
        }, Color.Black)
        drawPath(Path().apply {
            moveTo(edge - 10 * d, d)
            quadraticBezierTo(edge - 10 * d, 0f, edge - 9 * d, 0f)
            lineTo(edge - d, 0f)
            quadraticBezierTo(edge, 0f, edge, d)
            lineTo(edge, 12 * d)
            lineTo(edge - 5 * d, 9.5f * d)
            lineTo(edge - 10 * d, 12 * d)
            close()
        }, KiroBlue)
    }
}

@Composable
internal fun BrowseCard(
    a: Anime,
    subtitle: String?,
    inList: Boolean,
    dubbed: Boolean,
    menuDx: Dp? = null,
    actions: CardActions,
    titleSp: TextUnit,
    subtitleSp: TextUnit,
    chipSp: TextUnit,
) {
    var menu by remember { mutableStateOf(false) }
    val view = LocalView.current
    val density = LocalDensity.current
    var anchorX by remember { mutableFloatStateOf(0f) }
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(TileSurface)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { actions.open(a) },
        ) {
            TitleArtPoster(a, Modifier.fillMaxSize())
            if (inList) WatchlistRibbon(Modifier.matchParentSize())
        }
        Spacer(Modifier.height(7.5.dp))
        Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
            Text(
                a.displayTitle, color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Normal,
                fontSize = titleSp, lineHeight = 20.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (subtitle != null) {
            Box(Modifier.fillMaxWidth().height(17.5.dp), contentAlignment = Alignment.CenterStart) {
                Text(subtitle, color = ListMuted, fontFamily = CrBody, fontWeight = FontWeight.Normal,
                    fontSize = subtitleSp, lineHeight = 17.5.sp, maxLines = 1)
            }
        }
        Spacer(Modifier.height(1.dp))
        Box(Modifier.fillMaxWidth().height(40.dp)) {
            Row(Modifier.align(Alignment.CenterStart).padding(end = 30.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                LangChip("EN", R.drawable.ic_mic_outline, chipSp, 16.dp, 10.dp)
                LangChip("EN", R.drawable.ic_subtitles, chipSp, 17.dp, 14.dp)
                if (dubbed) LangChip("FIL", R.drawable.ic_mic_outline, chipSp, 16.dp, 10.dp)
            }
            Box(Modifier.align(Alignment.CenterEnd).offset(x = MoreOffsetX, y = 3.75.dp).requiredSize(40.dp)
                .onGloballyPositioned { if (menuDx == null) anchorX = it.positionInWindow().x }) {
                Box(
                    Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { menu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = ListMuted, modifier = Modifier.size(26.dp))
                }
                if (menu) {
                    val completed = remember { actions.isCompleted(a) }
                    // DropdownMenu starts at the button bottom. Move it up 12 dp to centre + 8.
                    val dx = menuDx ?: with(density) {
                        val left = anchorX.toDp()
                        val maxLeft = (view.rootView.width.toDp() - 196.dp).coerceAtLeast(0.dp)
                        (left - 156.dp).coerceIn(0.dp, maxLeft) - left
                    }
                    KiroMenu(expanded = true, onDismiss = { menu = false }, offset = DpOffset(dx, (-12).dp)) {
                        KiroMenuItem(if (inList) "Remove from Watchlist" else "Add to Watchlist") { menu = false; actions.toggleList(a) }
                        KiroMenuItem("Watch Now") { menu = false; actions.watchNow(a) }
                        KiroMenuItem("Share") { menu = false; actions.share(a) }
                        KiroMenuItem(if (completed) "Mark as Unwatched" else "Mark as Watched") { menu = false; actions.mark(a, completed) }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun LangChip(text: String, icon: Int, sp: TextUnit, iconSize: Dp, inkWidth: Dp) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = ListMuted, fontFamily = CrBody, fontWeight = FontWeight.Normal,
            fontSize = sp, lineHeight = 17.sp, maxLines = 1)
        Spacer(Modifier.width(2.dp))
        // Ignore transparent vector margins when spacing the chips.
        Icon(painterResource(icon), null, tint = ListMuted, modifier = Modifier.width(inkWidth).requiredSize(iconSize))
    }
}

// ---------------------------------------------------------------------------------------------
// Sort / Filter entry row
// ---------------------------------------------------------------------------------------------

@Composable
internal fun BrowseListHeader(
    sort: SortOrder,
    filteredBy: String?,
    onClearFilters: () -> Unit,
    onSort: () -> Unit,
    onFilter: () -> Unit,
) {
    val label = when (sort) {
        SortOrder.RECENT -> "New"
        SortOrder.ALPHABETICAL -> "Alphabetical"
        else -> "Popular"
    }
    val titleSp = fitSp("Popular", 53.5f, CrBody, FontWeight.Normal)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), color = Color.White, fontFamily = CrBody,
                fontWeight = FontWeight.Normal, fontSize = titleSp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // The grid ends 16 dp from the edge. The icon centres are 76 and 28 dp from it.
            Row(Modifier.offset(x = 12.dp)) {
                Box(Modifier.size(48.dp).clickable(onClick = onSort), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_sort_bars), "Sort", tint = Color.White,
                        modifier = Modifier.size(24.dp).graphicsLayer { scaleX = 19.5f / 20f })
                }
                Box(Modifier.size(48.dp).clickable(onClick = onFilter), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_sliders), "Filter", tint = if (filteredBy != null) HistoryTeal else Color.White,
                        modifier = Modifier.size(24.dp).graphicsLayer { scaleX = -19.5f / 20f })
                }
            }
        }
        val filteredSp = fitSp("Filtered by: Subtitled", 132f, CrBody, FontWeight.Normal)
        if (filteredBy != null) {
            Row(
                Modifier.fillMaxWidth().height(28.dp).clickable(onClick = onClearFilters),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Canvas(Modifier.size(16.dp)) {
                    drawCircle(Color(0xFFDBDBDB))
                    val c = size.width / 2f
                    val r = size.width * 0.19f
                    val w = size.width * 0.13f
                    drawLine(Color.Black, androidx.compose.ui.geometry.Offset(c - r, c - r), androidx.compose.ui.geometry.Offset(c + r, c + r), w, StrokeCap.Round)
                    drawLine(Color.Black, androidx.compose.ui.geometry.Offset(c + r, c - r), androidx.compose.ui.geometry.Offset(c - r, c + r), w, StrokeCap.Round)
                }
                Spacer(Modifier.width(8.dp))
                Text(filteredBy, color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Normal, fontSize = filteredSp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (sort != SortOrder.RECENT) Spacer(Modifier.height(4.dp))
    }
}

/** "Filtered by: Action, Series, Dubbed" (genre, then format, then language), or null when nothing is applied. */
internal fun filteredByText(genre: String?, format: Int, language: Int): String? {
    val parts = listOfNotNull(
        genre,
        when (format) { 1 -> "Series"; 2 -> "Movies"; else -> null },
        when (language) { 1 -> "Subtitled"; 2 -> "Dubbed"; else -> null },
    )
    return if (parts.isEmpty()) null else "Filtered by: " + parts.joinToString(", ")
}

/** Simulcasts header: 48 dp row with a down triangle and the season ("Fall 2026"); opens the Seasons page. 8 dp below it. */
@Composable
private fun SeasonHeader(label: String, onClick: () -> Unit) {
    val sp = fitSp("Winter 2027", 94.5f, CrBody, FontWeight.Bold)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(48.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.padding(start = 3.5.dp).size(width = 9.dp, height = 4.5.dp)) {
                val path = Path().apply {
                    moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2f, size.height); close()
                }
                drawPath(path, Color.White)
            }
            Spacer(Modifier.width(11.dp))
            Text(label, color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Bold, fontSize = sp, maxLines = 1)
        }
        Spacer(Modifier.height(8.dp))
    }
}
