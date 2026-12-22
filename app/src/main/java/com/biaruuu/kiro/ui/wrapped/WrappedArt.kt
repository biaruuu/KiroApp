package com.biaruuu.kiro.ui.wrapped

import android.content.Context
import android.graphics.Bitmap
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
                    val meta = if (show.id > 0) Catalog.metaFor(show.id) else null
                    // The first show fills whole screens, so it gets the sharper picture.
                    val url = listOfNotNull(
                        meta?.posterUrl.takeIf { i == 0 }, meta?.textlessCardUrl, show.poster.takeIf { it.isNotBlank() },
                        meta?.cardPosterUrl, meta?.posterUrl,
                    ).firstOrNull()
                    val poster = async { bitmap(c, url, if (i == 0) 900 else 360, if (i == 0) 1350 else 540) }
                    val logo = async { bitmap(c, meta?.logoUrl, 720, 360)?.let { withContext(Dispatchers.Default) { tidy(it) } } }
                    poster.await() to logo.await()
                }
            }.awaitAll()
            val (avatar, banner) = withContext(Dispatchers.Default) { saved(d.viewer.avatar) to saved(d.viewer.banner) }
            WrappedArt(loaded.map { it.first }, loaded.map { it.second }, avatar, banner)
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
        private fun tidy(source: Bitmap): Bitmap {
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
            if (light / solid < 60) {
                for (i in pixels.indices) pixels[i] = (pixels[i] and 0xFF000000.toInt()) or 0x00FFFFFF
                val white = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
                return Bitmap.createBitmap(white, left, top, right - left + 1, bottom - top + 1)
            }
            return Bitmap.createBitmap(source, left, top, right - left + 1, bottom - top + 1)
        }
    }
}
