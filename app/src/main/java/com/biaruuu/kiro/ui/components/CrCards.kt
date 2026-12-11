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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
 * Crunchyroll-style language line: Japanese audio with English subtitles for everything, plus a Filipino
 * audio chip when the title is in the Filipino dub library.
 */
@Composable
fun AudioSubLine(dubbed: Boolean, modifier: Modifier = Modifier, color: Color = Muted, size: Int = 14) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        LangChip("EN", R.drawable.fluent_closed_caption_regular, color, size)
        if (dubbed) {
            Spacer(Modifier.width(8.dp))
            LangChip("FIL", R.drawable.fluent_mic_regular, color, size)
        }
    }
}

@Composable
private fun LangChip(label: String, icon: Int, color: Color, size: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = color, fontSize = size.sp, fontWeight = FontWeight.Normal, maxLines = 1)
        Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.padding(start = 1.dp).size((size + 2).dp))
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
                Icon(
                    painterResource(R.drawable.ic_bookmark_filled), contentDescription = "In your favourites", tint = com.biaruuu.kiro.ui.theme.KiroBlue,
                    modifier = Modifier.align(Alignment.TopEnd).padding(end = 2.dp).size(20.dp),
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
        Text(
            anime.displayTitle, color = Color.White, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            AudioSubLine(dubbed, Modifier.weight(1f), size = 14)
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
