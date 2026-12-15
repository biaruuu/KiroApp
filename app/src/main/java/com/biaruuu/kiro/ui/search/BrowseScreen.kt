package com.biaruuu.kiro.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.CloudSync
import com.biaruuu.kiro.data.MyListStore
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
import com.biaruuu.kiro.ui.components.rememberTmdbMeta
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.library.HistoryTeal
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
private class CardActions(
    val inList: Set<Int>,
    val dubIds: Set<Int>,
    val open: (Anime) -> Unit,
    val toggleList: (Anime) -> Unit,
    val watchNow: (Anime) -> Unit,
    val share: (Anime) -> Unit,
    val mark: (Anime, Boolean) -> Unit,
    val isCompleted: (Anime) -> Boolean,
)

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
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sim by viewModel.simulcasts.collectAsStateWithLifecycle()
    val dubAll by TagalogDub.shows.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { TagalogDub.warm() }
    val dubIds = remember(dubAll) { dubAll.map { it.id }.toSet() }

    var listVersion by remember { mutableIntStateOf(0) }
    val inList = remember(refreshKey, listVersion) { MyListStore.all(context).map { it.id }.toSet() }

    val actions = CardActions(
        inList = inList,
        dubIds = dubIds,
        open = onAnimeClick,
        toggleList = { a ->
            if (!CloudSync.allowed(context)) {
                CloudSync.requireLogin(context)
            } else {
                val now = MyListStore.toggle(context, a)
                KiroToast.show(if (now) "Added to Watchlist" else "Removed from Watchlist")
                listVersion++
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

    // "Dubbed" shows the Filipino dub list (already on the device) narrowed by the same genre/format/search.
    val dubMode = state.language == 2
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

    var searching by remember { mutableStateOf(false) }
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
                actions = actions, onClose = { searching = false },
            )
        } else {
            BrowseTabsAndPages(
                viewModel = viewModel, shown = shown, dubMode = dubMode, gridState = gridState, sim = sim,
                actions = actions, onSearch = { searching = true }, onOpenRoute = onOpenRoute,
            )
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
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pager = rememberPagerState(pageCount = { BrowseTabs.size })
    val scope = rememberCoroutineScope()
    val simGrid = rememberLazyGridState()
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

    val newFeed by viewModel.newFeed.collectAsStateWithLifecycle()
    val newMode = state.sort == SortOrder.RECENT && state.query.isBlank()
    LaunchedEffect(newMode) { if (newMode) viewModel.loadNew() }
    val headingSp = fitSp("Popular", 53.5f, CrBody, FontWeight.Normal)
    val entries = remember(newMode, shown, newFeed.items, state.genre, state.format, state.language, actions.dubIds) {
        if (newMode) buildNewEntries(newFeed.items, state, actions.dubIds) else shown.asCards()
    }

    HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
        when (page) {
            0 -> FeedGrid(
                entries = entries,
                loading = if (newMode) newFeed.loading else !dubMode && state.loading,
                loadingMore = if (newMode) newFeed.loadingMore else !dubMode && state.loadingMore,
                error = if (newMode) newFeed.error else if (dubMode) null else state.error,
                loaded = if (newMode) newFeed.loaded else dubMode || state.loaded,
                gridState = gridState,
                onLoadMore = { if (newMode) viewModel.loadMoreNew() else if (!dubMode) viewModel.loadMore() },
                onRetry = { if (newMode) viewModel.loadNew(force = true) else viewModel.retry() },
                actions = actions,
                headingSp = headingSp,
                header = {
                    ListHeaderRow(
                        title = when (state.sort) {
                            SortOrder.RECENT -> "New"
                            SortOrder.ALPHABETICAL -> "Alphabetical"
                            else -> "Popular"
                        },
                        titleSp = headingSp,
                        filterActive = state.format != 0 || state.language != 0,
                        filteredBy = filteredByText(state.genre, state.format, state.language),
                        onClearFilters = {
                            viewModel.applyFilters(0, 0)
                            viewModel.setGenre(null)
                        },
                        onSort = { onOpenRoute("bsort") },
                        onFilter = { onOpenRoute("bfilter") },
                        bottomGap = if (newMode) 0.dp else 4.dp,
                    )
                },
            )
            1 -> {
                LaunchedEffect(Unit) { viewModel.loadSimulcasts() }
                FeedGrid(
                    entries = remember(sim.items) { sim.items.asCards() }, loading = sim.loading, loadingMore = sim.loadingMore, error = sim.error, loaded = sim.loaded,
                    gridState = simGrid, onLoadMore = viewModel::loadMoreSimulcasts, onRetry = { viewModel.loadSimulcasts(force = true) },
                    actions = actions, header = null,
                )
            }
            else -> GenreTiles(onPick = { genre ->
                viewModel.setGenre(genre)
                scope.launch { pager.animateScrollToPage(0) }
            })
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
    BackHandler { if (focused) focusManager.clearFocus() else close() }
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
                suggestions = remember(state.results) { state.results.map { it.displayTitle }.distinct().take(8) },
                recents = recents,
                onPick = ::pick,
                onRemove = { recents = SearchHistory.remove(context, it) },
                onClearAll = { recents = SearchHistory.clear(context) },
            )
        } else {
            FeedGrid(
                entries = remember(shown) { shown.asCards() },
                loading = !dubMode && state.loading,
                loadingMore = !dubMode && state.loadingMore,
                error = if (dubMode) null else state.error,
                loaded = dubMode || state.loaded,
                gridState = gridState,
                onLoadMore = { if (!dubMode) viewModel.loadMore() },
                onRetry = viewModel::retry,
                actions = actions,
                header = null,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Grid + cards
// ---------------------------------------------------------------------------------------------

private sealed interface GridEntry {
    val key: String

    /** "Last 24 Hours" and friends in the New list. */
    class Heading(val text: String, val first: Boolean) : GridEntry {
        override val key = "h:$text"
    }

    /** One title; [col] is 0 or 1 within its group; [subtitle] is "15 hours ago" in the New list. */
    class Card(val anime: Anime, val subtitle: String?, val col: Int) : GridEntry {
        override val key = "a:${anime.id}"
    }
}

private fun List<Anime>.asCards(): List<GridEntry> = mapIndexed { i, a -> GridEntry.Card(a, null, i % 2) }

private fun groupOf(ageSec: Long): String = when {
    ageSec < 24 * 3600L -> "Last 24 Hours"
    ageSec < 7 * 24 * 3600L -> "Last 7 Days"
    else -> "Last 30 Days"
}

private fun agoText(ageSec: Long): String {
    val minutes = ageSec / 60
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes ${if (minutes == 1L) "minute" else "minutes"} ago"
        ageSec < 24 * 3600L -> (ageSec / 3600).let { "$it ${if (it == 1L) "hour" else "hours"} ago" }
        ageSec < 14 * 24 * 3600L -> (ageSec / 86400).let { "$it ${if (it == 1L) "day" else "days"} ago" }
        else -> "${ageSec / (7 * 86400)} weeks ago"
    }
}

/** New episodes, newest first, split under age headings. Filters from the Filter page and the genre pill apply here. */
private fun buildNewEntries(items: List<NewItem>, state: SearchUiState, dubIds: Set<Int>): List<GridEntry> {
    val now = System.currentTimeMillis() / 1000L
    val out = ArrayList<GridEntry>()
    var lastGroup: String? = null
    var col = 0
    for (n in items) {
        val a = n.anime
        val genreOk = state.genre.let { g -> g == null || g in a.genres }
        val formatOk = state.format == 0 || (state.format == 2) == (a.format == "MOVIE")
        val languageOk = state.language != 2 || a.id in dubIds
        if (!genreOk || !formatOk || !languageOk) continue
        val age = (now - n.airedAtSec).coerceAtLeast(0L)
        val group = groupOf(age)
        if (group != lastGroup) {
            out.add(GridEntry.Heading(group, first = lastGroup == null))
            lastGroup = group
            col = 0
        }
        out.add(GridEntry.Card(a, agoText(age), col))
        col = 1 - col
    }
    return out
}

/**
 * Two columns, 16 dp side padding, 8 dp gap, 2:3 posters. A card is poster 240, 7.5, title 20, [subtitle 17.5], 1,
 * chips row 40, 4: 312.5 dp tall on a 360 dp phone (330 dp with the "15 hours ago" line).
 */
@Composable
private fun FeedGrid(
    entries: List<GridEntry>,
    loading: Boolean,
    loadingMore: Boolean,
    error: String?,
    loaded: Boolean,
    gridState: LazyGridState,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    actions: CardActions,
    header: (@Composable () -> Unit)?,
    headingSp: TextUnit = 16.sp,
) {
    if (entries.none { it is GridEntry.Card }) {
        Column(Modifier.fillMaxSize()) {
            if (header != null) header()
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
    LaunchedEffect(nearEnd, entries.size) { if (nearEnd) onLoadMore() }

    val titleSp = fitSp("Attack on Titan", 98f, CrBody, FontWeight.Normal)
    val subSp = fitSp("15 hours ago", 68f, CrBody, FontWeight.Normal)
    val chipSp = fitSp("EN", 14.5f, CrBody, FontWeight.Normal)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = maxWidth
        val posterW = (screenW - 40.dp) / 2
        // The ⋮ box is 40 dp wide with its centre 10 dp inside the poster's right edge.
        val box0 = 16.dp + posterW - 30.dp
        val box1 = 16.dp + posterW + 8.dp + posterW - 30.dp
        val dx0 = -box0
        val dx1 = (screenW - 196.dp) - box1
        // No grid padding: the header row reaches the screen edge, cards pad themselves (16 / 4 dp per column).
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            contentPadding = PaddingValues(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (header != null) item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
            items(
                entries, key = { it.key },
                span = { e -> if (e is GridEntry.Heading) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
            ) { e ->
                when (e) {
                    is GridEntry.Heading -> Column(Modifier.fillMaxWidth().padding(start = 16.dp)) {
                        Spacer(Modifier.height(if (e.first) 8.dp else 12.dp))
                        Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
                            Text(e.text, color = Color.White, fontFamily = CrBody, fontSize = headingSp, maxLines = 1)
                        }
                        Spacer(Modifier.height(9.dp))
                    }
                    is GridEntry.Card -> BrowseCard(
                        a = e.anime,
                        subtitle = e.subtitle,
                        col = e.col,
                        inList = e.anime.id in actions.inList,
                        dubbed = e.anime.id in actions.dubIds,
                        menuDx = if (e.col == 0) dx0 else dx1,
                        actions = actions,
                        titleSp = titleSp,
                        subSp = subSp,
                        chipSp = chipSp,
                    )
                }
            }
            if (loadingMore) {
                item(key = "more", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = KiroBlue, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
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

@Composable
private fun BrowseCard(
    a: Anime,
    subtitle: String?,
    col: Int,
    inList: Boolean,
    dubbed: Boolean,
    menuDx: Dp,
    actions: CardActions,
    titleSp: TextUnit,
    subSp: TextUnit,
    chipSp: TextUnit,
) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = if (col == 0) 16.dp else 4.dp, end = if (col == 0) 4.dp else 16.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(TileSurface)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { actions.open(a) },
        ) {
            // Title artwork: the plain cover shows first; a TMDB English poster (title drawn in) fades in over it,
            // or, when TMDB only has a logo, the logo sits on the cover above a bottom scrim.
            val tmdb by rememberTmdbMeta(a)
            val artUrl = tmdb?.cardPosterUrl
            val logoUrl = tmdb?.logoUrl
            AsyncImage(model = a.posterUrl, contentDescription = a.displayTitle, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (!artUrl.isNullOrEmpty()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(artUrl).crossfade(true).build(),
                    contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
            } else if (!logoUrl.isNullOrEmpty()) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.35f)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))),
                )
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(logoUrl).crossfade(true).build(),
                    contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
                        .fillMaxWidth(0.8f).heightIn(max = 56.dp),
                )
            }
            if (inList) {
                Canvas(Modifier.matchParentSize()) {
                    val d = density
                    val corner = Path().apply {
                        moveTo(size.width - 11f * d, 0f); lineTo(size.width, 0f); lineTo(size.width, 11f * d); close()
                    }
                    drawPath(corner, Color.Black)
                    val w = 8.5f * d
                    val h = 10.5f * d
                    val x = size.width - 1f * d - w
                    val y = 0.5f * d
                    val ribbon = Path().apply {
                        moveTo(x, y); lineTo(x + w, y); lineTo(x + w, y + h); lineTo(x + w / 2f, y + h - 3f * d); lineTo(x, y + h); close()
                    }
                    drawPath(ribbon, KiroBlue)
                }
            }
        }
        Spacer(Modifier.height(7.5.dp))
        Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
            Text(
                a.displayTitle, color = Color.White, fontFamily = CrBody, fontSize = titleSp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (subtitle != null) {
            Box(Modifier.fillMaxWidth().height(17.5.dp), contentAlignment = Alignment.CenterStart) {
                Text(subtitle, color = ListMuted, fontFamily = CrBody, fontSize = subSp, maxLines = 1)
            }
        }
        Spacer(Modifier.height(1.dp))
        // Chips row: always "EN mic" + "EN subtitles" like the reference, plus "FIL mic" for Filipino dubs.
        Box(Modifier.fillMaxWidth().height(40.dp)) {
            Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                LangChip("EN", R.drawable.ic_mic_outline, chipSp, 16.dp)
                Spacer(Modifier.width(9.dp))
                LangChip("EN", R.drawable.ic_subtitles, chipSp, 17.dp)
                if (dubbed) {
                    Spacer(Modifier.width(9.dp))
                    LangChip("FIL", R.drawable.ic_mic_outline, chipSp, 16.dp)
                }
            }
            Box(Modifier.align(Alignment.CenterEnd).offset(x = 10.dp, y = 3.75.dp).requiredSize(40.dp)) {
                Box(
                    Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { menu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = ListMuted, modifier = Modifier.size(26.dp))
                }
                if (menu) {
                    val completed = remember { actions.isCompleted(a) }
                    KiroMenu(expanded = true, onDismiss = { menu = false }, offset = DpOffset(menuDx, (-12).dp)) {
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
private fun LangChip(text: String, icon: Int, sp: TextUnit, iconSize: Dp) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = ListMuted, fontFamily = CrBody, fontSize = sp, maxLines = 1)
        Spacer(Modifier.width(2.dp))
        Icon(painterResource(icon), null, tint = ListMuted, modifier = Modifier.size(iconSize))
    }
}

// ---------------------------------------------------------------------------------------------
// Title row ("Popular" / "New" + sort and filter icons) and the Genres tab
// ---------------------------------------------------------------------------------------------

/** "Filtered by: Action, Series, Dubbed" (genre, then format, then language), or null when nothing is applied. */
private fun filteredByText(genre: String?, format: Int, language: Int): String? {
    val parts = listOfNotNull(
        genre,
        when (format) { 1 -> "Series"; 2 -> "Movies"; else -> null },
        when (language) { 1 -> "Subtitled"; 2 -> "Dubbed"; else -> null },
    )
    return if (parts.isEmpty()) null else "Filtered by: " + parts.joinToString(", ")
}

/**
 * 48 dp row: title on the left, icon-only Sort and Filter on the right (centres 76 and 28 dp from the right edge).
 * With a filter on, a 28 dp "Filtered by: ..." row (clear circle + text) sits under it.
 */
@Composable
private fun ListHeaderRow(
    title: String,
    titleSp: TextUnit,
    filterActive: Boolean,
    filteredBy: String?,
    onClearFilters: () -> Unit,
    onSort: () -> Unit,
    onFilter: () -> Unit,
    bottomGap: Dp,
) {
    val filteredSp = fitSp("Filtered by: Subtitled", 132f, CrBody, FontWeight.Normal)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, color = Color.White, fontFamily = CrBody, fontSize = titleSp, maxLines = 1,
                modifier = Modifier.padding(start = 16.dp).weight(1f),
            )
            HeaderIcon(R.drawable.ic_sort_bars, "Sort", Color.White, onSort)
            HeaderIcon(R.drawable.ic_sliders, "Filter", if (filterActive) HistoryTeal else Color.White, onFilter)
            Spacer(Modifier.width(4.dp))
        }
        if (filteredBy != null) {
            Row(
                Modifier.fillMaxWidth().height(28.dp).clickable(onClick = onClearFilters).padding(start = 15.dp),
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
        Spacer(Modifier.height(bottomGap))
    }
}

@Composable
private fun HeaderIcon(icon: Int, description: String, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), description, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun GenreTiles(onPick: (String) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(GENRES, key = { _, g -> g }) { _, g ->
            Box(
                Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(8.dp)).background(TileSurface)
                    .clickable { onPick(g) }.padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(g, color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
