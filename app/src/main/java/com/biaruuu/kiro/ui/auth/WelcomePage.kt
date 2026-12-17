package com.biaruuu.kiro.ui.auth

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.Connectivity
import com.biaruuu.kiro.ui.components.HdArtwork
import com.biaruuu.kiro.ui.components.TitleLogo
import com.biaruuu.kiro.ui.components.approved
import com.biaruuu.kiro.ui.components.rememberTmdbMeta
import com.biaruuu.kiro.ui.home.SpotlightPagePills
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBackground
import com.biaruuu.kiro.ui.theme.KiroText
import kotlinx.coroutines.CancellationException

/** Use the same public, disk-cached Home query as Spotlight, even during offline startup. */
@Composable
private fun welcomeHeroes(): List<Anime> {
    val context = LocalContext.current.applicationContext
    val online by Connectivity.online.collectAsStateWithLifecycle()
    var heroes by remember { mutableStateOf(emptyList<Anime>()) }
    LaunchedEffect(online) {
        Connectivity.start(context)
        if (!online && heroes.isNotEmpty()) return@LaunchedEffect
        try {
            val current = AniListRepository.loadHome().hero.distinctBy { it.id }
            if (current.isNotEmpty()) heroes = current
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // No cached Home feed yet. Keep sign-in available with just the Kiro brand.
        }
    }
    return approved(heroes).take(6)
}

private val welcomeShade = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = .72f),
    .23f to Color.Transparent,
    .44f to Color.Transparent,
    .68f to Color.Black.copy(alpha = .45f),
    .87f to Color.Black.copy(alpha = .86f),
    1f to KiroBackground,
)

@Composable
private fun SpotlightSlide(anime: Anime) {
    val metadata by rememberTmdbMeta(anime)
    BoxWithConstraints(Modifier.fillMaxSize().background(KiroBackground)) {
        val landscape = maxWidth > maxHeight * 1.2f
        val compact = maxHeight < 320.dp
        val logoHeight = if (compact) 52.dp else 76.dp
        val details = remember(anime) {
            (listOfNotNull(anime.seasonYear.takeIf { it > 0 }?.toString()) + anime.genres.take(3))
                .joinToString("  ·  ")
        }
        // Home's original-size TMDB portrait (textless when available) and AniList fallback.
        HdArtwork(
            anime, modifier = Modifier.align(Alignment.CenterEnd)
                .fillMaxWidth(if (landscape) .64f else 1f).fillMaxHeight(),
            alignment = Alignment.TopCenter, metadata = metadata,
        )
        if (landscape) Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
            .36f to KiroBackground, .77f to Color.Transparent,
        )))
        Box(Modifier.matchParentSize().background(welcomeShade))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(if (landscape) .48f else 1f)
            .padding(horizontal = 20.dp).padding(bottom = 44.dp)) {
            Box(Modifier.widthIn(max = 254.dp).fillMaxWidth().height(logoHeight), contentAlignment = Alignment.BottomStart) {
                TitleLogo(metadata?.logoUrl, anime.displayTitle, Alignment.BottomStart, maxHeight = logoHeight) {
                    Text(anime.displayTitle, color = KiroText, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                        fontSize = if (compact) 20.sp else 28.sp, lineHeight = if (compact) 24.sp else 32.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (details.isNotBlank() && !compact) {
                Text(details, Modifier.padding(top = 12.dp), color = Color(0xFFE0E1E6),
                    fontFamily = CrBody, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun WelcomeGallery(ready: Boolean) {
    val heroes = welcomeHeroes()
    Box(Modifier.fillMaxSize().background(KiroBackground)) {
        if (heroes.isEmpty()) {
            Brand(Modifier.align(Alignment.Center))
            return@Box
        }
        val pager = rememberPagerState { heroes.size }
        val owner = LocalLifecycleOwner.current
        var pressed by remember { mutableStateOf(false) }
        val progress = remember(pager.settledPage, heroes.size) { Animatable(0f) }
        LaunchedEffect(owner, ready, progress, pressed) {
            if (!ready || pressed || heroes.size < 2) return@LaunchedEffect
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                if (!ValueAnimator.areAnimatorsEnabled()) {
                    progress.snapTo(1f)
                    return@repeatOnLifecycle
                }
                progress.animateTo(1f, tween(((1f - progress.value) * 6000).toInt(), easing = LinearEasing))
                if (!pager.isScrollInProgress && ValueAnimator.areAnimatorsEnabled()) {
                    pager.animateScrollToPage((pager.settledPage + 1) % heroes.size, animationSpec = tween(500))
                }
            }
        }
        HorizontalPager(
            state = pager, key = { heroes[it].id }, beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    try {
                        do { val event = awaitPointerEvent() } while (event.changes.any { it.pressed })
                    } finally { pressed = false }
                }
            },
        ) { index -> SpotlightSlide(heroes[index]) }
        Brand(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 18.dp, top = 10.dp), small = true)
        if (heroes.size > 1) SpotlightPagePills(
            count = heroes.size, state = pager, progress = progress,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 16.dp),
        )
    }
}

@Composable
internal fun WelcomePage(ready: Boolean, panel: @Composable ColumnScope.() -> Unit) {
    val reveal = remember { Animatable(if (ready || !ValueAnimator.areAnimatorsEnabled()) 1f else 0f) }
    LaunchedEffect(ready) { if (ready) reveal.animateTo(1f, tween(300)) }
    BoxWithConstraints(Modifier.fillMaxSize().background(KiroBackground)) {
        val height = maxHeight
        val minGallery = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 204.dp
        Layout(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            content = {
                WelcomeGallery(ready)
                Box(Modifier.fillMaxWidth().background(KiroBackground), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier.widthIn(max = 520.dp).fillMaxWidth().graphicsLayer {
                            alpha = .8f + reveal.value * .2f
                            translationY = (1f - reveal.value) * 12.dp.toPx()
                        }.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        content = panel,
                    )
                }
            },
        ) { children, bounds ->
            val w = bounds.maxWidth
            val controls = children[1].measure(Constraints(minWidth = w, maxWidth = w))
            val y = maxOf(height.roundToPx() - controls.height, minGallery.roundToPx())
            val gallery = children[0].measure(Constraints.fixed(w, y))
            layout(w, y + controls.height) {
                gallery.place(0, 0)
                controls.place(0, y)
            }
        }
    }
}
