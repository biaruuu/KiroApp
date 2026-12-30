package com.biaruuu.kiro.ui.detail

import com.biaruuu.kiro.data.stream.audioName
import com.biaruuu.kiro.ui.theme.KiroText
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.biaruuu.kiro.ui.components.DetailSkeleton
import com.biaruuu.kiro.ui.components.EpisodeSkeletonRow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biaruuu.kiro.data.WatchHistory
import com.biaruuu.kiro.data.AnimeCache
import com.biaruuu.kiro.data.LangFacts
import com.biaruuu.kiro.data.isEnglish
import com.biaruuu.kiro.data.stream.StreamRequest
import com.biaruuu.kiro.ui.home.canResume
import com.biaruuu.kiro.ui.home.watchTarget
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.AnimeDetail
import com.biaruuu.kiro.data.EpisodeInfo
import com.biaruuu.kiro.data.AppSettings
import com.biaruuu.kiro.data.MyListStore
import com.biaruuu.kiro.data.SeasonEntry
import com.biaruuu.kiro.ui.components.AgeTile
import com.biaruuu.kiro.ui.components.AudioSubLine
import com.biaruuu.kiro.ui.components.CrPosterCard
import com.biaruuu.kiro.ui.components.ErrorState
import com.biaruuu.kiro.ui.components.TitleLogo
import com.biaruuu.kiro.ui.components.ageLabel
import com.biaruuu.kiro.ui.components.rememberTmdbMeta
import com.biaruuu.kiro.ui.home.heroGenres
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.CrunchyrollType
import com.biaruuu.kiro.ui.theme.KiroAccent
import com.biaruuu.kiro.ui.theme.KiroBlue
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import com.biaruuu.kiro.ui.components.fitSp

private val Bg = Color(0xFF000000)
private val MutedText = Color(0xFFA0A0A8)
private val TabMuted = Color(0xFFA1A1A1)
private val TabDivider = Color(0xFF242529)
private val GenreText = Color(0xFFDADADA)
private val ChipText = GenreText

private val SheetBackground = com.biaruuu.kiro.ui.theme.KiroSurface
private val CrSheet = Color(0xFF26262B)
private val ThumbBackground = com.biaruuu.kiro.ui.theme.KiroSurfaceHigh
private val ContentMax = 640.dp
private val HeaderBarHeight = 56.dp

@Composable
fun DetailScreen(
    animeId: Int,
    stillInStack: () -> Boolean,
    onBack: () -> Unit,
    onOpenAnime: (Int) -> Unit,
    onMore: (Int) -> Unit,
    onPlay: (animeId: Int, episode: Int) -> Unit,
    onCreateKirolist: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val root: DetailViewModel = viewModel(key = "detail-$animeId", factory = DetailViewModel.Factory(animeId))
    // Keep the selection across player and More Details overlays, but open a fresh
    // session when the user later taps the original series again.
    DisposableEffect(root) {
        onDispose { if (!stillInStack()) root.resetPage() }
    }
    var selection by remember(animeId) { mutableStateOf(root.selected) }
    val current = selection
    val activeId = current.animeId
    com.biaruuu.kiro.ui.components.RatingGate(activeId,onBack) {
    val vm = if (activeId == animeId) root else viewModel<DetailViewModel>(
        key = "detail-$activeId", factory = DetailViewModel.Factory(activeId),
    )
    LaunchedEffect(vm) { vm.ensureLoaded() }
    androidx.compose.runtime.key(current) {
        val state by vm.state.collectAsStateWithLifecycle()
        val base = state.base

        val baseDensity = LocalDensity.current
        // Details page only: keep rows, tabs, chips and cards compact even when the phone's font size is large.
        val compactDensity = remember(baseDensity) { androidx.compose.ui.unit.Density(baseDensity.density, minOf(baseDensity.fontScale, 1.15f)) }
        androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides compactDensity) {
            CrunchyrollType {
                Box(modifier = modifier.fillMaxSize().background(Bg)) {
                    when {
                        // With ani.zip's episodes and a known title the page still works while AniList is unavailable.
                        state.detail == null && state.error != null && (state.base == null || state.episodes.isEmpty()) -> {
                            Box(Modifier.statusBarsPadding()) { ErrorState(state.error!!, onRetry = vm::load) }
                            BackButton(onBack)
                        }
                        base == null -> {
                            Box(Modifier.statusBarsPadding()) { DetailSkeleton() }
                            BackButton(onBack)
                        }
                        else -> DetailContent(
                            anime = base,
                            detail = state.detail,
                            trailers = state.trailers,
                            loadingMore = state.loading,
                            onBack = onBack,
                            onOpenAnime = onOpenAnime,
                            onMore = onMore,
                            onPlay = onPlay,
                            onCreateKirolist = onCreateKirolist,
                            episodesFromState = state.episodes,
                            seasonsFromState = state.seasons,
                            similar = com.biaruuu.kiro.ui.components.approved(state.similar.distinctBy { it.id }),
                            root = root,
                            selection = current,
                            onSeason = { choice, options ->
                                root.picker = options
                                root.selected = choice.key
                                root.jumpToEpisodes = true
                                root.savedIndex = 0
                                root.savedOffset = 0
                                if (activeId != choice.key.animeId) vm.leaveSeason()
                                selection = choice.key
                            },
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.fluent_dismiss_regular),
            contentDescription = "Close",
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailContent(
    anime: Anime,
    detail: AnimeDetail?,
    trailers: List<String>,
    loadingMore: Boolean,
    onBack: () -> Unit,
    onOpenAnime: (Int) -> Unit,
    onMore: (Int) -> Unit,
    onPlay: (Int, Int) -> Unit,
    onCreateKirolist: () -> Unit,
    episodesFromState: List<EpisodeInfo>,
    seasonsFromState: List<SeasonEntry>,
    similar: List<Anime>,
    root: DetailViewModel,
    selection: SeasonKey,
    onSeason: (SeasonChoice, List<SeasonChoice>) -> Unit,
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    // Keep the artwork full bleed while limiting the logo height on short screens.
    val rootView = androidx.compose.ui.platform.LocalView.current
    val windowHeightDp = with(density) { rootView.rootView.height.toDp() }.let {
        if (it.value > 100f) it else config.screenHeightDp.dp
    }
    val logoBottom = minOf(
        windowHeightDp * (if (landscape) 0.55f else 0.529f),
        (config.screenWidthDp * 1.175f).dp,
        560.dp,
    )
    val heroHeight = logoBottom + 37.dp
    val logoWidth = (config.screenWidthDp * 0.64f).dp.coerceAtMost(250.dp)
    val actionSp = 10.sp
    val moreSp = 12.sp
    val downloadAllSp = 12.sp
    val ctaSp = 16.sp
    val seasonSp = 16.sp
    // The video is 16:9. Make it just big enough to cover the hero (like CSS "cover"), centered
    // and clipped, so it fills the hero from top to bottom instead of sitting in a strip.
    val coverWidth = maxOf(config.screenWidthDp.dp, heroHeight * (16f / 9f)) * 1.08f
    val coverHeight = coverWidth * (9f / 16f)
    val episodeCols = if (config.screenWidthDp >= 840) 2 else 1
    val similarCols = when { config.screenWidthDp >= 840 -> 4; config.screenWidthDp >= 600 -> 3; else -> 2 }
    val gridMax = if (episodeCols == 2 || similarCols > 2) 960.dp else ContentMax
    val columnDp = if (episodeCols == 2) (minOf(config.screenWidthDp.toFloat(), 960f) - 40f) / 2f else minOf(config.screenWidthDp.toFloat(), 640f)
    // 160 dp thumbnails at 360 dp wide (44% of the column), shrinking on narrow phones so the title keeps room.
    val thumbWidth = ((columnDp - 40f) / 2f).coerceIn(112f, 160f).dp
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val sidePad = PaddingValues(
        start = cutout.calculateLeftPadding(LayoutDirection.Ltr),
        end = cutout.calculateRightPadding(LayoutDirection.Ltr),
    )
    val headerPx = WindowInsets.statusBars.getTop(density) + with(density) { HeaderBarHeight.toPx() }
    val meta by rememberTmdbMeta(anime)
    val dubShows by com.biaruuu.kiro.data.TagalogDub.shows.collectAsStateWithLifecycle()
    val dubbed = remember(dubShows, anime.id) { dubShows.any { it.id == anime.id } }

    // Sound is on as soon as the trailer plays; the speaker button mutes it.
    var muted by rememberSaveable { mutableStateOf(false) }
    // Trailers come best-first; when one cannot be embedded or never starts, try the next.
    val trailerIds = trailers
    var trailerIndex by remember(trailerIds) { mutableIntStateOf(0) }
    var trailerPlaying by remember(trailerIds, trailerIndex) { mutableStateOf(false) }
    var showSeasons by rememberSaveable { mutableStateOf(false) }
    var showSort by rememberSaveable { mutableStateOf(false) }
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var showKirolists by rememberSaveable { mutableStateOf(false) }
    var confirmAll by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(root.savedTab) }
    val cloudVersion by com.biaruuu.kiro.data.CloudSync.version.collectAsStateWithLifecycle()
    val sortPrefs = remember { context.getSharedPreferences("episode_sort", 0) }
    var newestFirst by rememberSaveable { mutableStateOf(sortPrefs.getBoolean("newest", false)) }
    val watchedVersion by com.biaruuu.kiro.data.WatchedStore.version.collectAsStateWithLifecycle()
    var inList by remember(anime.id, cloudVersion) { mutableStateOf(MyListStore.isInList(context, anime.id)) }
    DisposableEffect(context, anime.id, cloudVersion) {
        val observer = MyListStore.observe(context) { inList = MyListStore.isInList(context, anime.id) }
        onDispose { observer.run() }
    }
    val watchedEps = remember(watchedVersion, anime.id) { com.biaruuu.kiro.data.WatchedStore.watchedEpisodes(context, anime.id) }
    val completedByMe = remember(watchedVersion, anime.id) { com.biaruuu.kiro.data.WatchedStore.isCompleted(context, anime.id) }
    var rewatch by remember { mutableStateOf<Int?>(null) }
    rewatch?.let { n ->
        com.biaruuu.kiro.ui.components.RewatchDialog(
            onNo = { rewatch = null },
            onYes = {
                rewatch = null
                com.biaruuu.kiro.ui.components.ReplayRequest.start(anime.id,n)
                onPlay(anime.id, n)
            },
        )
    }

    // Every trailer gets two chances (a slow start or a one-off error shouldn't hide it for good).
    val trailerId = if (trailerIds.isNotEmpty() && trailerIndex < trailerIds.size * 2) trailerIds[trailerIndex % trailerIds.size] else null

    val allEpisodes = remember(detail, episodesFromState) { episodesFromState.ifEmpty { detail?.episodes.orEmpty() } }
    val history = remember(anime.id, watchedVersion, cloudVersion) {
        WatchHistory.all(context).filter { it.animeId == anime.id && it.canResume() && it.episode !in watchedEps }
    }
    val releases by com.biaruuu.kiro.data.ReleaseTimes.board.collectAsStateWithLifecycle()
    LaunchedEffect(anime.id) { com.biaruuu.kiro.data.ReleaseTimes.ensure(context) }
    // The first episode not yet out with English subs, when the schedule knows; else AniList's next one.
    val upcomingNumber = remember(releases, anime.id, detail) {
        val times = com.biaruuu.kiro.data.ReleaseTimes
        val japan = detail?.nextEpisode ?: 0
        val out = times.released(anime.id, times.SUB)
        val trusted = out != null && (
            if (japan > 0) kotlin.math.abs(out + 1 - japan) <= 2
            else times.upcoming(anime.id, times.SUB)?.episode == out + 1
        )
        if (out != null && trusted) out + 1 else japan
    }
    val allAired = remember(allEpisodes, upcomingNumber, anime.status) {
        releasedEpisodes(allEpisodes, upcomingNumber, anime.status).sortedBy { it.number }
    }
    val seasons = remember(anime, seasonsFromState, allAired, root.picker) {
        seasonChoices(anime, seasonsFromState, allAired, root.picker)
    }
    val selected = seasons.firstOrNull { it.key == selection }
        ?: seasons.firstOrNull { it.key.animeId == anime.id && it.contains(history.firstOrNull()?.episode ?: 1) }
        ?: seasons.first { it.key.animeId == anime.id }
    val releasedAsc = remember(allAired, selected) { allAired.filter { selected.contains(it.number) }.distinctBy { it.number } }
    val released = remember(releasedAsc, newestFirst) { if (newestFirst) releasedAsc.asReversed() else releasedAsc }
    val groups = remember(released, episodeCols) { released.chunked(episodeCols) }
    val nextEp = upcomingNumber.takeIf { it > 0 && selected.contains(it) } ?: 0
    val nextAt = com.biaruuu.kiro.data.ReleaseTimes.at(anime.id, com.biaruuu.kiro.data.ReleaseTimes.SUB, nextEp)
        ?: detail?.nextAiringAt?.takeIf { nextEp == detail?.nextEpisode } ?: 0L
    val downloads by com.biaruuu.kiro.data.Downloads.items.collectAsStateWithLifecycle()
    val localEpisodes = remember(downloads, anime.id) {
        downloads.asSequence().filter { it.animeId == anime.id }.associateBy { it.episode }
    }
    val downloadScope = rememberCoroutineScope()

    val downloader = rememberEpisodeDownloads(anime, detail, releasedAsc, localEpisodes)
    fun shareAnime() {
        com.biaruuu.kiro.ui.components.KiroShare.open(anime.id, anime.displayTitle, anime.heroUrl ?: anime.posterUrl)
    }
    fun markSeriesWatched() {
        com.biaruuu.kiro.ui.components.MarkWatched.series(
            context, anime.id, anime.displayTitle, anime.posterUrl.orEmpty(), allAired.maxOfOrNull { it.number } ?: 0,
        )
    }
    fun toggleList() {
        if (!com.biaruuu.kiro.data.CloudSync.allowed(context)) {
            com.biaruuu.kiro.data.CloudSync.requireLogin(context)
            return
        }
        inList = MyListStore.toggle(context, anime)
        com.biaruuu.kiro.ui.components.KiroToast.show(if (inList) "Added to Watchlist" else "Removed from Watchlist")
    }
    fun playEpisode(number: Int) {
        if (number in watchedEps) rewatch = number else onPlay(anime.id, number)
    }
    val dubbedEpisodes = remember(dubShows, anime.id) {
        if (dubbed) com.biaruuu.kiro.data.TagalogDub.episodeNumbers(anime.id) else emptySet()
    }
    val nowSeconds by produceState(System.currentTimeMillis() / 1000) {
        while (true) {
            delay(1_000)
            value = System.currentTimeMillis() / 1000
        }
    }

    val target = remember(releasedAsc, watchedEps, history, selected) {
        watchTarget(releasedAsc.map { it.number }, watchedEps,
            history.firstOrNull { selected.contains(it.episode) }?.episode, selected::display)
    }
    val ctaEpisode = target.episode
    val ctaLabel = target.label
    val listState = rememberLazyListState(root.savedIndex, root.savedOffset)
    LaunchedEffect(loadingMore) {
        if (root.jumpToEpisodes && !loadingMore) {
            listState.scrollToItem(3, -headerPx.toInt())
            root.jumpToEpisodes = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (root.selected == selection) {
                root.savedIndex = listState.firstVisibleItemIndex
                root.savedOffset = listState.firstVisibleItemScrollOffset
            }
        }
    }
    // The art is a fixed layer; the first list item is a see-through spacer, so scrolling it away is the scroll
    // distance that dims the art. Everything after the spacer (logo, meta, tabs, episodes) slides over the art.
    // The logo box is a fixed 64 dp (bottom-aligned, then 8 dp padding), so the logo's bottom edge is spacer + 64 dp.
    val spacerHeight = (logoBottom - 64.dp).coerceAtLeast(120.dp)
    val spacerPx = with(density) { spacerHeight.toPx() }
    val dim by remember(spacerPx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / (spacerPx * 0.75f)).coerceIn(0f, 1f)
        }
    }
    // 0 = clear over the art, 1 = dark blurred bar with the title; flips once the logo has scrolled under it.
    val frost by remember(headerPx) {
        derivedStateOf {
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "logo" }
            if (info != null) 1f - ((info.offset + info.size - headerPx) / with(density) { 40.dp.toPx() }).coerceIn(0f, 1f)
            else if (listState.firstVisibleItemIndex > 1) 1f else 0f
        }
    }
    val artVisible by remember { derivedStateOf { dim < 1f } }
    val hazeState = remember { HazeState() }
    val blurOn = remember { !com.biaruuu.kiro.data.CrashLog.blurDisabled(context.applicationContext) }
    // When the catalog already identified this season, start beside the Details request.
    // Only the verified aired list can enable playback or downloads.
    val malId = detail?.malId ?: AnimeCache.malId(anime.id)
    val initialEpisode = if (loadingMore && malId > 0) {
        history.firstOrNull { selected.contains(it.episode) }?.episode
            ?: selected.key.first.takeIf { anime.status == "FINISHED" || anime.status == "RELEASING" }
    } else null
    if (!showSeasons && tab == 0) {
        EpisodeLanguageChecks(anime, malId, ctaEpisode ?: initialEpisode, listState, groups)
    }
    // Tab switching: fade the content out, swap it, and (when the page was scrolled past the tab bar) put the list back
    // where that tab was last left, or just under the header the first time. Then fade in.
    val tabSaved = remember { HashMap<Int, Pair<Int, Int>>() }
    val fade = remember { Animatable(1f) }
    val fadeMod = Modifier.graphicsLayer { alpha = fade.value }
    fun switchTab(new: Int) {
        if (new == tab) return
        downloadScope.launch {
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "tabs" }
            val past = if (info != null) info.offset < headerPx else listState.firstVisibleItemIndex > 3
            if (past) tabSaved[tab] = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            fade.animateTo(0f, tween(75))
            tab = new
            root.savedTab = new
            if (past) {
                val saved = tabSaved[new]
                if (saved != null && saved.first > 3) listState.scrollToItem(saved.first, saved.second)
                else listState.scrollToItem(3, -headerPx.toInt())
            }
            fade.animateTo(1f, tween(75))
        }
    }
    val seasonName = selected.name
    BackHandler(enabled = showSeasons) { showSeasons = false }

    Box(
        modifier = Modifier.fillMaxSize().pointerInput(showSeasons) {
            if (showSeasons) return@pointerInput
            // Swipe sideways to switch tabs; vertical scrolling is untouched because the list consumes it first.
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = {
                    val threshold = 80.dp.toPx()
                    if (total < -threshold && tab == 0) switchTab(1) else if (total > threshold && tab == 1) switchTab(0)
                },
                onHorizontalDrag = { _, dx -> total += dx },
            )
        },
    ) {
      Box(modifier = Modifier.fillMaxSize()) {
        // ---- Fixed hero: textless art (and trailer). It stays put and darkens while the page scrolls over it ----
        Box(modifier = Modifier.fillMaxWidth().height(heroHeight).align(Alignment.TopCenter).clipToBounds().background(Color.Black)) {
            com.biaruuu.kiro.ui.components.HdArtwork(anime, Modifier.fillMaxSize(), alignment = Alignment.TopCenter)
            if (!showSeasons && artVisible && trailerId != null && AppSettings.autoplayPreviews(context)) {
                val alpha by animateFloatAsState(
                    if (trailerPlaying) 1f else 0.01f,
                    tween(500),
                    label = "trailer-fade",
                )
                androidx.compose.runtime.key(trailerId) {
                    LaunchedEffect(trailerId) {
                        // Give each video 25 seconds to start before moving on.
                        delay(25_000)
                        if (!trailerPlaying) trailerIndex++
                    }
                    TrailerPlayer(
                        videoId = trailerId,
                        muted = muted,
                        onPlaying = { trailerPlaying = true },
                        onFailed = { trailerIndex++ },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .requiredSize(coverWidth, coverHeight)
                            .alpha(alpha),
                    )
                }
            }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.Transparent, .40f to Color.Transparent, .60f to Bg.copy(alpha = .18f),
                .75f to Bg.copy(alpha = .50f), .88f to Bg.copy(alpha = .88f), 1f to Bg,
            )))
            // Darkens as the page scrolls over it.
            Box(modifier = Modifier.matchParentSize().graphicsLayer { alpha = dim }.background(Bg))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().then(if (blurOn) Modifier.hazeSource(state = hazeState) else Modifier),
            state = listState,
            contentPadding = sidePad,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // See-through spacer: the fixed art shows through it. It also swallows taps so the video never shows
            // YouTube's own controls (the list covers the whole screen).
            item(key = "spacer") { Spacer(Modifier.fillMaxWidth().height(spacerHeight)) }
            item(key = "logo") {
                Box(
                    modifier = Modifier.widthIn(max = ContentMax).fillMaxWidth()
                        .padding(horizontal = 16.dp).padding(bottom = 8.dp).height(64.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    TitleLogo(
                        logoUrl = meta?.takeIf { it.textlessCardUrl != null }?.logoUrl,
                        contentDescription = anime.displayTitle,
                        alignment = Alignment.BottomCenter,
                        maxHeight = 64.dp,
                        modifier = Modifier.width(logoWidth),
                    ) {
                        Text(
                            anime.displayTitle,
                            color = Color.White,
                            fontFamily = CrBrand,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            lineHeight = 32.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (trailerId != null && trailerPlaying) {
                        Box(
                            modifier = Modifier.align(Alignment.BottomEnd)
                                .size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).clickable { muted = !muted },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(if (muted) R.drawable.fluent_speaker_mute_filled else R.drawable.fluent_speaker_filled),
                                contentDescription = if (muted) "Unmute" else "Mute",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // ---- Meta, rating, actions, description ----
            item(key = "info") {
                Column(
                    modifier = Modifier.widthIn(max = ContentMax).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val genres = remember(anime, detail) { detailGenres(anime) }
                    val summary by remember(anime.id) { LangFacts.title(anime.id) }.collectAsStateWithLifecycle()
                    val languages = summary.second
                    val saved = remember(localEpisodes) { localEpisodes.values.filter { it.completed } }
                    // Age tile and chips on the left, every genre and tag on the right over two centred lines.
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (genres.isEmpty()) Arrangement.Center else Arrangement.Start,
                    ) {
                        ageLabel(meta)?.let {
                            AgeTile(it, minWidth = 30.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        AudioSubLine(dubbed = dubbed, color = ChipText, size = 12, iconSize = 16, gap = 4,
                            enAudio = languages.enAudio || saved.any { it.audio == "English" },
                            enSubs = languages.enSubs || saved.any { it.subtitles.any { track -> track.isEnglish() } })
                        if (genres.isNotEmpty()) {
                            Spacer(Modifier.width(16.dp))
                            GenreBlock(genres, Modifier.weight(1f))
                        }
                    }
                    val countsVersion by com.biaruuu.kiro.data.AniZip.version.collectAsStateWithLifecycle()
                    val counts = remember(anime.id, countsVersion, releases) { LangFacts.counts(anime.id) }
                    // ani.zip can list extras (a film with ten parts), so never count past the known number of episodes.
                    val limit = anime.episodes.takeIf { it > 0 } ?: Int.MAX_VALUE
                    val countLine = listOfNotNull(
                        counts.sub.takeIf { it > 0 }?.let { "Sub: ${minOf(it, limit)}" },
                        counts.dub?.takeIf { it > 0 }?.let { "Dub: ${minOf(it, limit)}" } ?: "Dub".takeIf { counts.partDub },
                    ).joinToString("  •  ")
                    if (countLine.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(countLine, color = GenreText, fontFamily = CrBody, fontSize = 13.sp, maxLines = 1)
                    }
                    val rate = ratingLabel(anime.averageScore, detail?.ratingCount ?: 0)
                    if (rate != null) {
                        Spacer(Modifier.height(9.dp))
                        Row(
                            modifier = Modifier.height(28.dp).padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StarsRow(anime.averageScore / 20f)
                            Spacer(Modifier.width(10.dp))
                            Text("Average: ", color = GenreText, fontFamily = CrBody, fontSize = 14.sp, maxLines = 1)
                            Text(rate.substringBefore(' '), color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                            val count = rate.substringAfter(' ', "")
                            if (count.isNotEmpty()) {
                                Spacer(Modifier.width(3.dp))
                                Text(count, color = GenreText, fontFamily = CrBody, fontSize = 14.sp, maxLines = 1)
                            }
                        }
                    }
                    Spacer(Modifier.height(17.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        CrAction(
                            label = "My List",
                            icon = R.drawable.fluent_add_regular,
                            labelSize = actionSp,
                        ) { showKirolists = true }
                        CrAction(label = "Share", icon = R.drawable.ic_share_nodes, labelSize = actionSp) { shareAnime() }
                    }
                    // Not a button: finishing an anime earns this shimmering medal automatically.
                    if (completedByMe) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            com.biaruuu.kiro.ui.components.AnimatedAsset(awardDesign, Modifier.height(38.dp).width(30.dp))
                            Image(
                                painter = painterResource(R.drawable.completed_green),
                                contentDescription = "Completed",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.height(30.dp),
                            )
                        }
                    }
                    val text = remember(anime) { synopsis(anime).replace(Regex("\\s+"), " ").trim() }
                    if (text.isNotEmpty()) {
                        Spacer(Modifier.height(11.dp))
                        Text(
                            text,
                            modifier = Modifier.padding(horizontal = 4.dp),
                            color = Color.White,
                            fontFamily = CrBody,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "More Details",
                            color = KiroBlue,
                            fontFamily = CrBrand,
                            fontWeight = FontWeight.Bold,
                            fontSize = moreSp,
                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onMore(anime.id) }.padding(horizontal = 8.dp, vertical = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            // ---- Tabs ----
            item(key = "tabs") {
                Box(Modifier.widthIn(max = gridMax).fillMaxWidth()) {
                    DetailTabs(tab, onSelect = ::switchTab)
                }
            }

            if (tab == 0) {
                item(key = "season") {
                    Column(fadeMod.widthIn(max = gridMax).fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 17.dp).height(50.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).fillMaxHeight().clickable { showSeasons = true },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(painterResource(R.drawable.ic_caret_down_filled), null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(9.dp))
                                Text(
                                    seasonName,
                                    color = Color.White,
                                    fontFamily = CrBrand,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = seasonSp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            Box(
                                modifier = Modifier.size(44.dp).clip(CircleShape).clickable { showSort = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.fluent_more_vertical_regular), "Sort episodes", tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(TabDivider))
                    }
                }
                item(key = "controls") {
                    Row(
                        modifier = fadeMod.widthIn(max = gridMax).fillMaxWidth().padding(start = 14.dp, end = 10.dp).height(48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp).clip(CircleShape).clickable { showSort = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.ic_sort_bars), "Sort episodes", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        if (released.isNotEmpty()) {
                            Row(
                                modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { confirmAll = true }.padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Download All", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = downloadAllSp)
                                Spacer(Modifier.width(8.dp))
                                Icon(painterResource(R.drawable.fluent_arrow_download_regular), null, tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                }
                if (detail == null && loadingMore) {
                    item(key = "loading") {
                        Column(modifier = fadeMod.widthIn(max = gridMax).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            repeat(3) {
                                EpisodeSkeletonRow()
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
                if (nextEp > 0) {
                    item(key = "countdown") {
                        val still = allEpisodes.firstOrNull { it.number == nextEp }?.thumbnailUrl
                        Box(fadeMod.widthIn(max = gridMax).fillMaxWidth()) {
                            CountdownRow(
                                thumbWidth = thumbWidth,
                                number = nextEp,
                                label = if (nextAt > 0) countdownLabel(nextAt - nowSeconds) else "Coming soon",
                                image = still ?: anime.heroUrl,
                            )
                        }
                    }
                }
                items(groups, key = { it.first().number }, contentType = { "episode" }) { group ->
                    Row(fadeMod.widthIn(max = gridMax).fillMaxWidth().padding(horizontal = if (episodeCols > 1) 8.dp else 0.dp)) {
                        group.forEach { episode ->
                            Box(Modifier.weight(1f)) {
                                val download = localEpisodes[episode.number]
                                val offline = download?.takeIf { it.completed }
                                val episodeDubbed = episode.number in dubbedEpisodes || offline?.audio == "Filipino"
                                val fact = com.biaruuu.kiro.ui.components.rememberEpisodeLangs(anime.id, episode.number)
                                EpisodeRow(
                                    episode,
                                    displayNumber = selected.display(episode.number),
                                    progress = history.firstOrNull { it.episode == episode.number }?.progress() ?: 0f,
                                    fallbackImage = anime.heroUrl ?: anime.posterUrl,
                                    thumbWidth = thumbWidth,
                                    runtimeMinutes = episode.durationMinutes.takeIf { it > 0 } ?: detail?.durationMinutes ?: 0,
                                    dubbed = episodeDubbed,
                                    enAudio = fact?.enAudio == true || offline?.audio == "English",
                                    enSubs = fact?.enSubs == true || offline?.subtitles?.any { it.isEnglish() } == true,
                                    download = download,
                                    onDownload = { downloader.start(episode, false) },
                                    onChangeAudio = { downloader.start(episode, true) },
                                    onRemoveDownload = { com.biaruuu.kiro.data.Downloads.remove(context, anime.id, episode.number) },
                                    watched = episode.number in watchedEps,
                                    onToggleWatched = {
                                        com.biaruuu.kiro.ui.components.MarkWatched.episode(
                                            context, anime.id, anime.displayTitle, anime.posterUrl.orEmpty(), episode.number,
                                            allAired.maxOfOrNull { it.number } ?: 0, episode.number !in watchedEps,
                                        )
                                    },
                                    onShare = { com.biaruuu.kiro.ui.components.KiroShare.open(anime.id, anime.displayTitle, anime.heroUrl ?: anime.posterUrl) },
                                    onClick = { playEpisode(episode.number) },
                                )
                            }
                        }
                        if (group.size < episodeCols) Spacer(Modifier.weight((episodeCols - group.size).toFloat()))
                    }
                }
            } else {
                if (similar.isEmpty()) {
                    item(key = "similar-empty") {
                        Text(
                            "Nothing to show here yet.",
                            color = MutedText,
                            fontFamily = CrBody,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(32.dp),
                        )
                    }
                } else {
                    item(key = "similar-top") { Spacer(Modifier.height(16.dp)) }
                    items(similar.chunked(similarCols), key = { it.first().id }, contentType = { "similar-row" }) { pair ->
                        Row(
                            modifier = fadeMod.widthIn(max = gridMax).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pair.forEach { other ->
                                CrPosterCard(
                                    anime = other,
                                    onClick = { onOpenAnime(other.id) },
                                    modifier = Modifier.weight(1f),
                                    dubbed = dubShows.any { it.id == other.id },
                                )
                            }
                            if (pair.size < similarCols) Spacer(Modifier.weight((similarCols - pair.size).toFloat()))
                        }
                    }
                }
            }

            // Room for the pinned Start Watching bar.
            item(key = "end") { Spacer(Modifier.navigationBarsPadding().height(96.dp)) }
        }
      }

        // ---- Floating header: clear over the art, solid black with the title once scrolled ----
        Box(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = 1f - frost }.background(
                Brush.verticalGradient(0f to Bg, .4f to Bg.copy(alpha = .95f),
                    .7f to Bg.copy(alpha = .55f), 1f to Color.Transparent),
            ))
            Box(
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = frost }
                    .then(
                        if (blurOn) Modifier.hazeEffect(state = hazeState) {
                            // Haze throws without a background colour (that was the startup crash in 1.0.40).
                            backgroundColor = Color.Black
                            blurRadius = 12.dp
                            progressive = dev.chrisbanes.haze.HazeProgressive.verticalGradient(startIntensity = 1f, endIntensity = 0.35f)
                        } else Modifier,
                    )
                    .background(Bg),
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.statusBarsPadding().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)).fillMaxWidth().height(HeaderBarHeight).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.fluent_dismiss_regular), "Close", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Text(
                        anime.displayTitle,
                        color = Color.White,
                        fontFamily = CrBrand,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp).graphicsLayer { alpha = frost },
                    )
                    Box {
                        Box(
                            modifier = Modifier.size(48.dp).clip(CircleShape).clickable { showMenu = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        com.biaruuu.kiro.ui.components.KiroMenu(expanded = showMenu, onDismiss = { showMenu = false }) {
                            com.biaruuu.kiro.ui.components.KiroMenuItem("Mark as Watched") { showMenu = false; markSeriesWatched() }
                            com.biaruuu.kiro.ui.components.KiroMenuItem("Add to Kirolist") { showMenu = false; showKirolists = true }
                        }
                    }
                }
            }
        }

        // ---- Pinned Start / Resume / Rewatch bar ----
        val barNav = WindowInsets.navigationBars.getBottom(density)
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.biaruuu.kiro.ui.components.KiroToast.bottomInset.value = 0.dp } }
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .onSizeChanged { com.biaruuu.kiro.ui.components.KiroToast.bottomInset.value = with(density) { (it.height - barNav).coerceAtLeast(0).toDp() } }
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.25f to Bg, 1f to Bg))
                // Swallow touches so nothing in the list can be tapped through the bar.
                .pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Row(
                modifier = Modifier.widthIn(max = ContentMax).fillMaxWidth().navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(KiroBlue)
                        .clickable {
                            if (ctaEpisode != null) playEpisode(ctaEpisode)
                            else com.biaruuu.kiro.ui.components.KiroToast.show("Not released yet", com.biaruuu.kiro.ui.components.KiroToast.Kind.Info)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (ctaEpisode != null) {
                            Icon(painterResource(R.drawable.fluent_play_regular), null, tint = Color.Black, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(ctaLabel, color = Color.Black, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = ctaSp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                val saved = inList
                Box(
                    modifier = Modifier.size(40.dp).clip(CircleShape).border(BorderStroke(2.dp, KiroBlue), CircleShape)
                        .clickable { toggleList() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(if (saved) R.drawable.ic_bookmark_check else R.drawable.ic_bookmark_outline),
                        contentDescription = "Watchlist",
                        tint = KiroBlue,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showSeasons,
            enter = androidx.compose.animation.fadeIn(tween(160)) +
                androidx.compose.animation.slideInHorizontally(tween(180)) { it / 10 },
            exit = androidx.compose.animation.fadeOut(tween(140)) +
                androidx.compose.animation.slideOutHorizontally(tween(140)) { it / 10 },
        ) {
            SeasonsPage(
                current = selected.key,
                entries = seasons,
                onClose = { showSeasons = false },
                onSelect = { choice ->
                    showSeasons = false
                    if (choice.key != selected.key) onSeason(choice, seasons)
                },
            )
        }
    }

    if (showKirolists) {
        com.biaruuu.kiro.ui.library.AddToKirolistSheet(
            animeId = anime.id, title = anime.displayTitle, poster = anime.posterUrl ?: "",
            onDismiss = { showKirolists = false }, onCreate = onCreateKirolist,
        )
    }
    if (showSort) {
        SortSheet(newestFirst = newestFirst, onPick = {
            newestFirst = it
            sortPrefs.edit().putBoolean("newest", it).apply()
        }, onDismiss = { showSort = false })
    }
    if (confirmAll) {
        com.biaruuu.kiro.ui.components.KiroDialog("Download all episodes?",
            "Download the aired episodes from $seasonName that are missing from this device.",
            "Download",KiroBlue,{confirmAll=false},{confirmAll=false;downloader.all()})
    }
}

/**
 * "Episodes | More Like This", left-aligned: each tab is its text plus 8 dp each side (the text starts at 16 dp),
 * tabs 8 dp apart, a 2 dp blue underline the width of the selected tab, #A1A1A1 when not selected.
 */
@Composable
private fun DetailTabs(selected: Int, onSelect: (Int) -> Unit) {
    // Sized so "Episodes" is 54 dp and "More Like This" 83 dp wide (the reference), averaged to one size.
    val a = fitSp("Episodes", 54f, CrBrand, FontWeight.Bold)
    val b = fitSp("More Like This", 83f, CrBrand, FontWeight.Bold)
    val size = ((a.value + b.value) / 2f).sp
    Box(Modifier.fillMaxWidth().background(Bg)) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(TabDivider))
        Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Episodes", "More Like This").forEachIndexed { index, label ->
                val on = index == selected
                Box(
                    modifier = Modifier.fillMaxHeight().clickable { onSelect(index) }.drawBehind {
                        // Drawn, not a fillMaxWidth child: that made the first tab swallow the whole row.
                        if (on) {
                            val barH = 2.dp.toPx()
                            drawRect(KiroBlue, topLeft = Offset(0f, this.size.height - barH), size = Size(this.size.width, barH))
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (on) Color.White else TabMuted,
                        fontFamily = CrBrand,
                        fontWeight = FontWeight.Bold,
                        fontSize = size,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

/** AniList genres first, then the strong non-spoiler tags (rank 60+), without repeats, up to 8. */
private fun detailGenres(anime: Anime): List<String> {
    val strong = (anime.genres + com.biaruuu.kiro.data.AniListApi.tagsFor(anime.id)).distinctBy { it.lowercase() }
    // Few genres and tags: also take tags of rank 40+ (no spoilers) until there are up to 6.
    val all = if (strong.size >= 6) strong
    else (strong + com.biaruuu.kiro.data.AniListApi.tagsFor(anime.id, 40)).distinctBy { it.lowercase() }.take(maxOf(6, strong.size))
    return all.take(8)
}

/** Genres as 12 sp centred text on at most 2 lines; whole items are dropped from the end instead of cutting a word. */
@Composable
private fun GenreBlock(genres: List<String>, modifier: Modifier = Modifier) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = androidx.compose.ui.text.TextStyle(
        fontFamily = CrBody, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center,
    )
    BoxWithConstraints(modifier) {
        val maxPx = constraints.maxWidth
        val text = remember(genres, maxPx, style) {
            var n = genres.size
            var out = genres.joinToString(", ")
            while (n > 1) {
                val r = measurer.measure(
                    androidx.compose.ui.text.AnnotatedString(out), style,
                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxPx), maxLines = 2,
                )
                if (!r.hasVisualOverflow) break
                n--
                out = genres.take(n).joinToString(", ")
            }
            out
        }
        Text(
            text, color = GenreText, fontFamily = CrBody, fontSize = 12.sp, lineHeight = 16.sp,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Five stars filled to [score] (0..5), halves included. */
@Composable
private fun StarsRow(score: Float) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (star in 0 until 5) {
            val fill = (score - star).coerceIn(0f, 1f).let { Math.round(it * 2f) / 2f }
            Box(Modifier.size(18.dp)) {
                Icon(painterResource(R.drawable.fluent_star_filled), null, tint = Color(0xFF4A4A4A), modifier = Modifier.fillMaxSize())
                if (fill > 0f) {
                    Icon(
                        painter = painterResource(R.drawable.fluent_star_filled),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.fillMaxSize().drawWithContent {
                            clipRect(right = size.width * fill) { this@drawWithContent.drawContent() }
                        },
                    )
                }
            }
        }
    }
}

/** Blue 24 dp icon over a blue semibold label ("My List", "Share"), in a 68 dp wide cell. */
@Composable
private fun CrAction(label: String, icon: Int, labelSize: androidx.compose.ui.unit.TextUnit, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(68.dp).clip(RoundedCornerShape(4.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = KiroBlue, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(10.dp))
        Text(label, color = KiroBlue, fontFamily = CrBody, fontWeight = FontWeight.Bold, lineHeight = 16.sp, fontSize = labelSize, maxLines = 1)
    }
}

private val awardDesign = com.biaruuu.kiro.data.Design("award_medal", "badge", "Award", asset = "badges/award_medal.png")

@Composable
private fun CountdownRow(thumbWidth: androidx.compose.ui.unit.Dp, number: Int, label: String, image: String?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(thumbWidth)
                .aspectRatio(16f / 9f)
                .clipToBounds()
                .background(ThumbBackground),
        ) {
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Episode $number", color = Color.White, fontFamily = CrBody, fontSize = 14.sp, lineHeight = 21.sp)
            Spacer(Modifier.height(4.dp))
            Text(label, color = MutedText, fontFamily = CrBody, fontSize = 12.sp)
        }
    }
}

/** A changing thumbnail or runtime should not restart a language request.
 * Keep overlapping visible rows alive and drop obsolete work after a scroll. */
@Composable
private fun EpisodeLanguageChecks(
    anime: Anime, malId: Int, primary: Int?,
    listState: androidx.compose.foundation.lazy.LazyListState,
    groups: List<List<EpisodeInfo>>,
) {
    val app = LocalContext.current.applicationContext
    val numbersByKey = remember(groups) { groups.associate { row -> row.first().number to row.map { it.number } } }
    var visible by remember { mutableStateOf(emptyList<Int>()) }
    LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow {
            if (listState.isScrollInProgress) null
            else listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Int }
        }.collectLatest { keys ->
            if (keys == null) {
                delay(120)
                visible = emptyList()
            } else {
                visible = keys
            }
        }
    }
    val targets = remember(primary, visible, numbersByKey) {
        (listOfNotNull(primary) + visible.flatMap { numbersByKey[it].orEmpty() }).distinct()
    }
    LaunchedEffect(anime.id) { com.biaruuu.kiro.data.SharedLangs.ensureLoaded(app, anime.id) }
    targets.forEach { number ->
        androidx.compose.runtime.key(anime.id, number) {
            LaunchedEffect(Unit) {
                LangFacts.ensureEpisode(app, StreamRequest(
                    anime.id, number, anime.displayTitle, anime.titleEnglish, anime.titleRomaji,
                    anime.seasonYear, malId, anime.episodes,
                ))
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: EpisodeInfo,
    displayNumber: Int,
    progress: Float,
    fallbackImage: String?,
    thumbWidth: androidx.compose.ui.unit.Dp,
    runtimeMinutes: Int,
    dubbed: Boolean,
    enAudio: Boolean,
    enSubs: Boolean,
    download: com.biaruuu.kiro.data.Downloads.Item?,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onChangeAudio: () -> Unit = {},
    watched: Boolean,
    onToggleWatched: () -> Unit,
    onShare: () -> Unit,
    onClick: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val name = remember(episode) { com.biaruuu.kiro.data.EpisodeTitles.clean(episode.title, episode.number) }
    // A 90 dp thumbnail and an 8 dp gap on a 360 dp phone.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(thumbWidth)
                .aspectRatio(16f / 9f)
                .clipToBounds()
                .background(ThumbBackground),
        ) {
            var failed by remember(episode.thumbnailUrl) { mutableStateOf(false) }
            val thumb = episode.thumbnailUrl?.takeUnless { failed } ?: fallbackImage
            if (thumb != null) {
                val ctx = LocalContext.current
                val density = LocalDensity.current
                val model = remember(thumb, thumbWidth) {
                    val w = with(density) { thumbWidth.roundToPx() }
                    coil.request.ImageRequest.Builder(ctx).data(thumb).size(w, w * 9 / 16).crossfade(false).build()
                }
                AsyncImage(
                    model = model,
                    onError = { failed = true },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (watched) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                Icon(
                    painterResource(R.drawable.ic_replay), contentDescription = "Watch again", tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).size(22.dp),
                )
            }
            if (!watched && progress > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress.coerceIn(0f, 1f)).height(2.dp).background(KiroBlue))
            }
            val corner = when {
                runtimeMinutes >= 60 -> "${runtimeMinutes / 60}h" + if (runtimeMinutes % 60 == 0) "" else " ${runtimeMinutes % 60}m"
                runtimeMinutes > 0 -> "${runtimeMinutes}m"
                watched -> "Watched"
                else -> null
            }
            if (corner != null) {
                Text(
                    corner, color = Color.White, fontFamily = CrBody, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(2.dp))
                        .background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        // Title on top, then ONE line holding the language chips, the download icon and the menu.
        Column(
            modifier = Modifier.weight(1f).heightIn(min = thumbWidth * 9f / 16f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                if (name != null) "$displayNumber. $name" else "Episode $displayNumber",
                color = Color.White,
                fontFamily = CrBody,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    val compact = (dubbed && enAudio && enSubs) || thumbWidth < 150.dp
                    AudioSubLine(
                        dubbed = dubbed, modifier = Modifier.weight(1f, fill = false), color = TabMuted,
                        size = if (compact) 10 else 12, iconSize = if (compact) 12 else 16,
                        gap = if (compact) 2 else 6, enAudio = enAudio, enSubs = enSubs,
                    )
                    DownloadButton(download, onDownload, onRemoveDownload, size = 32.dp, onChangeAudio = onChangeAudio)
                }
                Box {
                    Box(
                        modifier = Modifier.size(36.dp).clip(CircleShape).clickable { menu = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = TabMuted, modifier = Modifier.size(24.dp))
                    }
                    com.biaruuu.kiro.ui.components.KiroMenu(expanded = menu, onDismiss = { menu = false }) {
                        com.biaruuu.kiro.ui.components.KiroMenuItem(if (watched) "Mark as Unwatched" else "Mark as Watched") { menu = false; onToggleWatched() }
                        com.biaruuu.kiro.ui.components.KiroMenuItem("Share") { menu = false; onShare() }
                        if (download?.completed == true) {
                            com.biaruuu.kiro.ui.components.KiroMenuItem("Remove download") { menu = false; onRemoveDownload() }
                        } else if (download == null || download.failed) {
                            com.biaruuu.kiro.ui.components.KiroMenuItem("Download") { menu = false; onDownload() }
                        }
                    }
                }
            }
        }
    }
}

/** Full-screen season list: name on the left (blue when selected), episode count on the right. */
@Composable
private fun SeasonsPage(
    current: SeasonKey,
    entries: List<SeasonChoice>,
    onClose: () -> Unit,
    onSelect: (SeasonChoice) -> Unit,
) {
    val list = rememberLazyListState()
    val index = entries.indexOfFirst { it.key == current }
    LaunchedEffect(index) {
        if (index > 0) {
            androidx.compose.runtime.withFrameNanos { }
            val layout = list.layoutInfo
            if (layout.visibleItemsInfo.none { it.index == index && it.offset + it.size <= layout.viewportEndOffset }) {
                list.scrollToItem(index)
            }
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().background(Bg).pointerInput(Unit) { detectTapGestures { } }
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
    ) {
        Spacer(Modifier.fillMaxWidth().height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
            .background(Color(0xFF101010)))
        Row(
            modifier = Modifier.fillMaxWidth().height(HeaderBarHeight).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.fluent_dismiss_regular), "Close", tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Text(
                "Seasons", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                fontSize = 20.sp, modifier = Modifier.padding(start = 20.dp),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(TabDivider))
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(entries, key = { it.key.toString() }) { entry ->
                Row(
                    modifier = Modifier.widthIn(max = ContentMax).fillMaxWidth().height(50.dp)
                        .clickable { onSelect(entry) }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        entry.name, color = if (entry.key == current) KiroBlue else GenreText,
                        fontFamily = CrBody, fontSize = 16.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (entry.count > 0) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            if (entry.count == 1) "1 Episode" else "${entry.count} Episodes",
                            color = TabMuted, fontFamily = CrBody, fontSize = 12.sp, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortSheet(newestFirst: Boolean, onPick: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CrSheet,
        scrimColor = Color.Black.copy(alpha = 0.6f),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 20.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Sort by:", color = MutedText, fontFamily = CrBody, fontSize = 16.sp)
            Spacer(Modifier.height(8.dp))
            listOf("Oldest" to false, "Newest" to true).forEach { (label, newest) ->
                Box(
                    modifier = Modifier.fillMaxWidth().height(56.dp).clickable {
                        onPick(newest)
                        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (newest == newestFirst) KiroBlue else Color.White,
                        fontFamily = CrBody,
                        fontSize = 20.sp,
                    )
                }
            }
        }
    }
}

/** Download icon for an episode: tap to save, shows progress while saving, a tick once saved. */
@Composable
internal fun DownloadButton(
    item: com.biaruuu.kiro.data.Downloads.Item?,
    onStart: () -> Unit,
    onRemove: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    onChangeAudio: () -> Unit = {},
    onPauseResume: (() -> Unit)? = null,
) {
    var confirm by remember { mutableStateOf(false) }
    val done = item?.completed == true
    val running = item != null && item.active
    Box(
        modifier = Modifier
            .size(size)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .clickable {
                when {
                    done -> confirm = true
                    running -> if (onPauseResume != null) onPauseResume() else onRemove()
                    else -> onStart()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            done -> Icon(painterResource(R.drawable.fluent_checkmark_regular), contentDescription = "Downloaded", tint = com.biaruuu.kiro.ui.theme.KiroAccent, modifier = Modifier.size(24.dp))
            item?.paused == true && onPauseResume != null ->
                Icon(painterResource(R.drawable.fluent_play_regular), "Resume download", tint = KiroBlue, modifier = Modifier.size(24.dp))
            running -> {
                val p = (item!!.percent / 100f).coerceIn(0f, 1f)
                if (p > 0f) {
                    androidx.compose.material3.CircularProgressIndicator(progress = { p }, color = KiroText, trackColor = Color(0xFF3A3A3D), strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                } else {
                    com.biaruuu.kiro.ui.components.KiroSpinner(size = 24.dp, strokeWidth = 2.5.dp)
                }
                Text(if (p > 0f) "${(p * 100).toInt()}" else "", color = KiroText, fontSize = 9.sp, fontWeight = FontWeight.Medium)
            }
            else -> Icon(painterResource(R.drawable.fluent_arrow_download_regular), contentDescription = "Download", tint = if (item?.failed == true) Color(0xFFFF6B6B) else if (onPauseResume != null) Color.White else TabMuted, modifier = Modifier.size(24.dp))
        }
    }
    if (confirm) {
        com.biaruuu.kiro.ui.components.KiroDialog("Remove download?","This episode will be deleted from your phone.",
            "Remove",KiroBlue,{confirm=false},{confirm=false;onRemove()},
            extraLabel=if(item?.completed==true) "Change audio" else null,onExtra={confirm=false;onChangeAudio()})
    }
}

internal class EpisodeDownloads(val start: (EpisodeInfo, Boolean) -> Unit, val all: () -> Unit)

@Composable
internal fun rememberEpisodeDownloads(
    anime: Anime,
    detail: AnimeDetail?,
    releasedAsc: List<EpisodeInfo> = emptyList(),
    localEpisodes: Map<Int, com.biaruuu.kiro.data.Downloads.Item> = emptyMap(),
): EpisodeDownloads {
    val context = LocalContext.current
    val downloadScope = rememberCoroutineScope()
    // The audio picker and the "replace?" question are answered from dialogs; the download code waits on these.
    var audioAsk by remember { mutableStateOf<Pair<List<String>, kotlinx.coroutines.CompletableDeferred<String?>>?>(null) }
    var replaceAsk by remember { mutableStateOf<Triple<String, String, kotlinx.coroutines.CompletableDeferred<Boolean>>?>(null) }

    /** English Dub / Japanese Dub when the episode has them; a stream with neither (only the Filipino dub) is taken as it is. */
    fun pickableAudios(found: List<com.biaruuu.kiro.data.stream.StreamSource>): List<String> {
        val two = com.biaruuu.kiro.data.stream.DOWNLOAD_AUDIO_ORDER.filter { a -> found.any { it.audioName() == a } }
        return if (two.isNotEmpty()) two else found.map { it.audioName() }.distinct().take(1)
    }

    suspend fun resolveFor(episode: EpisodeInfo): List<com.biaruuu.kiro.data.stream.StreamSource> {
        val request = com.biaruuu.kiro.data.stream.StreamRequest(
            anime.id, episode.number, anime.displayTitle, anime.titleEnglish, anime.titleRomaji,
            anime.seasonYear, detail?.malId ?: 0, anime.episodes,
        ).withWaitForDubs()
        return try {
            com.biaruuu.kiro.data.stream.StreamRepository.resolve(context, request)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Which audio to download: the saved choice when it exists, the only one there is, or whatever the viewer picks. */
    suspend fun chooseAudio(audios: List<String>, quiet: Boolean): String? {
        if (audios.isEmpty()) return null
        val pref = com.biaruuu.kiro.data.AppSettings.downloadAudio(context)
        if (pref != "Ask" && pref in audios) return pref
        if (audios.size == 1) {
            if (pref != "Ask" && !quiet) {
                com.biaruuu.kiro.ui.components.KiroToast.show(
                    "${com.biaruuu.kiro.data.stream.audioLabel(pref)} isn't available. Downloading ${com.biaruuu.kiro.data.stream.audioLabel(audios[0])}.",
                    com.biaruuu.kiro.ui.components.KiroToast.Kind.Info,
                )
            }
            return audios[0]
        }
        val answer = kotlinx.coroutines.CompletableDeferred<String?>()
        audioAsk = audios to answer
        return answer.await()
    }

    /** 0 = started, 1 = no stream found, 2 = the chosen audio isn't available, 3 = cancelled. */
    suspend fun downloadOne(
        episode: EpisodeInfo, quiet: Boolean, forced: String? = null,
        preFound: List<com.biaruuu.kiro.data.stream.StreamSource>? = null, changeAudio: Boolean = false,
    ): Int {
        if (!quiet && preFound == null) com.biaruuu.kiro.ui.components.KiroToast.show("Preparing download...", com.biaruuu.kiro.ui.components.KiroToast.Kind.Info)
        val found = preFound ?: resolveFor(episode)
        if (found.isEmpty()) {
            if (!quiet) com.biaruuu.kiro.ui.components.KiroToast.show("This episode isn't available to download right now.", com.biaruuu.kiro.ui.components.KiroToast.Kind.Error)
            return 1
        }
        val existing = com.biaruuu.kiro.data.Downloads.item(anime.id, episode.number)
        if (existing != null && !existing.failed && !changeAudio) return 3
        var audios = pickableAudios(found)
        if (changeAudio) {
            audios = audios.filter { it != existing?.audio }
            if (audios.isEmpty()) {
                com.biaruuu.kiro.ui.components.KiroToast.show("No other audio is available for this episode.", com.biaruuu.kiro.ui.components.KiroToast.Kind.Info)
                return 3
            }
        }
        val audio = if (forced != null) forced.takeIf { it in audios }
            else if (changeAudio) {
                if (audios.size == 1) audios[0] else {
                    val answer = kotlinx.coroutines.CompletableDeferred<String?>()
                    audioAsk = audios to answer
                    answer.await()
                }
            } else chooseAudio(audios, quiet)
        if (audio == null) return if (forced != null) 2 else 3
        if (existing != null && existing.completed && existing.audio.isNotEmpty() && existing.audio != audio) {
            val ok = kotlinx.coroutines.CompletableDeferred<Boolean>()
            replaceAsk = Triple(existing.audio, audio, ok)
            if (!ok.await()) return 3
            com.biaruuu.kiro.data.Downloads.remove(context, anime.id, episode.number)
        }
        val cap = com.biaruuu.kiro.data.AppSettings.downloadQuality(context).removeSuffix("p").toIntOrNull() ?: 0
        val mine = found.filter { it.audioName() == audio }
        val source = (if (cap > 0) mine.firstOrNull { it.height in 1..cap } else null) ?: mine.first()
        com.biaruuu.kiro.data.Downloads.start(
            context, anime.id, anime.displayTitle, anime.posterUrl.orEmpty(), episode.number,
            episode.heading, episode.thumbnailUrl.orEmpty(), episode.overview.orEmpty(), source, cap, audio,
        ) { msg -> com.biaruuu.kiro.data.Downloads.toast(context, msg) }
        if (!quiet) com.biaruuu.kiro.ui.components.KiroToast.show("Download started", com.biaruuu.kiro.ui.components.KiroToast.Kind.Success)
        return 0
    }
    var batch by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val pending = remember { mutableSetOf<Int>() }
    fun startDownload(episode: EpisodeInfo, changeAudio: Boolean = false) {
        if (batch?.isActive == true || pending.isNotEmpty() || !pending.add(episode.number)) return
        downloadScope.launch {
            try { downloadOne(episode, quiet = false, changeAudio = changeAudio) }
            finally { pending.remove(episode.number) }
        }
    }
    fun downloadAll() {
        if (batch?.isActive == true) return
        val todo = releasedAsc.filter { ep ->
            ep.number !in pending && localEpisodes[ep.number]?.failed != false
        }
        if (todo.isEmpty()) {
            com.biaruuu.kiro.ui.components.KiroToast.show("Everything is already downloaded", com.biaruuu.kiro.ui.components.KiroToast.Kind.Info)
            return
        }
        batch = downloadScope.launch {
            // One audio choice for the whole batch, based on what the first episode offers.
            val first = resolveFor(todo[0])
            val audios = pickableAudios(first)
            val audio = chooseAudio(audios, quiet = false) ?: run {
                if (audios.isEmpty()) com.biaruuu.kiro.ui.components.KiroToast.show("This episode isn't available to download right now.", com.biaruuu.kiro.ui.components.KiroToast.Kind.Error)
                return@launch
            }
            com.biaruuu.kiro.ui.components.KiroToast.show("Downloading ${todo.size} episodes", com.biaruuu.kiro.ui.components.KiroToast.Kind.Info)
            var skipped = 0
            todo.forEachIndexed { i, ep ->
                val r = downloadOne(ep, quiet = true, forced = audio, preFound = if (i == 0) first else null)
                if (r == 2) skipped++
            }
            if (skipped > 0) {
                val name = com.biaruuu.kiro.data.stream.audioLabel(audio)
                com.biaruuu.kiro.ui.components.KiroToast.show(
                    "$skipped episode${if (skipped == 1) " has" else "s have"} no $name and ${if (skipped == 1) "was" else "were"} skipped",
                    com.biaruuu.kiro.ui.components.KiroToast.Kind.Info,
                )
            }
        }
    }
    audioAsk?.let { (options, answer) ->
        com.biaruuu.kiro.ui.components.AudioPickerSheet(
            options = options,
            onPick = { answer.complete(it); audioAsk = null },
            onDismiss = { answer.complete(null); audioAsk = null },
        )
    }
    replaceAsk?.let { (old, new, answer) ->
        com.biaruuu.kiro.ui.components.KiroDialog(
            title = "Replace download?",
            body = "Replace the ${com.biaruuu.kiro.data.stream.audioLabel(old)} download with ${com.biaruuu.kiro.data.stream.audioLabel(new)}?",
            confirmLabel = "Replace", confirmColor = KiroBlue,
            onCancel = { answer.complete(false); replaceAsk = null },
            onConfirm = { answer.complete(true); replaceAsk = null },
        )
    }
    return EpisodeDownloads(::startDownload, ::downloadAll)
}


