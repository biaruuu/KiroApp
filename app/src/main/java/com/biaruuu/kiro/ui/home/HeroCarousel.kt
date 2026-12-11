package com.biaruuu.kiro.ui.home

import com.biaruuu.kiro.ui.theme.KiroText
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.biaruuu.kiro.ui.components.rememberTmdbMeta
import com.biaruuu.kiro.ui.components.TitleLogo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import com.biaruuu.kiro.R
import com.biaruuu.kiro.core.NativeCore
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.ui.theme.Dimens
import com.biaruuu.kiro.ui.theme.KiroBackground
import com.biaruuu.kiro.ui.theme.KiroBlue
import com.biaruuu.kiro.ui.theme.LocalDimens
import com.biaruuu.kiro.ui.theme.WindowClass
import kotlinx.coroutines.delay

private const val AUTO_ADVANCE_MS = 5000L

/** Soft shadow so white text stays readable on any artwork without a gradient overlay. */
private val TextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.75f),
    offset = Offset(0f, 2f),
    blurRadius = 10f,
)

/** First sentence of the description, capped so it fits on one or two lines. */
private fun tagline(description: String?): String {
    val text = NativeCore.cleanDescription(description).replace('\n', ' ').trim()
    if (text.isEmpty()) return ""
    val end = text.indexOfFirst { it == '.' || it == '!' || it == '?' }
    val sentence = if (end in 20..140) text.substring(0, end + 1) else text
    return if (sentence.length > 140) sentence.take(137).trimEnd() + "..." else sentence
}

/** "Action, Fantasy" */
private fun meta(anime: Anime): String {
    val parts = listOfNotNull(
        anime.genres.take(2).joinToString(", ").ifEmpty { null },
    )
    return parts.joinToString("  ·  ")
}

@Composable
fun HeroCarousel(
    heroes: List<Anime>,
    onPlay: (Anime) -> Unit,
    onNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    hasUnread: Boolean = false,
    onSchedule: () -> Unit = {},
) {
    val dims = LocalDimens.current
    val wide = dims.windowClass != WindowClass.Compact
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val pagerState = rememberPagerState(pageCount = { heroes.size })

    // Auto-advance. Keyed on the current page so a manual swipe restarts the timer, and it
    // never fights a swipe that is still in progress.
    // settledPage (not currentPage) so the timer restarts only after a slide has fully landed: currentPage flips at
    // the halfway point, which used to cancel the animation and leave the banner stuck between two slides.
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
        // The hero runs behind the status bar, so add it on top of the design height. Never
        // take more than most of the screen (matters in landscape).
        // Phones: like Crunchyroll the key art fills about three quarters of the screen; wider screens keep their own ratio.
        val height = if (wide) minOf(maxWidth / dims.heroAspect + statusBar, (screenHeightDp * 0.88f).dp)
        else maxOf((screenHeightDp * 0.74f).dp, maxWidth / 0.8f).coerceAtMost((screenHeightDp * 0.86f).dp)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1, // preload the next banner so swipes never show a blank page
                key = { heroes[it].id },
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                if (wide) {
                    WideHeroPage(anime = heroes[page], dims = dims, onPlay = onPlay)
                } else {
                    PhoneHeroPage(anime = heroes[page], dims = dims, onPlay = onPlay)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = dims.gutter, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(1.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onSchedule, modifier = Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.32f))) {
                    Icon(
                        painter = painterResource(R.drawable.fluent_calendar_regular),
                        contentDescription = "Schedule",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(16.dp))
                IconButton(onClick = onNotifications, modifier = Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.32f))) {
                    // Plain white bell like the reference. A faint offset copy underneath keeps
                    // it readable on bright artwork without putting a dark disc behind it.
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.fluent_alert_regular),
                            contentDescription = "Notifications",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                        if (hasUnread) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 1.dp, y = (-1).dp)
                                    .size(10.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(Color(0xFFFF4D4F)),
                            )
                        }
                    }
                }
                }
            }

            val progress = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(pagerState.settledPage) {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(durationMillis = AUTO_ADVANCE_MS.toInt(), easing = androidx.compose.animation.core.LinearEasing))
            }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 14.dp, start = dims.gutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(heroes.size) { index ->
                    val current = index == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .height(4.dp)
                            .width(if (heroes.size > 6) 28.dp else 40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(if (current) progress.value else if (index < pagerState.currentPage) 1f else 0f)
                                .clip(CircleShape)
                                .background(KiroBlue),
                        )
                    }
                }
            }
        }
    }
}

/** Phone: full-bleed cover art with a flat dim layer and centred text. No gradients. */
@Composable
private fun PhoneHeroPage(
    anime: Anime,
    dims: Dimens,
    onPlay: (Anime) -> Unit,
) {

    val artMeta by rememberTmdbMeta(anime)
    val art = artMeta?.posterUrl ?: anime.heroUrl
    Box(modifier = Modifier.fillMaxSize().background(KiroBackground)) {
        AsyncImage(
            model = art, contentDescription = anime.displayTitle, contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
        )
        // Frosted, darkened band behind the text: the artwork blurred and dimmed, fading in from the top.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.55f)
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 0.4f to Color.Black, 1f to Color.Black),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                    )
                },
        ) {
            AsyncImage(
                model = art, contentDescription = null, contentScale = ContentScale.Crop,
                alignment = Alignment.BottomCenter, modifier = Modifier.fillMaxSize().blur(28.dp),
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)))
        }
        // The key art stays bright; only its lower part fades into the black page.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.62f)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.45f to Color.Black.copy(alpha = 0.72f),
                        0.75f to Color.Black,
                        1f to Color.Black,
                    ),
                ),
        )
        val meta by rememberTmdbMeta(anime)
        val dubbed by com.biaruuu.kiro.data.TagalogDub.shows.collectAsState()
        val isDub = remember(dubbed, anime.id) { dubbed.any { it.id == anime.id } }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TitleLogo(
                logoUrl = meta?.logoUrl,
                contentDescription = anime.displayTitle,
                alignment = Alignment.Center,
                maxHeight = 120.dp,
                modifier = Modifier.fillMaxWidth(0.92f),
            ) {
                Text(
                    text = anime.displayTitle,
                    style = TextStyle(shadow = TextShadow),
                    fontSize = dims.heroTitle,
                    lineHeight = dims.heroTitle * 1.3f,
                    fontWeight = FontWeight.SemiBold,
                    color = KiroText,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(14.dp))
            // Age rating, audio and subtitle languages, then the genres: one quiet line.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                val age = com.biaruuu.kiro.ui.components.ageLabel(meta)
                if (age != null) {
                    Text(
                        age, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)).background(Color(0xFF3A3A3F)).padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                com.biaruuu.kiro.ui.components.AudioSubLine(isDub, color = Color.White, size = 14)
                val info = remember(anime.id) { genreLine(anime).replace("  ·  ", ", ") }
                if (info.isNotEmpty()) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        info, style = TextStyle(shadow = TextShadow), color = Color.White, fontSize = 14.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                }
            }
            val line = remember(anime.id) { fullDescription(anime.description) }
            if (line.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = line,
                    style = TextStyle(shadow = TextShadow),
                    color = KiroText,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Start,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(18.dp))
            HeroButtons(anime, onPlay, fill = true)
            Spacer(Modifier.height(18.dp))
        }
    }
}

/** The description cleaned up, up to a few sentences. */
private fun fullDescription(description: String?): String =
    NativeCore.cleanDescription(description).replace('\n', ' ').trim()

/** "Action  ·  Adventure  ·  Drama" */
private fun genreLine(anime: Anime): String =
    anime.genres.take(3).joinToString("  ·  ")

/** "Start Watching E1" in Kiro blue plus an outlined add-to-favourites button. */
@Composable
private fun HeroButtons(anime: Anime, onPlay: (Anime) -> Unit, fill: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var inList by androidx.compose.runtime.remember(anime.id) {
        androidx.compose.runtime.mutableStateOf(com.biaruuu.kiro.data.MyListStore.isInList(context, anime.id))
    }
    Row(
        modifier = if (fill) Modifier.fillMaxWidth() else Modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = { onPlay(anime) },
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = KiroBlue, contentColor = Color.White),
            modifier = (if (fill) Modifier.weight(1f) else Modifier.width(190.dp)).height(46.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
        ) {
            Icon(painterResource(R.drawable.fluent_play_filled), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Start Watching E1", fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, fontFamily = com.biaruuu.kiro.ui.theme.HeadingFont)
        }
        Box(
            modifier = Modifier
                .size(46.dp)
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

/** Tablet / landscape: solid text panel on the left, artwork on the right. No gradients. */
@Composable
private fun WideHeroPage(
    anime: Anime,
    dims: Dimens,
    onPlay: (Anime) -> Unit,
) {
    val details = remember(anime.id) { meta(anime) }

    Row(modifier = Modifier.fillMaxSize().background(KiroBackground)) {
        Column(
            modifier = Modifier
                .weight(0.46f)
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
        com.biaruuu.kiro.ui.components.HdArtwork(
            anime,
            Modifier.weight(0.54f).fillMaxHeight(),
            anime.displayTitle,
        )
    }
}

@Composable
private fun PlayButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(21.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = KiroText,
            contentColor = Color.Black,
        ),
        modifier = Modifier
            .width(136.dp)
            .height(42.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.fluent_play_filled),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text("Play", fontWeight = FontWeight.Medium, fontSize = 14.sp, fontFamily = com.biaruuu.kiro.ui.theme.HeadingFont)
    }
}
