package com.biaruuu.kiro.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.TmdbMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Poster cards with the title's logo artwork on them, used by the sign-in wall and Kiro Wrapped. */
internal object TitleCardArt {
    /** A sharper size of a TMDB picture that was saved at 500 pixels wide. */
    fun sharper(url: String?, size: String = "w780"): String? = url?.replace("/t/p/w500/", "/t/p/$size/")

    suspend fun bitmap(c: Context, url: String?, w: Int, h: Int): Bitmap? {
        if (url.isNullOrBlank()) return null
        val request = ImageRequest.Builder(c).data(url).allowHardware(false).size(w, h).build()
        val result = withTimeoutOrNull(10_000L) { c.imageLoader.execute(request) } as? SuccessResult ?: return null
        return (result.drawable as? BitmapDrawable)?.bitmap
    }

    /** The title artwork: the logo, or the title lettered in Kiro's font when there is no logo. */
    suspend fun logo(c: Context, url: String?, title: String, w: Int = 720, h: Int = 360): Bitmap? {
        // One retry before giving up on the logo.
        val art = bitmap(c, url, w, h) ?: bitmap(c, url, w, h)
        return withContext(Dispatchers.Default) { art?.let { tidy(it) } ?: lettered(c, title) }
    }

    /**
     * One [width] x 1.5 [width] poster card. Art without a title gets the logo over its lower part; a poster that
     * already has the title drawn in (TMDB's English one) is used as it is, so no title appears twice.
     */
    suspend fun card(c: Context, meta: TmdbMeta?, cover: String?, title: String, width: Int): Bitmap? {
        val height = width * 3 / 2
        val textless = meta?.textlessCardUrl
        val hasLogo = !meta?.logoUrl.isNullOrBlank()
        val titled = meta?.cardPosterUrl?.takeIf { textless.isNullOrBlank() || !hasLogo }
        val art = bitmap(c, sharper(titled ?: textless ?: cover), width, height) ?: bitmap(c, cover, width, height) ?: return null
        val name = if (titled != null) null else logo(c, meta?.logoUrl, title)
        return withContext(Dispatchers.Default) { compose(art, name, width, height) }
    }

    private fun compose(art: Bitmap, logo: Bitmap?, width: Int, height: Int): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val scale = maxOf(width.toFloat() / art.width, height.toFloat() / art.height)
        val w = art.width * scale
        val h = art.height * scale
        canvas.drawBitmap(art, null, RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f), paint)
        if (logo == null) return out
        paint.shader = LinearGradient(0f, height * 0.52f, 0f, height.toFloat(), 0, 0xE6000000.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, height * 0.52f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.color = Color.WHITE
        val fit = minOf(width * 0.86f / logo.width, height * 0.26f / logo.height)
        val lw = logo.width * fit
        val lh = logo.height * fit
        val bottom = height * 0.95f
        canvas.drawBitmap(logo, null, RectF((width - lw) / 2f, bottom - lh, (width + lw) / 2f, bottom), paint)
        return out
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

    /** Cuts the empty border off a logo, and turns a nearly black one white so it shows on dark art. */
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
