package com.biaruuu.kiro.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.AnimeCache
import com.biaruuu.kiro.data.Downloads
import com.biaruuu.kiro.data.EpisodeInfo
import com.biaruuu.kiro.data.EpisodeTitles
import com.biaruuu.kiro.data.MyListStore
import com.biaruuu.kiro.data.SearchHistory
import com.biaruuu.kiro.data.TagalogDub
import com.biaruuu.kiro.data.WatchHistory
import com.biaruuu.kiro.ui.components.ErrorState
import com.biaruuu.kiro.ui.components.KiroMenu
import com.biaruuu.kiro.ui.components.KiroMenuItem
import com.biaruuu.kiro.ui.components.MessageState
import com.biaruuu.kiro.ui.components.approved
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.components.rememberTmdbMeta
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.library.HistoryTeal
import com.biaruuu.kiro.ui.library.ListMuted
import com.biaruuu.kiro.ui.library.ListsPageHeader
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------
// The Search page (opened from the Browse search icon). Measured from the reference, 720 px = 360 dp.
// ---------------------------------------------------------------------------------------------

private val BarColor = Color(0xFF24252A)
private val ChipBackground = Color(0xFF213945)
private val ChipLine = Color(0xFF315160)
private val TileSurface = Color(0xFF141519)

/** An episode whose name contains the search text, found among the episode lists already on the device. */
internal class EpisodeHit(val anime: Anime, val episode: EpisodeInfo, val name: String)

/**
 * Kiro has no episode-title search service, so only the episode lists the device already knows (TMDB lists of
 * shows in Watchlist, History or Downloads that were opened) are searched.
 */
private fun episodeHits(context: android.content.Context, query: String): List<EpisodeHit> {
    val q = query.trim().lowercase()
    if (q.length < 2) return emptyList()
    val shows = LinkedHashMap<Int, Anime>()
    fun add(id: Int, title: String, poster: String?, format: String?) {
        if (id in shows) return
        shows[id] = AnimeCache.get(id) ?: Anime(
            id, title, title, null, poster, null, null, null, null, 0, 0,
            format?.ifEmpty { null }, 0, emptyList(), null,
        )
    }
    MyListStore.all(context).forEach { add(it.id, it.title, it.posterUrl, it.format) }
    WatchHistory.all(context).forEach { add(it.animeId, it.title, it.image, null) }
    Downloads.items.value.forEach { add(it.animeId, it.title, it.poster, null) }
    val hits = ArrayList<EpisodeHit>()
    for ((id, anime) in shows) {
        val list = AniListRepository.cachedTmdbEpisodes(id) ?: continue
        for (e in list) {
            val name = EpisodeTitles.clean(e.title, e.number) ?: continue
            if (name.lowercase().contains(q)) hits.add(EpisodeHit(anime, e, name))
        }
    }
    return hits
}

/** "1 Season, 148 Episodes". An AniList entry is one season. */
private fun countsText(a: Anime): String {
    if (a.format == "MOVIE") return "1 Season, 1 Episode"
    val n = a.episodes
    return if (n > 0) "1 Season, $n ${if (n == 1) "Episode" else "Episodes"}" else "1 Season"
}

@Composable
internal fun ColumnScope.SearchMode(
    viewModel: SearchViewModel,
    actions: CardActions,
    onPlay: (Int, Int) -> Unit,
    onOpenRoute: (String) -> Unit,
    backEnabled: Boolean,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val sections by viewModel.sections.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    var recents by remember { mutableStateOf(SearchHistory.all(context)) }
    val requester = remember { FocusRequester() }
    val query = sections.query

    fun close() {
        viewModel.clearSections()
        focusManager.clearFocus()
        onClose()
    }
    BackHandler(enabled = backEnabled) { if (focused) focusManager.clearFocus() else close() }
    LaunchedEffect(Unit) {
        if (viewModel.sections.value.query.isBlank()) {
            delay(60)
            try { requester.requestFocus() } catch (_: Exception) { }
        }
    }

    SearchBar(
        value = query,
        onValueChange = viewModel::onSearchText,
        onClear = { viewModel.onSearchText("") },
        onBack = { close() },
        onSearch = {
            if (query.isNotBlank()) recents = SearchHistory.add(context, query)
            focusManager.clearFocus()
        },
        onFocus = { focused = it },
        requester = requester,
    )

    Box(Modifier.weight(1f).fillMaxWidth()) {
        if (query.isBlank()) {
            RecentSearches(
                recents = recents,
                onPick = { viewModel.onSearchText(it); focusManager.clearFocus() },
                onRemove = { recents = SearchHistory.remove(context, it) },
                onClearAll = { recents = SearchHistory.clear(context) },
            )
        } else {
            SectionedResults(
                sections = sections,
                query = query,
                actions = actions,
                onPlay = onPlay,
                onViewAll = { onOpenRoute("sall:$it") },
                onOpened = { recents = SearchHistory.add(context, it) },
                onRetry = viewModel::retrySections,
            )
            if (sections.loading) {
                LinearProgressIndicator(
                    color = KiroBlue, trackColor = Color.Transparent,
                    modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
                )
            }
        }
    }
}

/** Flat 56 dp bar: back arrow, bold text field, clear ✕. */
@Composable
private fun SearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onFocus: (Boolean) -> Unit,
    requester: FocusRequester,
) {
    val sp = fitSp("Hun", 36.5f, CrBrand, FontWeight.Bold)
    val style = TextStyle(color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = sp)
    Row(Modifier.fillMaxWidth().height(56.dp).background(BarColor), verticalAlignment = Alignment.CenterVertically) {
        // Arrow centre is 28 dp from the left edge.
        Box(Modifier.padding(start = 4.dp).size(48.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_arrow_back), "Back", tint = Color.White, modifier = Modifier.size(24.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(KiroBlue),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.weight(1f).padding(start = 5.dp)
                .focusRequester(requester).onFocusChanged { onFocus(it.isFocused) },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            "Search", color = ListMuted, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                            fontSize = fitSp("Search", 64f, CrBrand, FontWeight.Bold), maxLines = 1,
                        )
                    }
                    inner()
                }
            },
        )
        if (value.isNotEmpty()) {
            Box(Modifier.padding(end = 8.dp).size(48.dp).clickable(onClick = onClear), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_close_x), "Clear", tint = Color.White, modifier = Modifier.size(24.dp))
            }
        } else {
            Spacer(Modifier.width(56.dp))
        }
    }
}

@Composable
private fun RecentSearches(
    recents: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    if (recents.isEmpty()) return
    val headSp = fitSp("Recent Searches", 179.5f, CrBrand, FontWeight.Bold)
    val clearSp = fitSp("Clear", 29f, CrBrand, FontWeight.Bold)
    val chipSp = fitSp("Frieren: Beyond Journey's End", 190.5f, CrBody, FontWeight.Normal)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // Heading centre 32.75 dp under the bar, first chip top 74 dp under it.
        Spacer(Modifier.height(12.75.dp))
        Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Recent Searches", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                fontSize = headSp, maxLines = 1, modifier = Modifier.weight(1f),
            )
            Text(
                "Clear", color = KiroBlue, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = clearSp, maxLines = 1,
                modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClearAll),
            )
        }
        Spacer(Modifier.height(21.25.dp))
        recents.forEach { r ->
            Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(42.5.dp).background(ChipBackground)) {
                Box(
                    Modifier.weight(1f).fillMaxHeight().clickable { onPick(r) }.padding(start = 13.dp, end = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(r, color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Normal, fontSize = chipSp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(ChipLine))
                Box(Modifier.width(40.dp).fillMaxHeight().clickable { onRemove(r) }, contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_close_x), "Remove", tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Results
// ---------------------------------------------------------------------------------------------

@Composable
private fun SectionedResults(
    sections: SearchSections,
    query: String,
    actions: CardActions,
    onPlay: (Int, Int) -> Unit,
    onViewAll: (String) -> Unit,
    onOpened: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val hits by produceState<List<EpisodeHit>>(emptyList(), query) {
        value = withContext(Dispatchers.Default) { episodeHits(context, query) }
    }
    // One age check for everything on screen (kids profiles hide what they may not see).
    val everyone = remember(sections.top, sections.series, sections.movies, hits) {
        (sections.top + sections.series + sections.movies + hits.map { it.anime }).distinctBy { it.id }
    }
    val allowed = approved(everyone).mapTo(HashSet()) { it.id }
    val top = sections.top.filter { it.id in allowed }.take(3)
    val series = sections.series.filter { it.id in allowed }
    val movies = sections.movies.filter { it.id in allowed }
    val episodes = hits.filter { it.anime.id in allowed }

    if (top.isEmpty() && series.isEmpty() && movies.isEmpty() && episodes.isEmpty()) {
        when {
            sections.error != null -> ErrorState(message = sections.error, onRetry = onRetry)
            sections.loaded && !sections.loading -> MessageState(title = "No results", subtitle = "Try a different title.")
        }
        return
    }

    val titleSp = fitSp("Hunter x Hunter 2011", 129f, CrBody, FontWeight.Normal)
    val subSp = fitSp("7 Seasons, 148 Episodes", 133f, CrBody, FontWeight.Normal)
    val tagSp = fitSp("Series", 32.5f, CrBody, FontWeight.Normal)
    val chipSp = fitSp("EN", 14.5f, CrBody, FontWeight.Normal)
    val headSp = fitSp("Top Results", 82.5f, CrBody, FontWeight.Normal)
    val viewSp = fitSp("View All", 44.5f, CrBrand, FontWeight.Bold)
    val look = RowLook(titleSp, subSp, tagSp, chipSp)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        var first = true
        fun LazyListScope.section(key: String, title: String, viewAll: Boolean, body: LazyListScope.() -> Unit) {
            val isFirst = first
            first = false
            item(key = "h:$key") { SectionHeader(title, isFirst, viewAll, headSp, viewSp) { onViewAll(key) } }
            body()
        }
        if (top.isNotEmpty()) section("top", "Top Results", false) {
            itemsIndexed(top, key = { _, a -> "top:${a.id}" }) { i, a ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                ResultRow(a, actions, look) { onOpened(a.displayTitle) }
            }
        }
        if (series.isNotEmpty()) section("series", "Series", series.size > 3 || sections.seriesMore) {
            itemsIndexed(series.take(3), key = { _, a -> "series:${a.id}" }) { i, a ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                ResultRow(a, actions, look) { onOpened(a.displayTitle) }
            }
        }
        if (movies.isNotEmpty()) section("movies", "Movies", movies.size > 3 || sections.moviesMore) {
            itemsIndexed(movies.take(3), key = { _, a -> "movies:${a.id}" }) { i, a ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                ResultRow(a, actions, look) { onOpened(a.displayTitle) }
            }
        }
        if (episodes.isNotEmpty()) section("episodes", "Episodes", episodes.size > 3) {
            itemsIndexed(episodes.take(3), key = { _, h -> "ep:${h.anime.id}:${h.episode.number}" }) { i, h ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                EpisodeRow(h, actions, look) { onPlay(h.anime.id, h.episode.number) }
            }
        }
    }
}

private class RowLook(val titleSp: TextUnit, val subSp: TextUnit, val tagSp: TextUnit, val chipSp: TextUnit)

/** Section title (regular white) with an optional blue "View All". First header cap top 18 dp under the bar. */
@Composable
private fun SectionHeader(title: String, first: Boolean, viewAll: Boolean, headSp: TextUnit, viewSp: TextUnit, onViewAll: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(if (first) 14.dp else 24.5.dp))
        Row(Modifier.fillMaxWidth().height(20.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Normal, fontSize = headSp, maxLines = 1, modifier = Modifier.weight(1f))
            if (viewAll) {
                Text(
                    "View All", color = KiroBlue, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = viewSp, maxLines = 1,
                    modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onViewAll),
                )
            }
        }
        Spacer(Modifier.height(8.5.dp))
    }
}

/** A series / movie row: 160x90 tile, then title, counts, tag + language chips, and the ⋮ menu. */
@Composable
private fun ResultRow(a: Anime, actions: CardActions, look: RowLook, onOpen: () -> Unit) {
    val dubbed = a.id in actions.dubIds
    Box(
        Modifier.fillMaxWidth().height(90.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onOpen(); actions.open(a) },
    ) {
        WideTile(a, Modifier.padding(start = 16.dp).size(width = 160.dp, height = 90.dp))
        Column(Modifier.padding(start = 188.dp, end = 48.dp)) {
            Spacer(Modifier.height(7.75.dp))
            LineBox(21.5.dp) { Text(a.displayTitle, color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Normal, fontSize = look.titleSp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            LineBox(21.5.dp) { Text(countsText(a), color = ListMuted, fontFamily = CrBody, fontWeight = FontWeight.Normal, fontSize = look.subSp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(6.25.dp))
            LineBox(22.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (a.format == "MOVIE") "Movie" else "Series", color = HistoryTeal, fontFamily = CrBody, fontWeight = FontWeight.Normal, fontSize = look.tagSp, maxLines = 1)
                    Spacer(Modifier.width(10.dp))
                    Chips(look.chipSp, dubbed, a)
                }
            }
        }
        MoreButton(a, actions, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun LineBox(height: Dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.CenterStart) { content() }
}

@Composable
private fun Chips(chipSp: TextUnit, dubbed: Boolean, anime: Anime) {
    val marks = com.biaruuu.kiro.ui.components.rememberCardMarks(anime)
    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        if (marks.enAudio) LangChip("EN", R.drawable.ic_mic_outline, chipSp, 16.dp, 10.dp)
        if (marks.enSubs) LangChip("EN", R.drawable.ic_subtitles, chipSp, 17.dp, 14.dp)
        if (dubbed) LangChip("FIL", R.drawable.ic_mic_outline, chipSp, 16.dp, 10.dp)
    }
}

/** The ⋮ button (centre 28 dp from the right edge, 68 dp under the row top) and its menu. */
@Composable
private fun MoreButton(a: Anime, actions: CardActions, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    val inList = a.id in actions.inList
    // Centre 28 dp from the right edge and 68 dp under the row top; the 196 dp menu opens to its left.
    Box(modifier.padding(end = 8.dp).offset(y = 48.dp).size(40.dp)) {
        Box(
            Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { menu = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = ListMuted, modifier = Modifier.size(26.dp))
        }
        if (menu) {
            val completed = remember { actions.isCompleted(a) }
            KiroMenu(expanded = true, onDismiss = { menu = false }, offset = DpOffset((-156).dp, (-12).dp)) {
                KiroMenuItem(if (inList) "Remove from Watchlist" else "Add to Watchlist") { menu = false; actions.toggleList(a) }
                KiroMenuItem("Watch Now") { menu = false; actions.watchNow(a) }
                KiroMenuItem("Share") { menu = false; actions.share(a) }
                KiroMenuItem(if (completed) "Mark as Unwatched" else "Mark as Watched") { menu = false; actions.mark(a, completed) }
            }
        }
    }
}

/** An episode: still 160x90 with a duration pill, series name, episode name, "E20" + chips. */
@Composable
private fun EpisodeRow(h: EpisodeHit, actions: CardActions, look: RowLook, onPlay: () -> Unit) {
    val a = h.anime
    val still = h.episode.thumbnailUrl ?: a.posterUrl
    Box(
        Modifier.fillMaxWidth().height(90.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onPlay),
    ) {
        Box(Modifier.padding(start = 16.dp).size(width = 160.dp, height = 90.dp).background(TileSurface)) {
            AsyncImage(model = still, contentDescription = h.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            val minutes = h.episode.durationMinutes
            if (minutes > 0) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(2.dp))
                        .background(Color(0x99000000)).padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text("${minutes}m", color = Color.White, fontFamily = CrBody, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
        Column(Modifier.padding(start = 188.dp, end = 48.dp)) {
            Spacer(Modifier.height(7.75.dp))
            LineBox(21.5.dp) { Text(a.displayTitle, color = ListMuted, fontFamily = CrBody, fontWeight = FontWeight.Normal, fontSize = look.subSp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            LineBox(21.5.dp) { Text(h.name, color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Normal, fontSize = look.titleSp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(6.25.dp))
            LineBox(22.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("E${h.episode.number}", color = ListMuted, fontFamily = CrBody, fontWeight = FontWeight.Normal, fontSize = look.tagSp, maxLines = 1)
                    Spacer(Modifier.width(10.dp))
                    Chips(look.chipSp, a.id in actions.dubIds, a)
                }
            }
        }
        MoreButton(a, actions, Modifier.align(Alignment.TopEnd))
    }
}

/**
 * The wide 16:9 tile: the TMDB title logo on the left over black, the cover art on the right fading into the black.
 * Without a logo the title is written in the logo area, so the tile is never empty.
 */
@Composable
private fun WideTile(a: Anime, modifier: Modifier) {
    val settled = com.biaruuu.kiro.ui.components.rememberSettledMeta(a)
    val logo = settled?.meta?.logoUrl
    Box(modifier.background(Color.Black)) {
        Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.52f).background(TileSurface)) {
            if (!a.posterUrl.isNullOrEmpty()) {
                AsyncImage(
                    model = a.posterUrl, contentDescription = null, contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(0.4f)
                    .background(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent))),
            )
        }
        Box(
            Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(0.56f)
                .padding(start = 10.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (!logo.isNullOrEmpty()) {
                AsyncImage(model = logo, contentDescription = a.displayTitle, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            } else if (settled != null) {
                Text(
                    a.displayTitle, color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// View All (Series / Movies / Episodes)
// ---------------------------------------------------------------------------------------------

/** Full list of one section for the text in the Search field. [kind] is "series", "movies" or "episodes". */
@Composable
fun SearchViewAllPage(
    kind: String,
    onBack: () -> Unit,
    onAnimeClick: (Anime) -> Unit,
    onPlay: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = viewModel(),
) {
    val sections by viewModel.sections.collectAsStateWithLifecycle()
    val dubAll by TagalogDub.shows.collectAsStateWithLifecycle()
    val dubIds = remember(dubAll) { dubAll.map { it.id }.toSet() }
    val actions = rememberCardActions(onAnimeClick, onPlay, dubIds)
    val context = LocalContext.current
    val hits by produceState<List<EpisodeHit>>(emptyList(), sections.query) {
        value = if (kind == "episodes") withContext(Dispatchers.Default) { episodeHits(context, sections.query) } else emptyList()
    }
    val rows = when (kind) { "movies" -> sections.movies; "episodes" -> hits.map { it.anime }; else -> sections.series }
    val allowed = approved(rows.distinctBy { it.id }).mapTo(HashSet()) { it.id }
    val title = when (kind) { "movies" -> "Movies"; "episodes" -> "Episodes"; else -> "Series" }
    val titleSp = fitSp("Hunter x Hunter 2011", 129f, CrBody, FontWeight.Normal)
    val subSp = fitSp("7 Seasons, 148 Episodes", 133f, CrBody, FontWeight.Normal)
    val tagSp = fitSp("Series", 32.5f, CrBody, FontWeight.Normal)
    val chipSp = fitSp("EN", 14.5f, CrBody, FontWeight.Normal)
    val look = RowLook(titleSp, subSp, tagSp, chipSp)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val nearEnd by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, rows.size) {
        if (nearEnd && kind != "episodes") viewModel.loadMoreSection(kind == "movies")
    }

    Column(modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        ListsPageHeader(title, back = true, onClose = onBack, divider = true, titleFit = "Seasons" to 79f)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val shown = rows.filter { it.id in allowed }
            if (shown.isEmpty()) {
                MessageState(title = "No results", subtitle = "Try a different title.")
            } else {
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
                    if (kind == "episodes") {
                        itemsIndexed(hits.filter { it.anime.id in allowed }, key = { _, h -> "ep:${h.anime.id}:${h.episode.number}" }) { i, h ->
                            if (i > 0) Spacer(Modifier.height(8.dp))
                            EpisodeRow(h, actions, look) { onPlay(h.anime.id, h.episode.number) }
                        }
                    } else {
                        itemsIndexed(shown, key = { _, a -> "all:${a.id}" }) { i, a ->
                            if (i > 0) Spacer(Modifier.height(8.dp))
                            ResultRow(a, actions, look) { SearchHistory.add(context, a.displayTitle) }
                        }
                    }
                }
            }
        }
    }
}
