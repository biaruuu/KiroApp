package com.biaruuu.kiro.ui.wrapped

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.TmdbMeta
import kotlinx.coroutines.CancellationException
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.biaruuu.kiro.data.Catalog
import com.biaruuu.kiro.data.Wrapped
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Posters and title logos of the top shows, loaded before the story starts. Any of them can be missing. */
internal class WrappedArt(val posters: List<Bitmap?>, val logos: List<Bitmap?>, val avatar: Bitmap?, val banner: Bitmap?) {
    companion object {
        suspend fun load(c: Context, d: Wrapped.Data): WrappedArt = coroutineScope {
            val loaded = d.shows.take(5).mapIndexed { i, show ->
                async {
                    val meta = if (show.id > 0) lookup(show.id) else null
                    // The first show fills whole screens, so it gets the sharper picture.
                    val url = listOfNotNull(
                        meta?.posterUrl.takeIf { i == 0 }, meta?.textlessCardUrl, show.poster.takeIf { it.isNotBlank() },
                        meta?.cardPosterUrl, meta?.posterUrl,
                    ).firstOrNull()
                    val poster = async { bitmap(c, url, if (i == 0) 900 else 360, if (i == 0) 1350 else 540) }
                    val logo = async {
                        // One retry, then the title lettered in Kiro's font, so every show has title artwork.
                        val art = bitmap(c, meta?.logoUrl, 720, 360) ?: bitmap(c, meta?.logoUrl, 720, 360)
                        withContext(Dispatchers.Default) { art?.let { tidy(it) } ?: lettered(c, show.title) }
                    }
                    poster.await() to logo.await()
                }
            }.awaitAll()
            val (avatar, banner) = withContext(Dispatchers.Default) { saved(d.viewer.avatar) to saved(d.viewer.banner) }
            WrappedArt(loaded.map { it.first }, loaded.map { it.second }, avatar, banner)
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

        /** A title drawn as artwork, for the few shows no source has a logo for. */
        private fun lettered(c: Context, title: String): Bitmap? {
            if (title.isBlank()) return null
            val face = try {
                ResourcesCompat.getFont(c, R.font.crunchyroll_atyp_bold)
            } catch (_: Exception) {
                null
            } ?: Typeface.DEFAULT_BOLD
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = face
                textSize = 96f
                color = Color.WHITE
                setShadowLayer(10f, 0f, 6f, 0xFF1D4F9E.toInt())
            }
            val layout = StaticLayout.Builder.obtain(title, 0, title.length, paint, 720)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(3)
                .setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0f, 0.95f).build()
            val out = Bitmap.createBitmap(720, layout.height + 16, Bitmap.Config.ARGB_8888)
            layout.draw(Canvas(out))
            return tidy(out, whiten = false)
        }

        /** A profile picture or banner, which are stored as Base64 text. */
        private fun saved(text: String): Bitmap? = try {
            if (text.isBlank()) null else android.util.Base64.decode(text, android.util.Base64.DEFAULT)
                .let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
        } catch (_: Exception) {
            null
        }

        private suspend fun bitmap(c: Context, url: String?, w: Int, h: Int): Bitmap? {
            if (url.isNullOrBlank()) return null
            val request = ImageRequest.Builder(c).data(url).allowHardware(false).size(w, h).build()
            val result = withTimeoutOrNull(8_000L) { c.imageLoader.execute(request) } as? SuccessResult ?: return null
            return (result.drawable as? BitmapDrawable)?.bitmap
        }

        /** Cuts the empty border off a logo, and turns a nearly black one white so it shows on the dark cards. */
        private fun tidy(source: Bitmap, whiten: Boolean = true): Bitmap {
            val w = source.width
            val h = source.height
            val pixels = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)
            var left = w
            var top = h
            var right = -1
            var bottom = -1
            var light = 0L
            var solid = 0L
            for (y in 0 until h) for (x in 0 until w) {
                val p = pixels[y * w + x]
                if (Color.alpha(p) < 24) continue
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
                light += maxOf(Color.red(p), Color.green(p), Color.blue(p))
                solid++
            }
            if (solid == 0L) return source
            if (whiten && light / solid < 60) {
                for (i in pixels.indices) pixels[i] = (pixels[i] and 0xFF000000.toInt()) or 0x00FFFFFF
                val white = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
                return Bitmap.createBitmap(white, left, top, right - left + 1, bottom - top + 1)
            }
            return Bitmap.createBitmap(source, left, top, right - left + 1, bottom - top + 1)
        }
    }
}
