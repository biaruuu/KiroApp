package com.biaruuu.kiro.ui.detail

import com.biaruuu.kiro.ui.theme.KiroText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import com.biaruuu.kiro.ui.components.DetailSkeleton
import androidx.compose.material3.Icon
import androidx.compose.ui.text.style.TextAlign
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.CrunchyrollType
import com.biaruuu.kiro.ui.components.ageFor
import com.biaruuu.kiro.ui.components.rememberTmdbMeta
import androidx.compose.runtime.State
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.ui.components.ErrorState
import com.biaruuu.kiro.ui.theme.KiroAccent

private val Bg = Color(0xFF000000)
private val DividerColor = Color(0xFF333335)
private val MutedText = Color(0xFF8E8E93)

/** The full "Detail" page opened from the "More" link. */
private val Muted = Color(0xFFA0A0A8)

@Composable
fun MoreDetailScreen(animeId: Int, onBack: () -> Unit, modifier: Modifier = Modifier) = CrunchyrollType {
    val vm: DetailViewModel = viewModel(key = "detail-$animeId", factory = DetailViewModel.Factory(animeId))
    val state by vm.state.collectAsState()
    val anime = state.base
    val detail = state.detail

    Column(modifier = modifier.fillMaxSize().background(Bg)) {
        Row(
            modifier = Modifier.statusBarsPadding().fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable(onClick = onBack),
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

        when {
            anime == null && state.error != null -> ErrorState(state.error!!, onRetry = vm::load)
            anime == null -> DetailSkeleton()
            else -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(top = 8.dp),
                ) {
                    Text(
                        anime.displayTitle,
                        color = Color.White,
                        fontFamily = CrBrand,
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp,
                        lineHeight = 34.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        synopsis(anime).ifEmpty { "No synopsis available." },
                        color = Color.White,
                        fontFamily = CrBody,
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                    )

                    val meta by rememberTmdbMeta(anime)
                    // Descriptors only from AniList genres that clearly say it; otherwise just the age.
                    val descriptors = buildList {
                        if (anime.genres.any { it.equals("Hentai", true) }) add("Explicit Content")
                        if (anime.genres.any { it.equals("Ecchi", true) }) add("Suggestive Themes")
                        if (anime.genres.any { it.equals("Horror", true) }) add("Horror")
                    }
                    Facet("Content Advisory", (listOf(ageFor(meta, anime)) + descriptors).joinToString(", "))

                    val seasons = state.seasons
                    val totalEps = if (seasons.size > 1) seasons.sumOf { it.episodes } else anime.episodes
                    val duration = buildList {
                        if (seasons.size > 1) add("${seasons.size} Seasons")
                        if (totalEps > 0) add(if (totalEps == 1) "1 Episode" else "$totalEps Episodes")
                    }.joinToString(", ")
                    if (duration.isNotEmpty()) Facet("Duration", duration)

                    val dubShows by com.biaruuu.kiro.data.TagalogDub.shows.collectAsState()
                    val dubbed = dubShows.any { it.id == anime.id }
                    // Languages Kiro has actually seen in the streams of the episodes checked so far (plus the
                    // Filipino dub library). Nothing is guessed.
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val langVersion by com.biaruuu.kiro.data.LangFacts.version.collectAsState()
                    val (checked, seen) = remember(anime.id, langVersion) { com.biaruuu.kiro.data.LangFacts.summary(context, anime.id) }
                    val audio = listOfNotNull("Japanese".takeIf { seen.ja }, "English".takeIf { seen.enAudio }, "Filipino".takeIf { dubbed })
                    if (audio.isNotEmpty()) Facet("Audio", audio.joinToString(", "))
                    if (seen.enSubs) Facet("Subtitles", "English")
                    if (checked > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (checked == 1) "Based on 1 episode checked so far" else "Based on $checked episodes checked so far",
                            color = Muted, fontFamily = CrBody, fontSize = 12.sp,
                        )
                    }

                    val cast = detail?.cast.orEmpty()
                    if (cast.isNotEmpty()) Facet("Cast", cast.joinToString(", "))

                    val credits = detail?.let(::creditRows).orEmpty()
                    credits.forEach { (label, names) -> Facet(label, names) }

                    if (detail == null && state.loading) {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = com.biaruuu.kiro.ui.theme.KiroBlue, modifier = Modifier.size(28.dp))
                        }
                    }

                    Spacer(Modifier.height(32.dp))
                    Text("Source: AniList", color = Muted, fontFamily = CrBody, fontSize = 12.sp)
                    Spacer(Modifier.navigationBarsPadding().height(32.dp))
                }
            }
        }
    }
}

/** Heading (16 sp white) over its value (16 sp gray), 32 dp below the section before it. */
@Composable
private fun Facet(heading: String, value: String) {
    Spacer(Modifier.height(32.dp))
    Text(heading, color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Start)
    Spacer(Modifier.height(6.dp))
    Text(value, color = Muted, fontFamily = CrBody, fontSize = 16.sp, lineHeight = 23.sp, textAlign = TextAlign.Start)
}
