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
import androidx.compose.foundation.layout.defaultMinSize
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
import com.biaruuu.kiro.ui.components.ageFor
import com.biaruuu.kiro.ui.components.rememberTmdbMeta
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

/** Key art height as a share of the screen width on phones (about 1:1, like the reference). */
private const val ART_RATIO = 1.02f

/**
 * Everything under the art on phones: 8 gap + 40 meta row (two genre lines) + 12 + 60 description (3 lines) + 20 + 44 buttons,
 * then 24 to the page pills, 8 for the pills and 4 under them.
 */
private val PhoneTextBlock = 229.dp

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
fun HeroCarousel(
    heroes: List<Anime>,
    onPlay: (Anime) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dims = LocalDimens.current
    val wide = dims.windowClass != WindowClass.Compact
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val pagerState = rememberPagerState(pageCount = { heroes.size })

    // settledPage (not currentPage) so the timer restarts only after a slide has fully landed.
    LaunchedEffect(pagerState.settledPage, heroes.size) {
        if (heroes.size > 1) {
            delay(AUTO_ADVANCE_MS)
            if (!pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage(
                    page = (pagerState.settledPage + 1) % heroes.size,
                    animationSpec = tween(durationMillis = 600),
                )
            }
        }
    }

    // Safety net: if a swipe ever ends between two slides, glide to the nearest one.
    LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow { pagerState.isScrollInProgress }.collect { moving ->
            if (!moving) {
                delay(250)
                if (!pagerState.isScrollInProgress && pagerState.currentPageOffsetFraction != 0f) {
                    pagerState.animateScrollToPage(pagerState.currentPage)
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val artHeight = maxWidth * ART_RATIO
        // The hero runs behind the status bar. Phones: art + text block; wider screens keep their own ratio.
        val height = if (wide) minOf(maxWidth / dims.heroAspect + statusBar, (screenHeightDp * 0.88f).dp)
        else artHeight + PhoneTextBlock

        Box(modifier = Modifier.fillMaxWidth().height(height)) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1, // preload the next banner so swipes never show a blank page
                key = { heroes[it].id },
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                if (wide) {
                    WideHeroPage(anime = heroes[page], dims = dims, onPlay = onPlay)
                } else {
                    PhoneHeroPage(anime = heroes[page], dims = dims, artHeight = artHeight, onPlay = onPlay)
                }
            }

            PagePills(
                count = heroes.size,
                state = pagerState,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = if (wide) 14.dp else 4.dp, start = dims.gutter),
            )
        }
    }
}

/** One 40 x 6 dp pill per slide; the current one fills in Kiro blue over the auto-advance time. Tap to jump. */
@Composable
private fun PagePills(count: Int, state: PagerState, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    LaunchedEffect(state.settledPage) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = AUTO_ADVANCE_MS.toInt(), easing = LinearEasing))
    }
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
                    .background(Color(0xFFD6D6D6).copy(alpha = 0.85f))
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

/**
 * Phone page: the key art fills the whole page behind the logo, meta row, description and button, with only a
 * light gradient over it (solid black just under the buttons, where the pills sit).
 */
@Composable
private fun PhoneHeroPage(
    anime: Anime,
    dims: Dimens,
    artHeight: Dp,
    onPlay: (Anime) -> Unit,
) {
    val tmdb by rememberTmdbMeta(anime)
    // TMDB art without text drawn into it; the title is shown through the logo instead.
    val art = tmdb?.posterUrl ?: anime.heroUrl
    val dubbed by com.biaruuu.kiro.data.TagalogDub.shows.collectAsState()
    val isDub = remember(dubbed, anime.id) { dubbed.any { it.id == anime.id } }

    Box(modifier = Modifier.fillMaxSize().background(KiroBackground)) {
        // How bright the lower half of this slide's art is (0 dark .. 1 white); very bright art gets a deeper fade.
        var brightness by remember(art) { androidx.compose.runtime.mutableFloatStateOf(0.4f) }
        val context = androidx.compose.ui.platform.LocalContext.current
        AsyncImage(
            model = coil.request.ImageRequest.Builder(context).data(art).allowHardware(false).crossfade(true).build(),
            contentDescription = anime.displayTitle, contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
            onSuccess = { st ->
                (st.result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.let { brightness = lowerHalfBrightness(it) }
            },
        )
        // Fade that darkens where the text is: clear to 38%, 0.35 at 55%, 0.65 at the meta row (70%, up to 0.8 on very
        // bright art), 0.85 behind the description and button (85%), solid black under the pills (last 8%).
        val metaAlpha = 0.65f + 0.15f * ((brightness - 0.45f) / 0.35f).coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.38f to Color.Transparent,
                        0.55f to Color.Black.copy(alpha = 0.35f + (metaAlpha - 0.65f)),
                        0.70f to Color.Black.copy(alpha = metaAlpha),
                        0.85f to Color.Black.copy(alpha = 0.85f),
                        0.92f to Color.Black,
                        1f to Color.Black,
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = dims.gutter)
                .padding(bottom = 36.dp),
        ) {
            TitleLogo(
                logoUrl = tmdb?.logoUrl,
                contentDescription = anime.displayTitle,
                alignment = Alignment.CenterStart,
                maxHeight = 110.dp,
                modifier = Modifier.fillMaxWidth(0.7f),
            ) {
                Text(
                    text = anime.displayTitle,
                    style = TextStyle(shadow = TextShadow),
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontFamily = CrBrand,
                    fontWeight = FontWeight.Bold,
                    color = KiroText,
                    textAlign = TextAlign.Start,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            // Slanted age tile, English audio and subtitle chips, then the genres.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 22.dp)) {
                AgeTile(ageFor(tmdb, anime))
                Spacer(Modifier.width(10.dp))
                val (enA, enS) = com.biaruuu.kiro.ui.components.rememberEnglishFacts(anime.id)
                AudioSubLine(isDub, color = Color(0xFFD0D0D0), size = 12, iconSize = 14, gap = 10, shadow = SoftShadow, enAudio = enA, enSubs = enS)
                val genres = remember(anime.id) { heroGenres(anime) }
                if (genres.isNotEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    GenreLine(genres, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(10.dp))
            val line = remember(anime.id) { NativeCore.cleanDescription(anime.description).replace('\n', ' ').trim() }
            Box(Modifier.fillMaxWidth().height(60.dp)) {
                Text(
                    text = line, color = Color.White, fontSize = 14.sp, lineHeight = 20.sp, fontFamily = com.biaruuu.kiro.ui.theme.CrBody,
                    style = TextStyle(shadow = SoftShadow),
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(18.dp))
            HeroButtons(anime, onPlay, fill = true)
        }
    }
}

/** "Start Watching E1" in Kiro blue plus an outlined bookmark button for My List. */
@Composable
private fun HeroButtons(anime: Anime, onPlay: (Anime) -> Unit, fill: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var inList by remember(anime.id) {
        androidx.compose.runtime.mutableStateOf(com.biaruuu.kiro.data.MyListStore.isInList(context, anime.id))
    }
    // The episode in progress if there is one, otherwise the first.
    val history = rememberWatchHistory()
    val resume = remember(history, anime.id) { history.firstOrNull { it.animeId == anime.id } }
    val label = if (resume != null) "Resume Watching E${resume.episode}" else "Start Watching E1"
    Row(
        modifier = if (fill) Modifier.fillMaxWidth() else Modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = { onPlay(anime) },
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = KiroBlue, contentColor = Color.Black),
            modifier = (if (fill) Modifier.weight(1f) else Modifier.width(230.dp)).height(44.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
        ) {
            Icon(painterResource(R.drawable.fluent_play_regular), contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, fontFamily = CrBrand)
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .border(2.dp, KiroBlue, CircleShape)
                .clickable {
                    if (!com.biaruuu.kiro.data.CloudSync.allowed(context)) {
                        com.biaruuu.kiro.data.CloudSync.requireLogin(context)
                    } else {
                        inList = com.biaruuu.kiro.data.MyListStore.toggle(context, anime)
                        com.biaruuu.kiro.ui.i18n.I18nToast.make(
                            context,
                            if (inList) "Added to Favourites" else "Removed from Favourites",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (inList) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark_outline),
                contentDescription = "Favourites", tint = KiroBlue, modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** Tablet / landscape: text on the left, the artwork on the right fading into black. */
@Composable
private fun WideHeroPage(
    anime: Anime,
    dims: Dimens,
    onPlay: (Anime) -> Unit,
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
            HeroButtons(anime, onPlay)
        }
    }
}

/** Up to six names: the AniList genres first, then the strongest non-spoiler tags (rank 60+), as Crunchyroll mixes genres and themes. */
internal fun heroGenres(anime: Anime): List<String> =
    (anime.genres + com.biaruuu.kiro.data.AniListApi.tagsFor(anime.id))
        .distinctBy { it.lowercase() }
        .take(6)

/**
 * Up to six genres. One line, left-aligned, when it fits; otherwise two lines, centred. When even two lines are
 * not enough, whole genres are dropped from the end (never "...").
 */
@Composable
private fun GenreLine(genres: List<String>, modifier: Modifier = Modifier) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val base = androidx.compose.material3.LocalTextStyle.current.copy(
        fontSize = 13.sp, lineHeight = 16.sp, fontFamily = com.biaruuu.kiro.ui.theme.CrBody, shadow = SoftShadow,
    )
    BoxWithConstraints(modifier) {
        val maxPx = constraints.maxWidth
        val (text, oneLine) = remember(genres, maxPx, base) {
            fun overflows(t: String, lines: Int) = measurer.measure(
                androidx.compose.ui.text.AnnotatedString(t), base,
                constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxPx), maxLines = lines, softWrap = lines > 1,
            ).hasVisualOverflow
            val full = genres.joinToString(", ")
            if (!overflows(full, 1)) full to true
            else {
                var n = genres.size
                while (n > 1 && overflows(genres.take(n).joinToString(", "), 2)) n--
                genres.take(n).joinToString(", ") to false
            }
        }
        Text(
            text, style = base, color = Color(0xFFD0D0D0), maxLines = if (oneLine) 1 else 2, softWrap = !oneLine,
            textAlign = if (oneLine) TextAlign.Start else TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Average brightness (0..1) of the lower half of the image, measured on a tiny downscaled copy. */
private fun lowerHalfBrightness(bitmap: android.graphics.Bitmap): Float {
    if (bitmap.width < 2 || bitmap.height < 2) return 0.4f
    val small = android.graphics.Bitmap.createScaledBitmap(bitmap, 16, 32, true)
    var sum = 0f
    var n = 0
    for (y in 16 until 32) for (x in 0 until 16) {
        val c = small.getPixel(x, y)
        sum += (0.299f * android.graphics.Color.red(c) + 0.587f * android.graphics.Color.green(c) + 0.114f * android.graphics.Color.blue(c)) / 255f
        n++
    }
    if (small !== bitmap) small.recycle()
    return sum / n
}
