package com.biaruuu.kiro.ui.detail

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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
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
import com.biaruuu.kiro.ui.components.ageFor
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF000000)
private val MutedText = Color(0xFFA0A0A8)
private val TabMuted = Color(0xFFA1A1A1)
private val TabDivider = Color(0xFF242529)
private val GenreText = Color(0xFFDBDBDB)
private val ChipText = Color(0xFFBCBCBC)

/**
 * The sp size at which [text] (measured at font scale 1) is exactly [targetDp] wide. Used to match measured label
 * widths whatever the font's own proportions are; the system font scale still applies on top when drawing.
 */
@Composable
private fun fitSp(text: String, targetDp: Float, family: androidx.compose.ui.text.font.FontFamily, weight: FontWeight): androidx.compose.ui.unit.TextUnit {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, targetDp, family, weight, density.density) {
        val d = androidx.compose.ui.unit.Density(density.density, 1f)
        val w = measurer.measure(
            androidx.compose.ui.text.AnnotatedString(text),
            androidx.compose.ui.text.TextStyle(fontFamily = family, fontWeight = weight, fontSize = 100.sp),
            softWrap = false, maxLines = 1, density = d,
        ).size.width
        (if (w > 0) 100f * targetDp * density.density / w else 14f).coerceIn(9f, 24f).sp
    }
}
private val SheetBackground = com.biaruuu.kiro.ui.theme.KiroSurface
private val CrSheet = Color(0xFF26262B)
private val ThumbBackground = com.biaruuu.kiro.ui.theme.KiroSurfaceHigh
private val ContentMax = 640.dp
private val HeaderBarHeight = 56.dp

@Composable
fun DetailScreen(
    animeId: Int,
    onBack: () -> Unit,
    onOpenAnime: (Int) -> Unit,
    onMore: (Int) -> Unit,
    onPlay: (animeId: Int, episode: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: DetailViewModel = viewModel(key = "detail-$animeId", factory = DetailViewModel.Factory(animeId))
    val state by vm.state.collectAsState()
    val base = state.base

    val baseDensity = LocalDensity.current
    // Details page only: keep rows, tabs, chips and cards compact even when the phone's font size is large.
    val compactDensity = remember(baseDensity) { androidx.compose.ui.unit.Density(baseDensity.density, minOf(baseDensity.fontScale, 1.15f)) }
    androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides compactDensity) {
    CrunchyrollType {
        Box(modifier = modifier.fillMaxSize().background(Bg)) {
            when {
                base == null && state.error != null -> {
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
                    episodesFromState = state.episodes,
                    seasonsFromState = state.seasons,
                    similar = state.similar,
                    savedIndex = vm.savedIndex,
                    savedOffset = vm.savedOffset,
                    onSaveScroll = { i, o -> vm.savedIndex = i; vm.savedOffset = o },
                )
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
            .padding(8.dp)
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.fluent_dismiss_regular),
            contentDescription = "Close",
            tint = Color.White,
            modifier = Modifier.size(28.dp),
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
    episodesFromState: List<EpisodeInfo>,
    seasonsFromState: List<SeasonEntry>,
    similar: List<Anime>,
    savedIndex: Int,
    savedOffset: Int,
    onSaveScroll: (Int, Int) -> Unit,
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val wide = config.screenWidthDp >= 600
    val landscape = config.screenWidthDp > config.screenHeightDp
    // The logo's bottom edge sits at 52.6% of the window height (55% in landscape), at most 1.17 x width and 560 dp
    // (measured on the reference: 421 dp on a 360 x 800 dp screen). The art then melts into black 40 dp lower.
    val rootView = androidx.compose.ui.platform.LocalView.current
    val windowHeightDp = with(density) { rootView.rootView.height.toDp() }.let {
        if (it.value > 100f) it else config.screenHeightDp.dp
    }
    val logoBottom = minOf(
        windowHeightDp * (if (landscape) 0.55f else 0.526f),
        (config.screenWidthDp * 1.17f).dp,
        560.dp,
    ) + 3.5.dp
    val heroHeight = logoBottom + 40.dp
    val logoWidth = (config.screenWidthDp * 0.59f).dp.coerceAtMost(380.dp)
    val actionSp = fitSp("My List", 35f, CrBody, FontWeight.SemiBold)
    val moreSp = fitSp("More Details", 72.5f, CrBrand, FontWeight.Bold)
    val downloadAllSp = fitSp("Download All", 76.5f, CrBrand, FontWeight.Bold)
    val ctaSp = fitSp("Rewatch E1", 86f, CrBrand, FontWeight.Bold)
    val seasonSp = fitSp("Season 1 Part 1", 113f, CrBrand, FontWeight.Bold)
    // The video is 16:9. Make it just big enough to cover the hero (like CSS "cover"), centered
    // and clipped, so it fills the hero from top to bottom instead of sitting in a strip.
    val coverWidth = maxOf(config.screenWidthDp.dp, heroHeight * (16f / 9f)) * 1.08f
    val coverHeight = coverWidth * (9f / 16f)
    val episodeCols = if (config.screenWidthDp >= 840) 2 else 1
    val similarCols = when { config.screenWidthDp >= 840 -> 4; config.screenWidthDp >= 600 -> 3; else -> 2 }
    val gridMax = if (episodeCols == 2 || similarCols > 2) 960.dp else ContentMax
    val columnDp = if (episodeCols == 2) (minOf(config.screenWidthDp.toFloat(), 960f) - 40f) / 2f else minOf(config.screenWidthDp.toFloat(), 640f)
    // 160 dp thumbnails at 360 dp wide (44% of the column), shrinking on narrow phones so the title keeps room.
    val thumbWidth = (columnDp * 0.444f).coerceIn(112f, 160f).dp
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val sidePad = PaddingValues(
        start = cutout.calculateLeftPadding(LayoutDirection.Ltr),
        end = cutout.calculateRightPadding(LayoutDirection.Ltr),
    )
    val headerPx = WindowInsets.statusBars.getTop(density) + with(density) { HeaderBarHeight.toPx() }
    val headerDp = with(density) { headerPx.toDp() }
    val meta by rememberTmdbMeta(anime)
    val dubShows by com.biaruuu.kiro.data.TagalogDub.shows.collectAsState()
    val dubbed = remember(dubShows, anime.id) { dubShows.any { it.id == anime.id } }

    var inList by remember(anime.id) { mutableStateOf(MyListStore.isInList(context, anime.id)) }
    var rating by remember(anime.id) { mutableIntStateOf(MyListStore.getRating(context, anime.id)) }
    // Sound is on as soon as the trailer plays; the speaker button mutes it.
    var muted by rememberSaveable { mutableStateOf(false) }
    // Trailers come best-first; when one cannot be embedded or never starts, try the next.
    val trailerIds = trailers
    var trailerIndex by remember(trailerIds) { mutableIntStateOf(0) }
    var trailerPlaying by remember(trailerIds, trailerIndex) { mutableStateOf(false) }
    var showRating by rememberSaveable { mutableStateOf(false) }
    var showSeasons by rememberSaveable { mutableStateOf(false) }
    var showStatus by rememberSaveable { mutableStateOf(false) }
    var showSort by rememberSaveable { mutableStateOf(false) }
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var confirmAll by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val cloudVersion by com.biaruuu.kiro.data.CloudSync.version.collectAsState()
    var status by remember(anime.id, cloudVersion) { mutableStateOf(com.biaruuu.kiro.data.ShowStatus.get(context, anime.id)) }
    var newestFirst by rememberSaveable { mutableStateOf(false) }
    val watchedVersion by com.biaruuu.kiro.data.WatchedStore.version.collectAsState()
    val watchedEps = remember(watchedVersion, anime.id) { com.biaruuu.kiro.data.WatchedStore.watchedEpisodes(context, anime.id) }
    val completedByMe = remember(watchedVersion, anime.id) { com.biaruuu.kiro.data.WatchedStore.isCompleted(context, anime.id) }
    var rewatch by remember { mutableStateOf<Int?>(null) }
    rewatch?.let { n ->
        com.biaruuu.kiro.ui.components.RewatchDialog(
            onNo = { rewatch = null },
            onYes = {
                rewatch = null
                onPlay(anime.id, n)
            },
        )
    }

    // Every trailer gets two chances (a slow start or a one-off error shouldn't hide it for good).
    val trailerId = if (trailerIds.isNotEmpty() && trailerIndex < trailerIds.size * 2) trailerIds[trailerIndex % trailerIds.size] else null

    val allEpisodes = remember(detail, episodesFromState) { episodesFromState.ifEmpty { detail?.episodes.orEmpty() } }
    val episodes = remember(allEpisodes, newestFirst) { if (newestFirst) allEpisodes.asReversed() else allEpisodes }

    // Only episodes that have aired are listed; the next one gets a live countdown instead.
    val nextEp = detail?.nextEpisode ?: 0
    val nextAt = detail?.nextAiringAt ?: 0L
    val released = remember(episodes, nextEp, anime.status) {
        releasedEpisodes(episodes, nextEp, anime.status).distinctBy { it.number }
    }
    val releasedAsc = remember(released) { released.sortedBy { it.number } }
    val downloads by com.biaruuu.kiro.data.Downloads.items.collectAsState()
    val downloadScope = rememberCoroutineScope()

    suspend fun downloadOne(episode: EpisodeInfo, quiet: Boolean) {
        if (!quiet) com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Preparing download...", Toast.LENGTH_SHORT).show()
        val request = com.biaruuu.kiro.data.stream.StreamRequest(
            anime.id, episode.number, anime.displayTitle, anime.titleEnglish, anime.titleRomaji,
            anime.seasonYear, detail?.malId ?: 0, anime.episodes,
        )
        val found = try {
            com.biaruuu.kiro.data.stream.StreamRepository.resolve(context, request)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val cap = com.biaruuu.kiro.data.AppSettings.downloadQuality(context).removeSuffix("p").toIntOrNull() ?: 0
        val source = (if (cap > 0) found.firstOrNull { it.height in 1..cap } else null) ?: found.firstOrNull()
        if (source == null) {
            if (!quiet) com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "This episode isn't available to download right now.", Toast.LENGTH_LONG).show()
            return
        }
        com.biaruuu.kiro.data.Downloads.start(
            context, anime.id, anime.displayTitle, anime.posterUrl.orEmpty(), episode.number,
            episode.heading, episode.thumbnailUrl.orEmpty(), episode.overview.orEmpty(), source, cap,
        ) { msg -> com.biaruuu.kiro.data.Downloads.toast(context, msg) }
        if (!quiet) com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Download started", Toast.LENGTH_SHORT).show()
    }
    fun startDownload(episode: EpisodeInfo) {
        downloadScope.launch { downloadOne(episode, quiet = false) }
    }
    fun downloadAll() {
        val todo = releasedAsc.filter { ep -> downloads.none { it.animeId == anime.id && it.episode == ep.number } }
        if (todo.isEmpty()) {
            com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Everything is already downloaded", Toast.LENGTH_SHORT).show()
            return
        }
        com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Downloading ${todo.size} episodes", Toast.LENGTH_SHORT).show()
        downloadScope.launch { todo.forEach { downloadOne(it, quiet = true) } }
    }
    fun shareAnime() {
        // A picture card (poster, score, your rating) plus the text, for social apps.
        com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Making your share card...", Toast.LENGTH_SHORT).show()
        downloadScope.launch {
            val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ShareCard.create(context, anime, rating)
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, shareText(anime))
                if (file != null) {
                    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = android.content.ClipData.newRawUri("", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    type = "text/plain"
                }
            }
            context.startActivity(Intent.createChooser(send, null))
        }
    }
    fun toggleList() {
        if (!com.biaruuu.kiro.data.CloudSync.allowed(context)) {
            com.biaruuu.kiro.data.CloudSync.requireLogin(context)
            return
        }
        inList = MyListStore.toggle(context, anime)
        com.biaruuu.kiro.ui.i18n.I18nToast.make(
            context,
            if (inList) "Added to Favourites" else "Removed from Favourites",
            Toast.LENGTH_SHORT,
        ).show()
    }
    fun openStatus() {
        if (!com.biaruuu.kiro.data.CloudSync.allowed(context)) {
            com.biaruuu.kiro.data.CloudSync.requireLogin(context)
            return
        }
        showStatus = true
    }
    fun playEpisode(number: Int) {
        if (number in watchedEps) rewatch = number else onPlay(anime.id, number)
    }
    // TagalogDub.lookup can wait on its first snapshot, so it never runs while the list is drawing.
    val dubbedEpisodes by produceState(emptySet<Int>(), dubbed, released) {
        value = if (!dubbed) emptySet() else withContext(kotlinx.coroutines.Dispatchers.IO) {
            released.filter {
                com.biaruuu.kiro.data.TagalogDub.lookup(anime.id, it.number, listOf(anime.displayTitle)) != null
            }.map { it.number }.toSet()
        }
    }
    val nowSeconds by produceState(System.currentTimeMillis() / 1000) {
        while (true) {
            delay(1_000)
            value = System.currentTimeMillis() / 1000
        }
    }

    // Start / Resume / Rewatch for the pinned bottom button.
    val firstEp = releasedAsc.firstOrNull()
    val nextUnwatched = releasedAsc.firstOrNull { it.number !in watchedEps }
    val ctaLabel: String
    val ctaEpisode: Int?
    when {
        firstEp == null -> { ctaLabel = "Coming Soon"; ctaEpisode = null }
        watchedEps.isEmpty() -> { ctaLabel = "Start Watching E${firstEp.number}"; ctaEpisode = firstEp.number }
        nextUnwatched == null -> { ctaLabel = "Rewatch E${firstEp.number}"; ctaEpisode = firstEp.number }
        else -> { ctaLabel = "Resume Watching E${nextUnwatched.number}"; ctaEpisode = nextUnwatched.number }
    }

    val listState = rememberLazyListState(savedIndex, savedOffset)
    DisposableEffect(Unit) {
        onDispose { onSaveScroll(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) }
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
    val hazeState = remember { HazeState() }
    val blurOn = remember { !com.biaruuu.kiro.data.CrashLog.blurDisabled(context.applicationContext) }
    // Checks which audio / subtitle sources the visible episodes (plus the next 2) really have. It waits until
    // scrolling has stopped for half a second, works one episode at a time in the background, and is cancelled as
    // soon as scrolling starts again or the page closes.
    LaunchedEffect(anime.id) { com.biaruuu.kiro.data.LangFacts.preload(context) }
    LaunchedEffect(anime.id, released, episodeCols) {
        androidx.compose.runtime.snapshotFlow { listState.isScrollInProgress }.collectLatest { scrolling ->
            if (scrolling) return@collectLatest
            delay(500)
            val keys = listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Int }
            if (keys.isEmpty()) return@collectLatest
            val first = released.indexOfFirst { it.number == keys.min() }
            val last = released.indexOfFirst { it.number == keys.max() }
            if (first < 0 || last < 0) return@collectLatest
            val numbers = released.subList(first, minOf(released.size, last + episodeCols + 2)).map { it.number }
            for (n in numbers) {
                com.biaruuu.kiro.data.LangFacts.ensureEpisode(
                    context,
                    com.biaruuu.kiro.data.stream.StreamRequest(
                        anime.id, n, anime.displayTitle, anime.titleEnglish, anime.titleRomaji,
                        anime.seasonYear, detail?.malId ?: 0, anime.episodes,
                    ),
                )
            }
        }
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
            if (past) {
                val saved = tabSaved[new]
                if (saved != null && saved.first > 3) listState.scrollToItem(saved.first, saved.second)
                else listState.scrollToItem(3, -headerPx.toInt())
            }
            fade.animateTo(1f, tween(75))
        }
    }
    val seasons = seasonsFromState
    val hasSeasons = seasons.size > 1
    val seasonName = seasons.firstOrNull { it.id == anime.id }?.title ?: anime.displayTitle
    BackHandler(enabled = showSeasons) { showSeasons = false }

    Box(
        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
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
            if (trailerId != null && AppSettings.autoplayPreviews(context)) {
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
            // Clear over the top, then melts into black behind the logo.
            Box(
                modifier = Modifier.matchParentSize().background(
                    run {
                        val total = heroHeight.value
                        val l = logoBottom.value
                        fun at(y: Float) = (y / total).coerceIn(0f, 1f)
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            at(l - 80f) to Color.Transparent,
                            at(l - 20f) to Bg.copy(alpha = 0.55f),
                            at(l + 10f) to Bg.copy(alpha = 0.92f),
                            1f to Bg,
                        )
                    },
                ),
            )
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
                        logoUrl = meta?.logoUrl,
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
                    modifier = Modifier.widthIn(max = ContentMax).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val genres = remember(anime.id, detail) { detailGenres(anime) }
                    // Age tile and chips on the left, every genre and tag on the right over two centred lines.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (genres.isEmpty()) Arrangement.Center else Arrangement.Start,
                    ) {
                        AgeTile(ageFor(meta, anime), minWidth = 30.dp)
                        Spacer(Modifier.width(8.dp))
                        AudioSubLine(dubbed = dubbed, color = ChipText, size = 12, iconSize = 15, gap = 4)
                        if (genres.isNotEmpty()) {
                            Spacer(Modifier.width(16.dp))
                            GenreBlock(genres, Modifier.weight(1f))
                        }
                    }
                    val rate = ratingLabel(anime.averageScore, detail?.ratingCount ?: 0)
                    if (rate != null) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { showRating = true }.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StarsRow(anime.averageScore / 20f)
                            Spacer(Modifier.width(10.dp))
                            Text("Average: ", color = Color.White, fontFamily = CrBody, fontSize = 14.sp, maxLines = 1)
                            Text(rate.substringBefore(' '), color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
                            val count = rate.substringAfter(' ', "")
                            if (count.isNotEmpty()) {
                                Spacer(Modifier.width(3.dp))
                                Text(count, color = Color.White, fontFamily = CrBody, fontSize = 14.sp, maxLines = 1)
                            }
                            Spacer(Modifier.width(6.dp))
                            Icon(painterResource(R.drawable.ic_caret_down_filled), null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    // Two cells whose centres are 68.5 dp apart, as a pair centred on the screen.
                    Row(verticalAlignment = Alignment.Top) {
                        CrAction(
                            label = "My List",
                            icon = if (inList) R.drawable.fluent_checkmark_regular else R.drawable.fluent_add_regular,
                            labelSize = actionSp,
                        ) { toggleList() }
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
                    val text = synopsis(anime)
                    if (text.isNotEmpty()) {
                        Spacer(Modifier.height(9.dp))
                        Text(
                            text,
                            color = Color.White,
                            fontFamily = CrBody,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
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
                // Shown for every title (49 dp + 1 dp divider). The caret and the Seasons page exist only when the
                // franchise has more than one entry.
                item(key = "season") {
                    Column(fadeMod.widthIn(max = gridMax).fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 17.dp).height(49.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(4.dp))
                                    .then(if (hasSeasons) Modifier.clickable { showSeasons = true } else Modifier),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (hasSeasons) {
                                    Icon(painterResource(R.drawable.ic_caret_down_filled), null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(9.dp))
                                }
                                Text(
                                    if (hasSeasons) seasonName else if (anime.format == "MOVIE") "Movie" else "Season 1",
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
                        modifier = fadeMod.widthIn(max = gridMax).fillMaxWidth().padding(start = 12.dp, end = 10.dp, top = 4.dp).height(44.dp),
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
                                Spacer(Modifier.height(14.dp))
                            }
                        }
                    }
                }
                if (nextEp > 0) {
                    item(key = "countdown") {
                        val still = episodes.firstOrNull { it.number == nextEp }?.thumbnailUrl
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
                items(released.chunked(episodeCols), key = { it.first().number }, contentType = { "episode" }) { group ->
                    Row(fadeMod.widthIn(max = gridMax).fillMaxWidth().padding(horizontal = if (episodeCols > 1) 8.dp else 0.dp)) {
                        group.forEach { episode ->
                            Box(Modifier.weight(1f)) {
                                val episodeDubbed = episode.number in dubbedEpisodes
                                val fact = com.biaruuu.kiro.ui.components.rememberEpisodeLangs(anime.id, episode.number)
                                EpisodeRow(
                                    episode,
                                    fallbackImage = anime.heroUrl,
                                    thumbWidth = thumbWidth,
                                    runtimeMinutes = detail?.durationMinutes ?: 0,
                                    dubbed = episodeDubbed,
                                    checked = fact != null,
                                    enAudio = fact?.enAudio ?: true,
                                    enSubs = fact?.enSubs ?: true,
                                    download = downloads.firstOrNull { it.animeId == anime.id && it.episode == episode.number },
                                    onDownload = { startDownload(episode) },
                                    onRemoveDownload = { com.biaruuu.kiro.data.Downloads.remove(context, anime.id, episode.number) },
                                    watched = episode.number in watchedEps,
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
            // Over the art: a dark scrim fading to clear. Once the logo is under it: dark frosted glass, with the page
            // blurred and tinted black behind it and a soft bottom edge (solid dark when blur is off).
            Box(
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = 1f - frost }.background(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent),
                ),
            )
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
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = if (blurOn) 0.66f else 0.92f),
                            0.82f to Color.Black.copy(alpha = if (blurOn) 0.62f else 0.92f),
                            1f to Color.Black.copy(alpha = if (blurOn) 0.0f else 0.92f),
                        ),
                    ),
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.statusBarsPadding().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)).fillMaxWidth().height(HeaderBarHeight).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.fluent_dismiss_regular), "Close", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Text(
                        anime.displayTitle,
                        color = Color.White,
                        fontFamily = CrBrand,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp).graphicsLayer { alpha = frost },
                    )
                    Box {
                        Box(
                            modifier = Modifier.size(44.dp).clip(CircleShape).clickable { showMenu = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }, containerColor = CrSheet) {
                            DropdownMenuItem(
                                text = { Text(status?.let { com.biaruuu.kiro.data.ShowStatus.label(it) } ?: "Status", color = Color.White, fontFamily = CrBody) },
                                onClick = { showMenu = false; openStatus() },
                            )
                            DropdownMenuItem(
                                text = { Text(if (rating > 0) "Rated ${if (rating % 2 == 0) "${rating / 2}" else "${rating / 2}.5"}" else "Rate", color = Color.White, fontFamily = CrBody) },
                                onClick = { showMenu = false; showRating = true },
                            )
                            DropdownMenuItem(
                                text = { Text(if (inList) "Remove from Favourites" else "Add to Favourites", color = Color.White, fontFamily = CrBody) },
                                onClick = { showMenu = false; toggleList() },
                            )
                            DropdownMenuItem(
                                text = { Text("Share", color = Color.White, fontFamily = CrBody) },
                                onClick = { showMenu = false; shareAnime() },
                            )
                        }
                    }
                }
            }
        }

        // ---- Pinned Start / Resume / Rewatch bar ----
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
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
                    modifier = Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(KiroBlue)
                        .clickable {
                            if (ctaEpisode != null) playEpisode(ctaEpisode)
                            else com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Not released yet", Toast.LENGTH_SHORT).show()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (ctaEpisode != null) {
                            Icon(painterResource(R.drawable.fluent_play_regular), null, tint = Color.Black, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(ctaLabel, color = Color.Black, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = ctaSp, maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 8.dp))
                    }
                }
                val saved = inList || status != null
                Box(
                    modifier = Modifier.size(40.dp).clip(CircleShape).border(BorderStroke(2.dp, KiroBlue), CircleShape)
                        .clickable { openStatus() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(if (saved) R.drawable.ic_bookmark_check else R.drawable.ic_bookmark_outline),
                        contentDescription = "Status",
                        tint = KiroBlue,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        if (showSeasons && hasSeasons) {
            SeasonsPage(
                currentId = anime.id,
                entries = seasons,
                onClose = { showSeasons = false },
                onSelect = { id ->
                    showSeasons = false
                    if (id != anime.id) onOpenAnime(id)
                },
            )
        }
    }

    if (showRating) {
        RatingSheet(
            current = rating,
            onSelect = {
                if (!com.biaruuu.kiro.data.CloudSync.allowed(context)) {
                    showRating = false
                    com.biaruuu.kiro.data.CloudSync.requireLogin(context)
                    return@RatingSheet
                }
                rating = it
                MyListStore.setRating(context, anime, it)
            },
            onDismiss = { showRating = false },
        )
    }
    if (showStatus) {
        StatusSheet(
            current = status,
            onPick = { picked ->
                com.biaruuu.kiro.data.ShowStatus.set(context, anime, picked)
                status = picked
                inList = MyListStore.isInList(context, anime.id)
            },
            onDismiss = { showStatus = false },
        )
    }
    if (showSort) {
        SortSheet(newestFirst = newestFirst, onPick = { newestFirst = it }, onDismiss = { showSort = false })
    }
    if (confirmAll) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmAll = false },
            containerColor = CrSheet,
            title = { Text("Download all episodes?", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold) },
            text = { Text("Every aired episode that is not saved yet will be downloaded to your phone.", color = MutedText) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { confirmAll = false; downloadAll() }) { Text("Download", color = KiroBlue) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmAll = false }) { Text("Cancel", color = Color.White) }
            },
        )
    }
}

/**
 * "Episodes | More Like This", left-aligned: each tab is its text plus 8 dp each side (the text starts at 16 dp),
 * tabs 9 dp apart, a 2 dp blue underline the width of the selected tab, #A1A1A1 when not selected.
 */
@Composable
private fun DetailTabs(selected: Int, onSelect: (Int) -> Unit) {
    // Sized so "Episodes" is 54 dp and "More Like This" 83 dp wide (the reference), averaged to one size.
    val a = fitSp("Episodes", 54f, CrBrand, FontWeight.Bold)
    val b = fitSp("More Like This", 83f, CrBrand, FontWeight.Bold)
    val size = ((a.value + b.value) / 2f).sp
    Column(Modifier.fillMaxWidth().background(Bg)) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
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
        Box(Modifier.fillMaxWidth().height(1.dp).background(TabDivider))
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

/** Genres as 13 sp centred text on at most 2 lines; whole items are dropped from the end instead of cutting a word. */
@Composable
private fun GenreBlock(genres: List<String>, modifier: Modifier = Modifier) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = androidx.compose.ui.text.TextStyle(
        fontFamily = CrBody, fontSize = 13.sp, lineHeight = 16.sp, textAlign = TextAlign.Center,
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
            text, color = GenreText, fontFamily = CrBody, fontSize = 13.sp, lineHeight = 16.sp,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Five stars filled to [score] (0..5), halves included. */
@Composable
private fun StarsRow(score: Float) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.5.dp)) {
        for (star in 0 until 5) {
            val fill = (score - star).coerceIn(0f, 1f).let { Math.round(it * 2f) / 2f }
            Box(Modifier.size(17.dp)) {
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

/** Blue 24 dp icon over a blue semibold label ("My List", "Share"), in a 68.5 dp wide cell. */
@Composable
private fun CrAction(label: String, icon: Int, labelSize: androidx.compose.ui.unit.TextUnit, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(68.5.dp).clip(RoundedCornerShape(4.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = KiroBlue, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(8.dp))
        Text(label, color = KiroBlue, fontFamily = CrBody, fontWeight = FontWeight.SemiBold, fontSize = labelSize, maxLines = 1)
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
                .clip(RoundedCornerShape(2.dp))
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

@Composable
private fun EpisodeRow(
    episode: EpisodeInfo,
    fallbackImage: String?,
    thumbWidth: androidx.compose.ui.unit.Dp,
    runtimeMinutes: Int,
    dubbed: Boolean,
    checked: Boolean,
    enAudio: Boolean,
    enSubs: Boolean,
    download: com.biaruuu.kiro.data.Downloads.Item?,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    watched: Boolean,
    onClick: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    // 98 dp per row at 360 dp wide: a 90 dp thumbnail plus 4 dp above and below.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(thumbWidth)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(2.dp))
                .background(ThumbBackground),
        ) {
            val thumb = episode.thumbnailUrl ?: fallbackImage
            if (thumb != null) {
                val ctx = LocalContext.current
                val density = LocalDensity.current
                val model = remember(thumb, thumbWidth) {
                    val w = with(density) { thumbWidth.roundToPx() }
                    coil.request.ImageRequest.Builder(ctx).data(thumb).size(w, w * 9 / 16).crossfade(false).build()
                }
                AsyncImage(
                    model = model,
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
            // Bottom-right corner: "Watched" once seen, otherwise the episode length (AniList's per-episode runtime).
            val corner = if (watched) "Watched" else if (runtimeMinutes > 0) "${runtimeMinutes}m" else null
            if (corner != null) {
                Text(
                    corner, color = Color.White, fontFamily = CrBody, fontSize = if (watched) 12.sp else 14.sp, maxLines = 1,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(2.dp))
                        .background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 6.dp, vertical = 3.dp),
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
                episode.heading,
                color = Color.White,
                fontFamily = CrBody,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(9.dp))
            Row(modifier = Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                AudioSubLine(dubbed = dubbed, color = ChipText, size = 12, iconSize = 16, enAudio = enAudio, enSubs = enSubs, dim = !checked)
                Spacer(Modifier.width(6.dp))
                DownloadButton(download, onDownload, onRemoveDownload, size = 36.dp)
                Spacer(Modifier.weight(1f))
                Box {
                    Box(
                        modifier = Modifier.size(36.dp).clip(CircleShape).clickable { menu = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = CrSheet) {
                        DropdownMenuItem(
                            text = { Text(if (watched) "Watch again" else "Play", color = Color.White, fontFamily = CrBody) },
                            onClick = { menu = false; onClick() },
                        )
                        if (download?.completed == true) {
                            DropdownMenuItem(
                                text = { Text("Remove download", color = Color.White, fontFamily = CrBody) },
                                onClick = { menu = false; onRemoveDownload() },
                            )
                        } else if (download == null || download.failed) {
                            DropdownMenuItem(
                                text = { Text("Download", color = Color.White, fontFamily = CrBody) },
                                onClick = { menu = false; onDownload() },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Full-screen season list: name on the left (blue when selected), episode count on the right. */
@Composable
private fun SeasonsPage(currentId: Int, entries: List<SeasonEntry>, onClose: () -> Unit, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(Bg).pointerInput(Unit) { detectTapGestures { } }.statusBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(HeaderBarHeight).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.fluent_dismiss_regular), "Close", tint = Color.White, modifier = Modifier.size(28.dp))
            }
            Text(
                "Seasons",
                color = Color.White,
                fontFamily = CrBrand,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(modifier = Modifier.widthIn(max = ContentMax).fillMaxWidth().navigationBarsPadding()) {
                items(entries, key = { it.id }) { entry ->
                    val selected = entry.id == currentId
                    Row(
                        modifier = Modifier.fillMaxWidth().height(50.dp).clickable { onSelect(entry.id) }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            entry.title,
                            color = if (selected) KiroBlue else Color.White,
                            fontFamily = CrBody,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (entry.episodes > 0) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                if (entry.episodes == 1) "1 Episode" else "${entry.episodes} Episodes",
                                color = MutedText,
                                fontFamily = CrBody,
                                fontSize = 14.sp,
                                maxLines = 1,
                            )
                        }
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
private fun DownloadButton(
    item: com.biaruuu.kiro.data.Downloads.Item?,
    onStart: () -> Unit,
    onRemove: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 44.dp,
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
                    running -> onRemove()
                    else -> onStart()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            done -> Icon(painterResource(R.drawable.fluent_checkmark_regular), contentDescription = "Downloaded", tint = com.biaruuu.kiro.ui.theme.KiroAccent, modifier = Modifier.size(24.dp))
            running -> {
                val p = (item!!.percent / 100f).coerceIn(0f, 1f)
                if (p > 0f) {
                    androidx.compose.material3.CircularProgressIndicator(progress = { p }, color = KiroText, trackColor = Color(0xFF3A3A3D), strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                } else {
                    com.biaruuu.kiro.ui.components.KiroSpinner(size = 24.dp, strokeWidth = 2.5.dp)
                }
                Text(if (p > 0f) "${(p * 100).toInt()}" else "", color = KiroText, fontSize = 9.sp, fontWeight = FontWeight.Medium)
            }
            else -> Icon(painterResource(R.drawable.fluent_arrow_download_regular), contentDescription = "Download", tint = if (item?.failed == true) Color(0xFFFF6B6B) else Color.White, modifier = Modifier.size(24.dp))
        }
    }
    if (confirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = com.biaruuu.kiro.ui.theme.KiroSurface,
            title = { Text("Remove download?", color = KiroText) },
            text = { Text("This episode will be deleted from your phone.", color = MutedText) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { confirm = false; onRemove() }) { Text("Remove", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text("Cancel", color = KiroText) }
            },
        )
    }
}

private val RatingLabels = listOf(
    "Disappointing :(", "Hmm.. Not impressed", "Below expectations", "Nothing special", "Had potential",
    "Enjoyable", "Entertaining and engaging", "Highly recommended :)", "Absolutely fantastic!", "A MASTERPIECE",
)

/** Laftel-style rating: tap the left half of a star for .5, the right half for a whole star. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RatingSheet(current: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var picked by remember { mutableIntStateOf(current) } // half stars, 0..10
    val starSize = 34.dp
    val pitch = 40.dp
    val pitchPx = with(androidx.compose.ui.platform.LocalDensity.current) { pitch.toPx() }
    val starPx = with(androidx.compose.ui.platform.LocalDensity.current) { starSize.toPx() }

    fun halvesAt(x: Float): Int {
        val index = (x / pitchPx).toInt().coerceIn(0, 4)
        val within = (x - index * pitchPx).coerceIn(0f, starPx)
        return index * 2 + if (within < starPx / 2f) 1 else 2
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetBackground,
        scrimColor = Color.Black.copy(alpha = 0.72f),
        shape = RectangleShape,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 4.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Box(
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(48.dp)
                        .clickable { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.fluent_dismiss_regular),
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                if (picked % 2 == 0) "${picked / 2}" else "${picked / 2}.5",
                color = if (picked > 0) Color.White else Color(0xFF8E8E93),
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                if (picked > 0) RatingLabels[picked - 1] else "Tap to rate",
                color = if (picked > 0) Color(0xFFE6E6E8) else Color(0xFF9A9A9F),
                fontSize = 15.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(11.dp))
            Row(
                modifier = Modifier
                    .width(pitch * 4 + starSize)
                    .height(starSize)
                    .pointerInput(Unit) {
                        detectTapGestures { picked = halvesAt(it.x) }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, _ ->
                            picked = halvesAt(change.position.x.coerceAtLeast(0f)).coerceAtLeast(1)
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(pitch - starSize),
            ) {
                for (star in 0 until 5) {
                    val fill = ((picked - star * 2).coerceIn(0, 2)) / 2f
                    Box(Modifier.size(starSize)) {
                        Icon(
                            painter = painterResource(R.drawable.fluent_star_filled),
                            contentDescription = null,
                            tint = Color(0xFF4D4D50),
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (fill > 0f) {
                            Icon(
                                painter = painterResource(R.drawable.fluent_star_filled),
                                contentDescription = null,
                                tint = KiroAccent,
                                modifier = Modifier.fillMaxSize().drawWithContent {
                                    clipRect(right = size.width * fill) { this@drawWithContent.drawContent() }
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(45.dp))
            val enabled = picked > 0
            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (enabled) KiroAccent else Color(0xFF2E2E30))
                    .clickable(enabled = enabled) {
                        onSelect(picked)
                        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Confirm",
                    color = if (enabled) Color.Black else Color(0xFF5E5E63),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusSheet(current: String?, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetBackground,
        scrimColor = Color.Black.copy(alpha = 0.72f),
        shape = RectangleShape,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        Column(modifier = Modifier.navigationBarsPadding().padding(vertical = 8.dp)) {
            val options: List<String?> = com.biaruuu.kiro.data.ShowStatus.ALL + listOf(null)
            options.forEach { opt ->
                if (opt == null && current == null) return@forEach
                val selected = opt == current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clickable {
                            scope.launch { sheetState.hide() }.invokeOnCompletion {
                                onDismiss()
                                onPick(opt)
                            }
                        }
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.width(40.dp)) {
                        if (selected) {
                            Icon(
                                painter = painterResource(R.drawable.fluent_checkmark_regular),
                                contentDescription = null,
                                tint = KiroAccent,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Text(
                        if (opt == null) "Clear status" else com.biaruuu.kiro.data.ShowStatus.label(opt),
                        color = if (selected) Color.White else Color(0xFFD0D0D4),
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Medium,
                    )
                }
            }
        }
    }
}
