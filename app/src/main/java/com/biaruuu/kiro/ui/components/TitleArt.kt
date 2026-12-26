package com.biaruuu.kiro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.TmdbMeta

/** Title logo, score and age rating for [anime]; null until TMDB answers (or when it has none). */
@Composable
fun rememberTmdbMeta(anime: Anime): State<TmdbMeta?> = androidx.compose.runtime.key(anime.id) {
    produceState<TmdbMeta?>(initialValue = AniListRepository.cachedMeta(anime.id), anime.id) {
        if (value == null) {
            value = try {
                AniListRepository.tmdbMeta(anime)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }
}

/** The picture each card settled on. It is chosen once and not swapped again while the app is open. */
private val chosenArt = java.util.concurrent.ConcurrentHashMap<String, CardArt>()

/** How long a card stays blank waiting for better artwork before it keeps the plain cover. */
private const val ART_WAIT_MS = 2500L

private val ArtBlank = Color(0xFF17181B)

private data class CardArt(val image: String?, val logo: String? = null)

/** The answer about a title's artwork; [meta] is null when there is none. */
class SettledMeta(val meta: TmdbMeta?)

/** Null while the artwork is still being looked up, so nothing is drawn that would be replaced a moment later. */
@Composable
fun rememberSettledMeta(anime: Anime): SettledMeta? = androidx.compose.runtime.key(anime.id) {
    produceState<SettledMeta?>(initialValue = AniListRepository.cachedMeta(anime.id)?.let { SettledMeta(it) }, anime.id) {
        if (value == null) {
            value = SettledMeta(
                kotlinx.coroutines.withTimeoutOrNull(ART_WAIT_MS) {
                    try {
                        AniListRepository.tmdbMeta(anime)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                },
            )
        }
    }.value
}

/** Trim transparent padding once on Coil's worker thread so Fit uses the logo's ink bounds. */
private object TrimLogo : coil.transform.Transformation {
    override val cacheKey = "kiro.title.trim.v1"

    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap {
        if (!input.hasAlpha()) return input
        var left = input.width
        var top = input.height
        var right = -1
        var bottom = -1
        val row = IntArray(input.width)
        for (y in 0 until input.height) {
            input.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for (x in row.indices) if ((row[x] ushr 24) > 10) {
                left = minOf(left, x)
                right = maxOf(right, x)
                top = minOf(top, y)
                bottom = y
            }
        }
        return if (right < left) input else android.graphics.Bitmap.createBitmap(
            input, left, top, right - left + 1, bottom - top + 1,
        )
    }
}

/**
 * The anime's own title artwork (transparent logo from TMDB). [fallback] is shown while it loads
 * or when TMDB has no logo, so there is never an empty gap.
 */
@Composable
fun TitleLogo(
    logoUrl: String?,
    contentDescription: String,
    alignment: Alignment = Alignment.CenterStart,
    maxHeight: androidx.compose.ui.unit.Dp = 72.dp,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
) {
    var failed by remember(logoUrl) { mutableStateOf(false) }
    if (logoUrl.isNullOrEmpty() || failed) {
        fallback()
        return
    }
    val context = LocalContext.current
    AsyncImage(
        model = remember(logoUrl, context) {
            coil.request.ImageRequest.Builder(context).data(logoUrl).size(coil.size.Size.ORIGINAL)
                .allowHardware(false).transformations(TrimLogo).build()
        },
        onError = { failed = true },
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        alignment = alignment,
        modifier = modifier.fillMaxWidth().heightIn(max = maxHeight),
    )
}

/** The gold "IMDB 8.5" tile and the white "PARENTAL GUIDANCE U/A 13+" tile. */
@Composable
fun RatingBadges(meta: TmdbMeta?, modifier: Modifier = Modifier) {
    if (meta == null) return
    val score = meta.ratingLabel
    val cert = meta.certification
    if (score.isEmpty() && cert.isNullOrEmpty()) return
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (score.isNotEmpty()) {
            Badge(top = "IMDB", bottom = score, topBg = Color(0xFFB8860B), topFg = Color.Black, bottomBg = Color(0xFFF5C518))
            Spacer(Modifier.width(10.dp))
        }
        if (!cert.isNullOrEmpty()) {
            Badge(top = "PARENTAL GUIDANCE", bottom = cert, topBg = Color(0xFF111111), topFg = Color.White, bottomBg = Color(0xFFF2F2F2))
        }
    }
}

@Composable
private fun Badge(top: String, bottom: String, topBg: Color, topFg: Color, bottomBg: Color) {
    Column(
        modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(bottomBg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.background(topBg), contentAlignment = Alignment.Center) {
            Text(
                top,
                color = topFg,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            )
        }
        Text(
            bottom,
            color = Color.Black,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}


/**
 * Full-bleed artwork for a hero: the full-resolution poster when there is one, otherwise the cover.
 * Nothing is shown until that is known, so the picture never changes in front of the viewer.
 */
@androidx.compose.runtime.Composable
fun HdArtwork(
    anime: Anime,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    contentDescription: String? = null,
    alignment: androidx.compose.ui.Alignment = androidx.compose.ui.Alignment.Center,
) {
    val settled = rememberSettledMeta(anime)
    val key = "hero:${anime.id}"
    val art = chosenArt[key] ?: settled?.let { found ->
        val image = found.meta?.posterUrl?.takeIf { it.isNotBlank() } ?: anime.heroUrl
        CardArt(image).also { if (image != null) chosenArt[key] = it }
    }
    var failed by remember(anime.id, art?.image) { mutableStateOf(false) }
    AsyncImage(
        model = if (failed) anime.heroUrl else art?.image,
        onError = { failed = true },
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        alignment = alignment,
        modifier = modifier.background(ArtBlank),
    )
}

/** Put the TMDB title logo over the art (true), or show TMDB's English poster / the plain cover only (false). */
private const val LOGO_FIRST = true

/**
 * A poster with the show's title artwork, picked once: 1) title logo over the textless poster (or the cover), on a
 * bottom scrim; 2) no logo: the English poster (its title is drawn in); 3) the plain cover. Sizes are proportional,
 * so it suits any poster size. It fills its parent; the caller sets the 2:3 size and draws any corner badge on top.
 */
@Composable
fun TitleArtPoster(anime: Anime, modifier: Modifier = Modifier, contentDescription: String? = anime.displayTitle) {
    val settled = rememberSettledMeta(anime)
    val key = "card:${anime.id}"
    val art = chosenArt[key] ?: settled?.let { found ->
        val logo = found.meta?.logoUrl?.takeIf { LOGO_FIRST && it.isNotBlank() }
        val image = if (logo != null) {
            found.meta?.textlessCardUrl?.takeIf { it.isNotBlank() } ?: anime.posterUrl
        } else {
            found.meta?.cardPosterUrl?.takeIf { it.isNotBlank() } ?: anime.posterUrl
        }
        CardArt(image, logo).also { if (image != null) chosenArt[key] = it }
    }
    var failed by remember(anime.id, art?.image) { mutableStateOf(false) }
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.background(ArtBlank)) {
        val h = maxHeight
        AsyncImage(
            model = if (failed) anime.posterUrl else art?.image,
            onError = { failed = true },
            contentDescription = contentDescription, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        val logo = art?.logo
        if (logo != null) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.35f).background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)),
                    ),
                ),
            )
            AsyncImage(
                model = logo, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = h * 0.05f)
                    .fillMaxWidth(0.8f).heightIn(max = h * 0.23f),
            )
        }
    }
}
