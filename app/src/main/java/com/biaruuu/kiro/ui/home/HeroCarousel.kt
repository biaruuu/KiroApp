package com.biaruuu.kiro.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.core.NativeCore
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.ui.components.AudioSubLine
import com.biaruuu.kiro.ui.components.TitleLogo
import com.biaruuu.kiro.ui.components.AgeTile
import com.biaruuu.kiro.ui.components.ageLabel
import com.biaruuu.kiro.data.WatchHistory
import com.biaruuu.kiro.data.WatchedStore
import com.biaruuu.kiro.ui.search.CardActions
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.Dimens
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBackground
import com.biaruuu.kiro.ui.theme.KiroBlue
import com.biaruuu.kiro.ui.theme.KiroText
import com.biaruuu.kiro.ui.theme.LocalDimens
import com.biaruuu.kiro.ui.theme.WindowClass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val AUTO_ADVANCE_MS = 5000L

/** Soft shadow under hero text so it stays readable on bright art: 1 dp down, 2 dp blur, black at 50%. */
private val SoftShadow = Shadow(color = Color.Black.copy(alpha = 0.5f), offset = Offset(0f, 2f), blurRadius = 5f)

private val TextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.75f),
    offset = Offset(0f, 2f),
    blurRadius = 10f,
)

/** "Action, Fantasy" */
private fun meta(anime: Anime): String =
    anime.genres.take(2).joinToString(", ")

/**
 * The featured slider. Phones: full-bleed key art that fades into black, the title logo on its lower edge, then
 * the age / language / genre line, a three line description, the Start Watching button and left-aligned page
 * pills whose current one fills over five seconds. Tablets: text on the left, the art fading in from the right.
 */
@Composable
internal fun HeroCarousel(
    heroes: List<Anime>,
    aired: Map<Int, Int>,
    history: List<WatchHistory.Entry>,
    actions: CardActions,
    visible: Boolean,
    play: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dims = LocalDimens.current
    val wide = dims.windowClass != WindowClass.Compact
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val pagerState = rememberPagerState(pageCount = { heroes.size })

    val owner = LocalLifecycleOwner.current
    var pressed by remember { androidx.compose.runtime.mutableStateOf(false) }
    val progress = remember(pagerState.settledPage, heroes.size) { Animatable(0f) }
    LaunchedEffect(owner, progress, visible, pressed) {
        if (!visible || pressed || heroes.size < 2) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            progress.animateTo(1f, tween(((1f - progress.value) * AUTO_ADVANCE_MS).toInt(), easing = LinearEasing))
            if (!pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage((pagerState.settledPage + 1) % heroes.size, animationSpec = tween(600))
            }
        }
    }
    val watchedVersion by WatchedStore.version.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val height = if (wide) minOf(maxWidth / dims.heroAspect + statusBar, (screenHeightDp * 0.88f).dp)
            else (maxWidth * 1.5f).coerceIn(450.dp + statusBar, 700.dp)
        Box(modifier = Modifier.fillMaxWidth().height(if (wide) height else height + 24.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    try {
                        do { val event = awaitPointerEvent() } while (event.changes.any { it.pressed })
                    } finally {
                        pressed = false
                    }
                }
            }) {
            HorizontalPager(
                state = pagerState, beyondViewportPageCount = 1, key = { heroes[it].id },
                modifier = Modifier.fillMaxWidth().height(height),
            ) { page ->
                val anime = heroes[page]
                val target = remember(anime, history, watchedVersion, aired) {
                    val seen = WatchedStore.watchedEpisodes(context, anime.id)
                    val resume = history.firstOrNull { it.animeId == anime.id && it.canResume() }?.episode
                    val last = aired[anime.id] ?: if (anime.status == "FINISHED" && anime.episodes > 0) anime.episodes
                        else maxOf(1, resume ?: 0, seen.maxOrNull() ?: 0)
                    watchTarget(1..last, seen, resume)
                }
                val buttons: @Composable (Boolean) -> Unit = { fill ->
                    HeroButtons(target, anime.id in actions.inList, { actions.toggleList(anime) }, {
                        target.episode?.let { play(anime.id, it) }
                    }, fill)
                }
                if (wide) {
                    WideHeroPage(anime, dims, buttons)
                } else {
                    PhoneHeroPage(anime, anime.id in actions.dubIds, actions.open, buttons)
                }
            }

            SpotlightPagePills(
                count = heroes.size, progress = progress,
                state = pagerState,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = if (wide) 14.dp else 0.dp, start = dims.gutter),
            )
        }
    }
}

/** Pager and pills share one clock, including while paused or dragged. */
@Composable
internal fun SpotlightPagePills(count: Int, state: PagerState, progress: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
                      modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    // 40 x 8 dp each; on narrow screens they shrink so all of them still fit between the gutters.
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val pillWidth = ((screenWidth - 32 - 8 * (count - 1)) / count.coerceAtLeast(1).toFloat()).coerceIn(16f, 40f).dp
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(count) { index ->
            val current = index == state.currentPage
            Box(
                modifier = Modifier
                    .height(8.dp)
                    .width(pillWidth)
                    .clip(CircleShape)
                    .background(Color(0xFFDADADA))
                    .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
                        scope.launch { state.animateScrollToPage(index) }
                    },
            ) {
                if (current) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.value)
                            .clip(CircleShape)
                            .background(KiroBlue),
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneHeroPage(
    anime: Anime,
    dubbed: Boolean,
    onOpen: (Anime) -> Unit,
    buttons: @Composable (Boolean) -> Unit,
) {
    val settled = com.biaruuu.kiro.ui.components.rememberSettledMeta(anime)
    val tmdb = settled?.meta
    val genres = remember(anime) { heroGenres(anime).joinToString(", ") }
    val synopsis = remember(anime) {
        NativeCore.cleanDescription(anime.description).replace(Regex("\\s+"), " ").trim()
    }
    Box(Modifier.fillMaxSize().background(KiroBackground)) {
        com.biaruuu.kiro.ui.components.HdArtwork(
            anime, Modifier.fillMaxSize().clickable { onOpen(anime) }, anime.displayTitle,
            alignment = Alignment.TopCenter,
        )
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color.Transparent, .42f to Color.Transparent,
            .55f to Color.Black.copy(alpha = .12f), .68f to Color.Black.copy(alpha = .35f),
            .78f to Color.Black.copy(alpha = .58f), .90f to Color.Black.copy(alpha = .86f),
            1f to Color.Black,
        )))
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
            Box(Modifier.widthIn(max = 232.dp).fillMaxWidth().height(72.dp), contentAlignment = Alignment.BottomStart) {
                if (settled != null) TitleLogo(tmdb?.takeIf { it.textlessCardUrl != null }?.logoUrl,
                    anime.displayTitle, Alignment.BottomStart, maxHeight = 72.dp) {
                    Text(anime.displayTitle, style = TextStyle(shadow = TextShadow), fontSize = 28.sp,
                        lineHeight = 32.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold, color = KiroText,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(29.dp))
            Row(Modifier.fillMaxWidth().height(18.dp), verticalAlignment = Alignment.CenterVertically) {
                ageLabel(tmdb)?.let { AgeTile(it, minWidth = 32.dp); Spacer(Modifier.width(8.dp)) }
                AudioSubLine(dubbed, color = Color(0xFFDADADA), size = 12, iconSize = 16, gap = 6, shadow = SoftShadow, anime = anime)
                if (genres.isNotEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    Text(genres, Modifier.weight(1f), color = Color(0xFFDADADA), fontFamily = CrBody,
                        fontSize = 12.sp, lineHeight = 16.sp, style = TextStyle(shadow = SoftShadow),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(synopsis, Modifier.fillMaxWidth().height(60.dp), color = Color.White, fontSize = 14.sp,
                lineHeight = 20.sp, fontFamily = CrBody, style = TextStyle(shadow = SoftShadow),
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(23.dp))
            buttons(true)
        }
    }
}

@Composable
private fun HeroButtons(target: WatchTarget, inList: Boolean, toggle: () -> Unit, onPlay: () -> Unit, fill: Boolean) {
    Row(
        modifier = if (fill) Modifier.fillMaxWidth() else Modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onPlay, enabled = target.episode != null,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = KiroBlue, contentColor = Color.Black),
            modifier = (if (fill) Modifier.weight(1f) else Modifier.width(230.dp)).height(44.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
        ) {
            Icon(painterResource(R.drawable.fluent_play_regular), contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text(target.label, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, fontFamily = CrBrand)
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .border(2.dp, KiroBlue, CircleShape)
                .clickable(onClick = toggle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (inList) R.drawable.ic_bookmark_check else R.drawable.ic_bookmark_outline),
                contentDescription = "Watchlist", tint = KiroBlue, modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** Tablet / landscape: text on the left, the artwork on the right fading into black. */
@Composable
private fun WideHeroPage(
    anime: Anime,
    dims: Dimens,
    buttons: @Composable (Boolean) -> Unit,
) {
    val details = remember(anime.id) { meta(anime) }

    Box(modifier = Modifier.fillMaxSize().background(KiroBackground)) {
        com.biaruuu.kiro.ui.components.HdArtwork(
            anime,
            Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.62f).fillMaxHeight(),
            anime.displayTitle,
        )
        // Fade the art into black from the left and from the bottom.
        Box(
            Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.62f).fillMaxHeight()
                .background(Brush.horizontalGradient(0f to KiroBackground, 0.5f to KiroBackground.copy(alpha = 0f))),
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.3f)
                .background(Brush.verticalGradient(0f to Color.Transparent, 1f to KiroBackground)),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth(0.46f)
                .fillMaxHeight()
                .padding(start = dims.gutter, end = 24.dp, top = 64.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            if (details.isNotEmpty()) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.labelLarge,
                    color = KiroText.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(
                text = anime.displayTitle,
                fontSize = dims.heroTitle,
                lineHeight = dims.heroTitle * 1.2f,
                fontWeight = FontWeight.Bold,
                color = KiroText,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(20.dp))
            buttons(false)
        }
    }
}

/** Up to six names: the AniList genres first, then the strongest non-spoiler tags (rank 60+), as Crunchyroll mixes genres and themes. */
internal fun heroGenres(anime: Anime): List<String> =
    (anime.genres + com.biaruuu.kiro.data.AniListApi.tagsFor(anime.id))
        .distinctBy { it.lowercase() }
        .take(6)
