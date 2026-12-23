package com.biaruuu.kiro.ui.wrapped

import android.content.Context
import android.graphics.Bitmap
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.Catalog
import com.biaruuu.kiro.data.TmdbMeta
import com.biaruuu.kiro.data.Wrapped
import com.biaruuu.kiro.ui.components.TitleCardArt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Artwork of the top shows, loaded before the story starts. Any of it can be missing.
 * [posters] are plain art for full screens, [logos] the title artwork, [cards] a poster with its logo on it.
 */
internal class WrappedArt(
    val posters: List<Bitmap?>, val logos: List<Bitmap?>, val cards: List<Bitmap?>,
    val avatar: Bitmap?, val banner: Bitmap?,
) {
    companion object {
        suspend fun load(c: Context, d: Wrapped.Data): WrappedArt = coroutineScope {
            val loaded = d.shows.take(5).mapIndexed { i, show ->
                async {
                    val meta = if (show.id > 0) lookup(show.id) else null
                    val cover = show.poster.takeIf { it.isNotBlank() }
                    val plain = listOfNotNull(
                        TitleCardArt.sharper(meta?.textlessCardUrl, "original"), meta?.posterUrl, cover, meta?.cardPosterUrl,
                    ).firstOrNull()
                    // Each fills a whole page, so it is loaded from the original; a smaller copy if that fails.
                    val w = if (i == 0) 1200 else 960
                    val poster = async {
                        TitleCardArt.bitmap(c, plain, w, w * 3 / 2)
                            ?: TitleCardArt.bitmap(c, TitleCardArt.sharper(meta?.textlessCardUrl) ?: cover, w, w * 3 / 2)
                    }
                    val logo = async { TitleCardArt.logo(c, TitleCardArt.sharper(meta?.logoUrl, "original"), show.title, 1200, 600) }
                    val card = async { TitleCardArt.card(c, meta, cover ?: meta?.posterUrl, show.title, 480) }
                    Triple(poster.await(), logo.await(), card.await())
                }
            }.awaitAll()
            val (avatar, banner) = withContext(Dispatchers.Default) { saved(d.viewer.avatar) to saved(d.viewer.banner) }
            WrappedArt(loaded.map { it.first }, loaded.map { it.second }, loaded.map { it.third }, avatar, banner)
        }

        /**
         * The saved title logo from Kiro's database, or else the one TMDB has (the same lookup the details page
         * uses). Null when neither has one.
         */
        private suspend fun lookup(id: Int): TmdbMeta? {
            val saved = Catalog.metaFor(id)
            if (!saved?.logoUrl.isNullOrBlank()) return saved
            val found = try {
                withTimeoutOrNull(12_000L) { AniListRepository.tmdbMeta(AniListRepository.loadDetail(id).anime) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            return found?.takeIf { it !== TmdbMeta.EMPTY } ?: saved
        }

        /** A profile picture or banner, which are stored as Base64 text. */
        private fun saved(text: String): Bitmap? = try {
            if (text.isBlank()) null else android.util.Base64.decode(text, android.util.Base64.DEFAULT)
                .let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
        } catch (_: Exception) {
            null
        }
    }
}
