package com.biaruuu.kiro.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.SortOrder
import com.biaruuu.kiro.ui.components.SkeletonBox
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.library.BrowseFilterChoices
import com.biaruuu.kiro.ui.library.BrowseSortChoices
import com.biaruuu.kiro.ui.library.ListMuted
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val GenreRequest.label: String
    get() = related ?: if (sort == SortOrder.RECENT) "New" else "Popular"

@Composable
internal fun GenreDestination(
    genre: GenreDefinition,
    shelf: String?,
    actions: CardActions,
    backEnabled: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onViewAll: (String) -> Unit,
    model: GenreDiscoveryViewModel = viewModel(),
) {
    val requests = remember(genre) { genre.shelves() }
    val feeds by model.feeds.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis() / 1000) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis() / 1000
        }
    }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        if (shelf == null) {
            GenreHeader("Genres", onBack, onSearch)
            // Start Popular and New first. Related requests queue behind them in display order.
            requests.forEachIndexed { index, request ->
                LaunchedEffect(request) {
                    if (index > 1) delay(400L * index)
                    model.load(request)
                }
            }
            val shown = requests.filter { request ->
                val feed = feeds[request]
                request.related == null || feed == null || feed.hasNext || feed.items.isNotEmpty()
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                item(key = "intro") { GenreIntro(genre) }
                items(shown, key = { it.label }) { request ->
                    GenreShelf(request, feeds[request] ?: GenreFeed(), actions, now,
                        onRetry = { model.load(request) }, onViewAll = { onViewAll(request.label) })
                }
            }
        } else {
            val base = requests.first { it.label == shelf }
            GenreResults(base, feeds, model, actions, backEnabled, now, onBack, onSearch)
        }
    }
}

@Composable
private fun GenreHeader(title: String, onBack: () -> Unit, onSearch: () -> Unit) {
    val size = fitSp("Genres", 69f, CrBrand, FontWeight.Bold)
    Box(Modifier.fillMaxWidth().height(56.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_arrow_back), "Back", Modifier.size(24.dp), tint = Color.White)
            }
            Spacer(Modifier.width(20.dp))
            Text(title, modifier = Modifier.weight(1f), fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                fontSize = size, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(48.dp).clickable(onClick = onSearch), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.fluent_search_regular), "Search", Modifier.size(24.dp), tint = Color.White)
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).align(Alignment.BottomCenter).background(Color(0xFF242529)))
    }
}

@Composable
private fun GenreIntro(genre: GenreDefinition) {
    val size = fitSp("Action", 63f, CrBrand, FontWeight.Bold)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.height(46.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(genre.icon), null, Modifier.size(24.dp), tint = Color.White)
            Spacer(Modifier.width(10.dp))
            Text(genre.name, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                fontSize = size, color = Color.White, maxLines = 1)
        }
        Spacer(Modifier.height(2.dp))
        Text(genre.description, color = Color(0xFFDADADA), fontSize = 14.sp, lineHeight = 20.sp,
            fontFamily = CrBody, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.5.dp))
    }
}

@Composable
private fun GenreShelf(
    request: GenreRequest,
    feed: GenreFeed,
    actions: CardActions,
    now: Long,
    onRetry: suspend () -> Unit,
    onViewAll: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val recent = request.sort == SortOrder.RECENT
    val heading = fitSp("Popular", 53.5f, CrBody, FontWeight.Normal)
    val viewAll = fitSp("View All", 46f, CrBrand, FontWeight.Bold)
    val title = fitSp("Attack on Titan", 98f, CrBody, FontWeight.Normal)
    val subtitle = fitSp("15 hours ago", 68f, CrBody, FontWeight.Normal)
    val chip = fitSp("EN", 14.5f, CrBody, FontWeight.Normal)
    val approved = com.biaruuu.kiro.ui.components.approved(feed.items)
    val height = if (recent) 300.dp else 282.5.dp
    Column {
        Row(Modifier.fillMaxWidth().height(45.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(request.label, modifier = Modifier.weight(1f), fontFamily = CrBody, fontSize = heading,
                fontWeight = FontWeight.Normal, color = Color.White, maxLines = 1)
            Box(Modifier.fillMaxHeight().clickable(onClick = onViewAll).padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center) {
                Text("View All", fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                    fontSize = viewAll, color = Color.White, maxLines = 1)
            }
        }
        LazyRow(Modifier.fillMaxWidth().height(height), contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (feed.items.isEmpty() && feed.hasNext && feed.error == null) {
                items(3) {
                    Column(Modifier.width(140.dp)) {
                        SkeletonBox(Modifier.fillMaxWidth().height(210.dp), radius = 0.dp)
                        Spacer(Modifier.height(10.dp))
                        SkeletonBox(Modifier.width(108.dp).height(14.dp), radius = 2.dp)
                        Spacer(Modifier.height(14.dp))
                        SkeletonBox(Modifier.width(65.dp).height(12.dp), radius = 2.dp)
                    }
                }
            } else {
                items(approved.take(12), key = { it.id }) { anime ->
                    val episode = feed.episodes.firstOrNull { it.anime.id == anime.id }
                    Box(Modifier.width(140.dp)) {
                        BrowseCard(
                            a = anime, subtitle = episode?.let { episodeAge(now - it.airedAtSec) },
                            inList = anime.id in actions.inList, dubbed = anime.id in actions.dubIds,
                            actions = actions, titleSp = title, subtitleSp = subtitle, chipSp = chip,
                        )
                    }
                }
                if (feed.error != null || feed.items.isEmpty()) {
                    item {
                        Column(Modifier.width(260.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                            Text(feed.error ?: if (recent) "No episodes in the last 30 days." else "No results",
                                color = ListMuted, fontFamily = CrBody, maxLines = 3)
                            if (feed.error != null) {
                                Text("Retry", color = KiroBlue, modifier = Modifier.clickable {
                                    scope.launch { onRetry() }
                                }.padding(vertical = 14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreResults(
    base: GenreRequest,
    feeds: Map<GenreRequest, GenreFeed>,
    model: GenreDiscoveryViewModel,
    actions: CardActions,
    backEnabled: Boolean,
    now: Long,
    onBack: () -> Unit,
    onSearch: () -> Unit,
) {
    var sort by rememberSaveable { mutableStateOf(base.sort) }
    var format by rememberSaveable { mutableIntStateOf(0) }
    var language by rememberSaveable { mutableIntStateOf(0) }
    var panel by rememberSaveable { mutableStateOf<String?>(null) }
    val grid = rememberLazyGridState()
    val request = base.copy(sort = sort, format = format, language = language,
        dubIds = if (language == 2) actions.dubIds else emptySet())
    val feed = feeds[request] ?: GenreFeed()
    val scope = key(request) { rememberCoroutineScope() }
    val close = { panel = null }
    BackHandler(enabled = backEnabled && panel != null, onBack = close)
    LaunchedEffect(request) { model.load(request) }
    val sections = if (sort == SortOrder.RECENT) {
        remember(feed.episodes, now) { episodeSections(feed.episodes, now) }
    } else plainResults(feed.items)
    when (panel) {
        "sort" -> BrowseSortChoices(sort, { sort = it; grid.requestScrollToItem(0) }, close)
        "filter" -> BrowseFilterChoices(format, language, { f, l ->
            format = f
            language = l
            grid.requestScrollToItem(0)
        }, close)
        else -> Column(Modifier.fillMaxSize()) {
            GenreHeader(listOfNotNull(base.parent, base.related).joinToString(" · "), onBack, onSearch)
            FeedGrid(
                sections = sections, loading = sections.isEmpty() && feed.loading,
                loadingMore = sections.isNotEmpty() && feed.loading,
                error = feed.error, loaded = feed.page > 0 || feed.error != null || !feed.hasNext,
                gridState = grid,
                onLoadMore = { if (feed.hasNext && !feed.loading) scope.launch { model.load(request, more = true) } },
                onRetry = { scope.launch { model.load(request, more = feed.page > 0) } },
                actions = actions, page = feed.page,
                header = {
                    BrowseListHeader(
                        sort = sort, filteredBy = filteredByText(null, format, language),
                        onClearFilters = {
                            format = 0
                            language = 0
                            grid.requestScrollToItem(0)
                        },
                        onSort = { panel = "sort" }, onFilter = { panel = "filter" },
                    )
                },
            )
        }
    }
}
