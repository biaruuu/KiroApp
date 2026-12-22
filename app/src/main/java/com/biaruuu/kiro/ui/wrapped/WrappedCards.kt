package com.biaruuu.kiro.ui.wrapped

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Wrapped
import java.text.NumberFormat
import kotlin.math.roundToInt

/**
 * Draws the story cards. What is on screen and what gets shared are the same picture, so they can't differ.
 * Everything is laid out on the 360 x 640 grid of the Figma design and drawn three times as large (1080 x 1920).
 */
internal object WrappedCards {
    enum class Card { EMPTY, INTRO, MINUTES, SHOWS, GENRES, STREAK, SUMMARY }

    private const val SCALE = 3f
    private const val BLUE = 0xFF3D8BFF.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val MUTED = 0xFF9A9AA2.toInt()
    private const val PANEL = 0xFF141519.toInt()
    private const val TRACK = 0xFF1C1D22.toInt()

    fun cards(d: Wrapped.Data): List<Card> = if (d.isEmpty) listOf(Card.EMPTY) else listOfNotNull(
        Card.INTRO, Card.MINUTES,
        Card.SHOWS.takeIf { d.shows.isNotEmpty() },
        Card.GENRES.takeIf { d.summary.genres.isNotEmpty() },
        Card.STREAK, Card.SUMMARY,
    )

    suspend fun posters(c: Context, d: Wrapped.Data): List<Bitmap?> = d.shows.map { show ->
        if (show.poster.isBlank()) return@map null
        val request = ImageRequest.Builder(c).data(show.poster).allowHardware(false).size(192, 272).build()
        val result = c.imageLoader.execute(request) as? SuccessResult ?: return@map null
        (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
    }

    fun draw(c: Context, card: Card, d: Wrapped.Data, posters: List<Bitmap?>): Bitmap {
        val bitmap = Bitmap.createBitmap((360 * SCALE).toInt(), (640 * SCALE).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(SCALE, SCALE)
        canvas.drawColor(0xFF000000.toInt())
        Painter(c, canvas).apply {
            ring(360f, 40f, 300f, 0.35f)
            ring(360f, 40f, 190f, 0.6f)
            ring(0f, 640f, 260f, 0.2f)
            label("KIRO WRAPPED ${d.year}", 24f, 36f, BLUE)
            when (card) {
                Card.EMPTY -> {
                    title("Not enough\nyet", 52f, 24f, 250f)
                    text("Watch some anime and your ${d.year} Wrapped will fill up.", 16f, 24f, 400f, MUTED)
                }
                Card.INTRO -> {
                    title("Your year\nin anime", 52f, 24f, 250f)
                    text("Everything you watched in ${d.year}, in one story.", 16f, 24f, 400f, MUTED)
                }
                Card.MINUTES -> {
                    val s = d.summary
                    text("You watched", 18f, 24f, 210f, WHITE)
                    title(number(s.minutes), 96f, 24f, 238f, BLUE)
                    title("minutes of anime", 24f, 24f, 366f)
                    text("That's ${number(s.minutes / 60)} hours across ${count(s.activeDays, "day")}.", 15f, 24f, 408f, MUTED)
                }
                Card.SHOWS -> {
                    title("Your top anime", 30f, 24f, 96f)
                    d.shows.take(5).forEachIndexed { i, show ->
                        val y = 164f + i * 84f
                        title("${i + 1}", 26f, 24f, y + 16f, if (i == 0) BLUE else MUTED)
                        poster(posters.getOrNull(i), 60f, y, 48f, 68f)
                        title(show.title, 16f, 120f, y + 12f, width = 216f)
                        text(show.detail, 13f, 120f, y + 38f, MUTED, 216f)
                    }
                }
                Card.GENRES -> {
                    title("Your top genres", 30f, 24f, 96f)
                    val top = d.summary.genres.firstOrNull()?.share ?: 1f
                    d.summary.genres.forEachIndexed { i, g ->
                        val y = 180f + i * 76f
                        title(g.name, 18f, 24f, y, width = 250f)
                        text("${(g.share * 100).roundToInt()}%", 14f, 336f, y + 3f, MUTED, right = true)
                        box(24f, y + 32f, 312f, 10f, TRACK, 5f)
                        box(24f, y + 32f, (312f * g.share / top.coerceAtLeast(0.01f)).coerceAtLeast(10f), 10f, BLUE, 5f)
                    }
                }
                Card.STREAK -> {
                    val s = d.summary
                    text("Your longest streak", 18f, 24f, 190f, WHITE)
                    title(number(s.bestStreak), 96f, 24f, 218f, BLUE)
                    title(if (s.bestStreak == 1) "day in a row" else "days in a row", 24f, 24f, 346f)
                    if (s.busiestMonth.isNotEmpty()) {
                        text("Your busiest month", 15f, 24f, 420f, MUTED)
                        title(s.busiestMonth, 34f, 24f, 444f)
                    }
                }
                Card.SUMMARY -> {
                    title("My ${d.year}", 40f, 24f, 90f)
                    title(d.persona, 18f, 24f, 142f, BLUE)
                    listOf(
                        number(d.summary.minutes) to "minutes",
                        number(d.summary.episodes) to "episodes",
                        number(d.completed) to "series finished",
                        number(d.summary.bestStreak) to "day best streak",
                    ).forEachIndexed { i, (value, name) ->
                        val x = 24f + (i % 2) * 160f
                        val y = 196f + (i / 2) * 104f
                        box(x, y, 152f, 92f, PANEL, 14f)
                        title(value, 32f, x + 14f, y + 14f, width = 124f)
                        text(name, 12f, x + 14f, y + 60f, MUTED, 124f)
                    }
                    if (d.shows.isNotEmpty()) text("Top anime", 12f, 24f, 420f, MUTED)
                    d.shows.take(3).forEachIndexed { i, show -> text("${i + 1}  ${show.title}", 16f, 24f, 446f + i * 30f, WHITE, oneLine = true) }
                }
            }
            title("Kiro", 18f, 24f, 600f, BLUE)
        }
        return bitmap
    }

    private fun number(n: Int): String = NumberFormat.getIntegerInstance().format(n)
    private fun count(n: Int, word: String) = "${number(n)} $word${if (n == 1) "" else "s"}"

    private class Painter(context: Context, val canvas: Canvas) {
        private val bold: Typeface = font(context, R.font.crunchyroll_atyp_bold, Typeface.DEFAULT_BOLD)
        private val body: Typeface = font(context, R.font.dm_sans, Typeface.DEFAULT)

        private fun font(c: Context, id: Int, fallback: Typeface) = try {
            ResourcesCompat.getFont(c, id) ?: fallback
        } catch (_: Exception) {
            fallback
        }

        fun ring(cx: Float, cy: Float, size: Float, alpha: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 28f
                color = BLUE
                this.alpha = (alpha * 255).toInt()
            }
            canvas.drawCircle(cx, cy, size / 2f - 14f, p)
        }

        fun box(x: Float, y: Float, w: Float, h: Float, color: Int, radius: Float) {
            canvas.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        }

        fun label(value: String, x: Float, top: Float, color: Int) {
            val p = paint(bold, 11f, color).apply { letterSpacing = 0.18f }
            canvas.drawText(value, x, top - p.ascent(), p)
        }

        /** Headline text; shrinks to stay inside [width]. */
        fun title(value: String, size: Float, x: Float, top: Float, color: Int = WHITE, width: Float = 312f) {
            val p = paint(bold, size, color)
            var y = top - p.ascent()
            value.split('\n').forEach { line ->
                p.textSize = size
                while (size >= 24f && p.textSize > 20f && p.measureText(line) > width) p.textSize -= 2f
                canvas.drawText(TextUtils.ellipsize(line, p, width, TextUtils.TruncateAt.END).toString(), x, y, p)
                y += size * 1.12f
            }
        }

        /** Body text, wrapped onto as many lines as it needs. With [right], [x] is the right edge. */
        fun text(value: String, size: Float, x: Float, top: Float, color: Int, width: Float = 312f, right: Boolean = false, oneLine: Boolean = false) {
            val p = paint(body, size, color)
            if (right) {
                canvas.drawText(value, x - p.measureText(value), top - p.ascent(), p)
                return
            }
            // Single-line slots (narrower than the page) are cut with "…"; full-width text wraps.
            if (oneLine || width < 312f) {
                canvas.drawText(TextUtils.ellipsize(value, p, width, TextUtils.TruncateAt.END).toString(), x, top - p.ascent(), p)
                return
            }
            var y = top - p.ascent()
            var rest = value
            while (rest.isNotEmpty()) {
                var n = p.breakText(rest, true, width, null)
                if (n < rest.length) rest.lastIndexOf(' ', n).takeIf { it > 0 }?.let { n = it }
                canvas.drawText(rest.substring(0, n).trim(), x, y, p)
                rest = rest.substring(n).trim()
                y += size * 1.45f
            }
        }

        fun poster(image: Bitmap?, x: Float, y: Float, w: Float, h: Float) {
            box(x, y, w, h, TRACK, 8f)
            if (image == null) return
            val scale = maxOf(w / image.width, h / image.height)
            val shader = android.graphics.BitmapShader(image, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
            shader.setLocalMatrix(android.graphics.Matrix().apply {
                setScale(scale, scale)
                postTranslate(x + (w - image.width * scale) / 2f, y + (h - image.height * scale) / 2f)
            })
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
            canvas.drawRoundRect(RectF(x, y, x + w, y + h), 8f, 8f, p)
        }

        private fun paint(face: Typeface, size: Float, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face
            textSize = size
            this.color = color
        }
    }
}
