package com.biaruuu.kiro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.TmdbMeta
import com.biaruuu.kiro.ui.theme.KiroSurface

private val Muted = Color(0xFFA0A0A8)

/** "14+" from TMDB's age rating ("U/A 13+", "TV-14", "R"...); null when there is none. */
fun ageLabel(meta: TmdbMeta?): String? {
    val c = meta?.certification?.trim().orEmpty()
    if (c.isEmpty()) return null
    Regex("(\\d{1,2})\\s*\\+").find(c)?.let { return it.groupValues[1] + "+" }
    Regex("(?i)tv-?(ma|14|pg|y7|y|g)").find(c)?.let {
        return when (it.groupValues[1].lowercase()) { "ma" -> "17+"; "14" -> "14+"; "pg" -> "10+"; "y7" -> "7+"; else -> "All" }
    }
    return when (c.uppercase()) { "R" -> "17+"; "PG-13" -> "13+"; "PG" -> "10+"; "G", "U" -> "All"; else -> c }
}

/**
 * Language chips, only for what Kiro has verified: "FIL" audio when the title (or episode) is in the Filipino dub
 * library, "EN" audio / "EN" subtitles only once a real stream proved them (see LangFacts). Nothing is guessed, and
 * with nothing verified no row is drawn at all.
 */
@Composable
fun AudioSubLine(
    dubbed: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Muted,
    size: Int = 12,
    iconSize: Int = 16,
    gap: Int = 9,
    shadow: androidx.compose.ui.graphics.Shadow? = null,
    enAudio: Boolean = false,
    enSubs: Boolean = false,
) {
    if (!dubbed && !enAudio && !enSubs) return
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        var first = true
        fun gapIfNeeded(): Boolean { val g = !first; first = false; return g }
        if (enAudio) {
            gapIfNeeded()
            LangChip("EN", R.drawable.ic_mic_outline, color, size, iconSize, shadow)
        }
        if (enSubs) {
            if (gapIfNeeded()) Spacer(Modifier.width(gap.dp))
            LangChip("EN", R.drawable.ic_subtitles, color, size, iconSize, shadow)
        }
        if (dubbed) {
            if (gapIfNeeded()) Spacer(Modifier.width(gap.dp))
            LangChip("FIL", R.drawable.ic_mic_outline, color, size, iconSize, shadow)
        }
    }
}

/** The verified English chips for a title ([episode] 0) or one episode, recomputed when new facts arrive. */
@Composable
fun rememberEnglishFacts(animeId: Int, episode: Int = 0): Pair<Boolean, Boolean> {
    val context = androidx.compose.ui.platform.LocalContext.current
    val version by com.biaruuu.kiro.data.LangFacts.version.collectAsState()
    androidx.compose.runtime.LaunchedEffect(animeId) { com.biaruuu.kiro.data.LangFacts.ensure(context, animeId) }
    return remember(animeId, episode, version) {
        com.biaruuu.kiro.data.LangFacts.enAudio(context, animeId, episode) to com.biaruuu.kiro.data.LangFacts.enSubs(context, animeId, episode)
    }
}

@Composable
private fun LangChip(label: String, icon: Int, color: Color, size: Int, iconSize: Int, shadow: androidx.compose.ui.graphics.Shadow?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label, color = color, fontSize = size.sp, fontWeight = FontWeight.Medium, fontFamily = com.biaruuu.kiro.ui.theme.CrBody,
            style = androidx.compose.ui.text.TextStyle(shadow = shadow), maxLines = 1, softWrap = false,
        )
        Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.padding(start = 1.dp).size(iconSize.dp))
    }
}

/** The age to show: TMDB's certification, otherwise a guess from the genres (18+ ecchi, 16+ dark, else 13+). */
fun ageFor(meta: TmdbMeta?, anime: Anime): String {
    ageLabel(meta)?.let { return it }
    val g = anime.genres
    return when {
        g.any { it.equals("Hentai", true) || it.equals("Ecchi", true) } -> "18+"
        g.any { it.equals("Horror", true) || it.equals("Psychological", true) || it.equals("Thriller", true) } -> "16+"
        else -> "13+"
    }
}

/** Slanted age tile ("/" lean): 18 dp tall, at least 34 dp wide, dark gray, bold italic white text. */
@Composable
fun AgeTile(text: String, modifier: Modifier = Modifier) {
    val slant = with(androidx.compose.ui.platform.LocalDensity.current) { 5.dp.toPx() }
    val shape = remember(slant) {
        androidx.compose.foundation.shape.GenericShape { size, _ ->
            moveTo(slant, 0f); lineTo(size.width, 0f); lineTo(size.width - slant, size.height); lineTo(0f, size.height); close()
        }
    }
    Box(
        modifier = modifier
            .height(18.dp)
            .widthIn(min = 34.dp)
            .clip(shape)
            .background(Color(0xFF3A3A3F))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 1, softWrap = false)
    }
}

/**
 * Home poster card: the poster with the title's own logo artwork over its bottom edge, then the title
 * and the audio / subtitle languages with a ⋮ menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CrPosterCard(
    anime: Anime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dubbed: Boolean = false,
    rank: Int = 0,
) {
    val meta by rememberTmdbMeta(anime)
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Column(modifier = modifier.combinedClickable(onClick = onClick, onLongClick = { menu = true })) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(2.dp))
                .background(KiroSurface),
        ) {
            AsyncImage(
                model = anime.posterUrl,
                contentDescription = anime.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            val logo = meta?.logoUrl
            if (!logo.isNullOrEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f)))
                        .padding(start = 10.dp, end = 10.dp, top = 22.dp, bottom = 10.dp),
                ) {
                    AsyncImage(
                        model = logo,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomCenter,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 46.dp),
                    )
                }
            }
            if (com.biaruuu.kiro.data.MyListStore.isInList(context, anime.id)) {
                // Dark corner with a blue bookmark flag, like the saved marker on the reference.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(40.dp)
                        .drawBehind {
                            val path = Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height); close() }
                            drawPath(path, Color.Black.copy(alpha = 0.72f))
                        },
                )
                // Bookmark ribbon with a V notch, hanging from the top edge.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 4.dp)
                        .size(width = 12.dp, height = 18.dp)
                        .drawBehind {
                            val ribbon = Path().apply {
                                moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height)
                                lineTo(size.width / 2f, size.height * 0.72f); lineTo(0f, size.height); close()
                            }
                            drawPath(ribbon, com.biaruuu.kiro.ui.theme.KiroBlue)
                        },
                )
            }
            if (rank > 0) {
                Text(
                    "$rank", color = Color.White, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        // One line like the reference; a long title shrinks (14 sp down to 12 sp) before it is ever cut.
        var titleSize by remember(anime.id) { androidx.compose.runtime.mutableFloatStateOf(14f) }
        Text(
            anime.displayTitle, color = Color.White, fontSize = titleSize.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal,
            fontFamily = com.biaruuu.kiro.ui.theme.CrBrand,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow && titleSize > 12f) titleSize -= 0.5f },
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            val (enA, enS) = rememberEnglishFacts(anime.id)
            AudioSubLine(dubbed, Modifier.weight(1f), enAudio = enA, enSubs = enS)
            Box {
                Icon(
                    painterResource(R.drawable.fluent_more_vertical_regular), contentDescription = "More",
                    tint = Muted, modifier = Modifier.size(24.dp).clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = { menu = true }).padding(2.dp),
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    val inList = com.biaruuu.kiro.data.MyListStore.isInList(context, anime.id)
                    DropdownMenuItem(
                        text = { Text(if (inList) "Remove from Favourites" else "Add to Favourites") },
                        onClick = {
                            menu = false
                            if (!com.biaruuu.kiro.data.CloudSync.allowed(context)) com.biaruuu.kiro.data.CloudSync.requireLogin(context)
                            else com.biaruuu.kiro.data.MyListStore.toggle(context, anime)
                        },
                    )
                    DropdownMenuItem(text = { Text("Details") }, onClick = { menu = false; onClick() })
                }
            }
        }
    }
}
