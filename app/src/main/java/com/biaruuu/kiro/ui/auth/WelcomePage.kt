package com.biaruuu.kiro.ui.auth

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.Connectivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Use the same cover URLs as Home. Store only public art URLs, never account identifiers. */
@Composable
private fun welcomeArt(): List<String> {
    val context = LocalContext.current.applicationContext
    val prefs = remember { context.getSharedPreferences("kiro_welcome", 0) }
    var covers by remember {
        mutableStateOf(prefs.getString("covers", null)?.lines()?.filter { it.startsWith("https://") }.orEmpty().take(4))
    }
    val online by Connectivity.online.collectAsStateWithLifecycle()
    LaunchedEffect(online) {
        Connectivity.start(context)
        if (!online || !Connectivity.isOnline(context)) return@LaunchedEffect
        if (covers.isNotEmpty() && System.currentTimeMillis() - prefs.getLong("at", 0) in 0L..21_600_000L) return@LaunchedEffect
        try {
            val home = AniListRepository.loadHome()
            val fresh = (home.hero + home.sections.flatMap { it.items })
                .mapNotNull { it.heroUrl }.filter { it.startsWith("https://") }.distinct().take(4)
            if (fresh.size >= 3) {
                covers = fresh
                prefs.edit().putString("covers", fresh.joinToString("\n")).putLong("at", System.currentTimeMillis()).apply()
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Keep the bundled art and any cached posters. */ }
    }
    return covers
}

@Composable
private fun WelcomeGallery(ready: Boolean, modifier: Modifier) {
    val covers = welcomeArt()
    val count = covers.size + 1
    val pager = rememberPagerState { count }
    val owner = LocalLifecycleOwner.current
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    val context = LocalContext.current
    LaunchedEffect(owner, count, ready, dragged) {
        if (!ready || dragged || count < 2) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                delay(6000)
                if (!pager.isScrollInProgress && ValueAnimator.areAnimatorsEnabled()) {
                    pager.animateScrollToPage((pager.currentPage + 1) % count, animationSpec = tween(480))
                }
            }
        }
    }
    Box(modifier.background(Color(0xFF0B2845))) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { index ->
            val url = covers.getOrNull(index - 1)
            val request = remember(url, context) {
                ImageRequest.Builder(context).data(url ?: R.drawable.welcome_sky)
                    .error(R.drawable.welcome_sky).crossfade(if (url == null || !ValueAnimator.areAnimatorsEnabled()) 0 else 240)
                    .build()
            }
            AsyncImage(request, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = .26f), .19f to Color.Transparent,
            .70f to Color.Transparent, 1f to Color.Black.copy(alpha = .58f),
        )))
        if (count > 1) Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 42.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(count) { i ->
                Box(Modifier.size(if (pager.currentPage == i) 7.dp else 6.dp)
                    .background(Color.White.copy(alpha = if (pager.currentPage == i) 1f else .48f), CircleShape))
            }
        }
    }
}

@Composable
internal fun WelcomePage(ready: Boolean, panel: @Composable ColumnScope.() -> Unit) {
    val reveal = remember { Animatable(if (ready || !ValueAnimator.areAnimatorsEnabled()) 1f else 0f) }
    LaunchedEffect(ready) { if (ready) reveal.animateTo(1f, tween(300)) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        // Reserve room for the full panel, then give all remaining space to the art.
        // On small windows the complete page can scroll, including the legal links.
        val height = maxHeight
        val overlap = 26.dp
        Layout(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            content = {
                WelcomeGallery(ready, Modifier.fillMaxSize())
                Column(
                Modifier.fillMaxWidth().graphicsLayer {
                    alpha = .8f + reveal.value * .2f
                    translationY = (1f - reveal.value) * 18.dp.toPx()
                }.clip(RoundedCornerShape(topStart = overlap, topEnd = overlap))
                    .background(Color.White).heightIn(min = height * .36f)
                    .navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = panel,
                )
            },
        ) { children, bounds ->
            val w = bounds.maxWidth
            val sheet = children[1].measure(Constraints(minWidth = w, maxWidth = w))
            val y = maxOf(height.roundToPx() - sheet.height, (height * .34f).roundToPx())
            val gallery = children[0].measure(Constraints.fixed(w, y + overlap.roundToPx()))
            layout(w, y + sheet.height) {
                gallery.place(0, 0)
                sheet.place(0, y)
            }
        }
    }
}
