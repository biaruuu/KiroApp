package com.biaruuu.kiro.ui.wrapped

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Wrapped
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val BLUE = 0xFF3D8BFF.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()
private const val MUTED = 0xFFB4B4BE.toInt()
private const val PANEL = 0xD9141519.toInt()
private const val TRACK = 0xFF23242B.toInt()

/** A kind of page and how long its animation and slow zoom run, in seconds. */
internal enum class Card(val seconds: Float) {
    EMPTY(8f), INTRO(7.5f), PROFILE(6f), MINUTES(7f), SPENT(7f), MONTHS(7f), HABITS(7f), ANIME(8f),
    NUMBER_ONE(8f), SHOWS(8f), GENRES(7f), STREAK(6.5f), SUMMARY(9f);

    /** Sounds and when they play, in seconds from the moment the page is reached. */
    fun cues(d: Wrapped.Data): List<Pair<Float, Sfx>> = when (this) {
        EMPTY -> listOf(0f to Sfx.WHOOSH)
        INTRO -> listOf(0.05f to Sfx.RISER, 1.4f to Sfx.IMPACT, 2.3f to Sfx.WHOOSH) +
            (0..3).map { 3.0f + it * 0.18f to Sfx.TICK } + (3.75f to Sfx.SPARKLE)
        PROFILE -> listOf(0f to Sfx.WHOOSH, 0.7f to Sfx.POP, 1.3f to Sfx.SPARKLE)
        MINUTES -> listOf(0f to Sfx.WHOOSH) + (0..17).map { 0.7f + it * 0.1f to Sfx.TICK } + (2.55f to Sfx.IMPACT)
        SPENT -> listOf(0f to Sfx.WHOOSH) + (0..5).map { 0.6f + it * 0.25f to Sfx.POP }
        MONTHS -> listOf(0f to Sfx.WHOOSH) + (0..11).map { 0.6f + it * 0.09f to Sfx.TICK } + (2.0f to Sfx.SPARKLE)
        HABITS -> listOf(0f to Sfx.WHOOSH) + (0..6).map { 0.6f + it * 0.1f to Sfx.TICK } + (1.9f to Sfx.POP)
        ANIME -> listOf(0f to Sfx.WHOOSH, 0.9f to Sfx.IMPACT, 1.5f to Sfx.SPARKLE)
        NUMBER_ONE -> listOf(0f to Sfx.WHOOSH, 0.35f to Sfx.RISER, 1.75f to Sfx.IMPACT, 2.3f to Sfx.SPARKLE)
        SHOWS -> listOf(0f to Sfx.WHOOSH) + d.shows.take(5).indices.map { 0.6f + it * 0.45f to Sfx.POP }
        GENRES -> listOf(0f to Sfx.WHOOSH) + d.summary.genres.indices.map { 0.6f + it * 0.3f to Sfx.POP }
        STREAK -> listOf(0f to Sfx.WHOOSH) + (0..9).map { 0.6f + it * 0.12f to Sfx.TICK } + (1.85f to Sfx.IMPACT)
        SUMMARY -> listOf(0f to Sfx.WHOOSH) + (0..3).map { 0.7f + it * 0.2f to Sfx.POP } + (1.7f to Sfx.SPARKLE)
    }

    companion object {
        /** A time by which every animation on every page has finished. Used for the shared picture. */
        const val SETTLED = 30f
    }
}

/** One page of the feed. [rank] is the show's place (0 is number one) on [Card.ANIME] pages. */
internal class Page(val card: Card, val rank: Int = 0) {
    companion object {
        fun of(d: Wrapped.Data): List<Page> {
            if (d.isEmpty) return listOf(Page(Card.EMPTY))
            val pages = mutableListOf(Page(Card.INTRO), Page(Card.PROFILE), Page(Card.MINUTES), Page(Card.SPENT))
            if (d.summary.seconds > 0) {
                pages += Page(Card.MONTHS)
                pages += Page(Card.HABITS)
            }
            if (d.summary.genres.isNotEmpty()) pages += Page(Card.GENRES)
            // Count down from the fifth show to the second, then the big reveal.
            for (rank in minOf(d.shows.size, 5) - 1 downTo 1) pages += Page(Card.ANIME, rank)
            if (d.shows.isNotEmpty()) pages += Page(Card.NUMBER_ONE)
            if (d.shows.size > 1) pages += Page(Card.SHOWS)
            pages += Page(Card.STREAK)
            pages += Page(Card.SUMMARY)
            return pages
        }
    }
}

/**
 * Draws one moment of the story. The screen calls it every frame; sharing calls it once with everything finished.
 * Content sits on the 360 x 640 grid of the Figma design, fitted into the space given; the background and effects
 * always fill the whole picture, so no screen shape gets black bars.
 */
internal class WrappedPainter(context: Context, private val d: Wrapped.Data, private val art: WrappedArt) {
    private val mark = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_kiro_mark)?.mutate()
    private val bold: Typeface = font(context, R.font.crunchyroll_atyp_bold, Typeface.DEFAULT_BOLD)
    private val body: Typeface = font(context, R.font.dm_sans, Typeface.DEFAULT)
    private lateinit var canvas: Canvas
    private var t = 0f
    private var still = false
    private var rank = 0

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val image = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    private fun font(c: Context, id: Int, fallback: Typeface) = try {
        ResourcesCompat.getFont(c, id) ?: fallback
    } catch (_: Exception) {
        fallback
    }

    /** [top] and [bottom] are the parts of the picture covered by buttons, in pixels. */
    fun draw(target: Canvas, width: Float, height: Float, page: Page, time: Float, top: Float = 0f, bottom: Float = 0f, forShare: Boolean = false) {
        val card = page.card
        rank = page.rank
        canvas = target
        still = forShare
        t = if (forShare) Card.SETTLED else time
        canvas.drawColor(0xFF000000.toInt())
        background(card, width, height)
        particles(width, height, if (card == Card.SUMMARY) 26 else 40)

        val scale = minOf(width / 360f, (height - top - bottom) / 640f)
        canvas.save()
        canvas.translate((width - 360f * scale) / 2f, top + (height - top - bottom - 640f * scale) / 2f)
        canvas.scale(scale, scale)
        // A short shake when something slams in.
        val hit = when (card) {
            Card.INTRO -> 1.4f
            Card.MINUTES -> 2.55f
            Card.NUMBER_ONE -> 1.75f
            Card.STREAK -> 1.85f
            Card.ANIME -> 0.9f
            else -> -1f
        }
        if (!still && hit >= 0f && t in hit..(hit + 0.35f)) {
            val power = (1f - (t - hit) / 0.35f) * 7f
            canvas.translate(sin(t * 90f) * power, cos(t * 70f) * power)
        }
        if (!still && hit >= 0f) shockwave(180f, if (card == Card.NUMBER_ONE || card == Card.ANIME) 450f else 250f, t - hit)
        content(card)
        canvas.restore()

        if (!still) {
            if (card == Card.INTRO && t < 2.4f) speedLines(width, height, (1f - (t - 1.4f).coerceAtLeast(0f)))
            if (card == Card.NUMBER_ONE && t in 0.35f..2.4f) speedLines(width, height, if (t < 1.75f) (t - 0.35f) / 1.4f else 1f - (t - 1.75f) / 0.65f)
            if (hit >= 0f && t in hit..(hit + 0.3f)) flash(0.55f * (1f - (t - hit) / 0.3f))
            if (card == Card.INTRO) letterbox(width, height)
        }
        if (card == Card.SUMMARY && !still) confetti(width, height)
    }

    // ---- backgrounds and effects ---------------------------------------------------------------------------

    private fun background(card: Card, w: Float, h: Float) {
        if (card == Card.ANIME) {
            animeArt(w, h)
            return
        }
        val picture = when (card) {
            Card.NUMBER_ONE, Card.SUMMARY -> art.posters.getOrNull(0)
            Card.MINUTES -> art.posters.getOrNull(1) ?: art.posters.getOrNull(0)
            Card.GENRES -> art.posters.getOrNull(2)
            Card.STREAK -> art.posters.getOrNull(3)
            else -> null
        }
        if (picture != null) {
            // Slow zoom and drift, like a camera moving over the artwork.
            val p = if (still) 0.5f else (t / card.seconds).coerceIn(0f, 1f)
            cover(picture, 0f, 0f, w, h, 1.06f + 0.14f * p, (p - 0.5f) * w * 0.05f)
            val strength = when (card) {
                Card.NUMBER_ONE -> intArrayOf(0x66000000, 0x22000000, 0xF5000000.toInt())
                Card.SUMMARY -> intArrayOf(0xE6000000.toInt(), 0xD9000000.toInt(), 0xF2000000.toInt())
                else -> intArrayOf(0xCC000000.toInt(), 0xB3000000.toInt(), 0xF2000000.toInt())
            }
            fill.color = WHITE
            fill.shader = LinearGradient(0f, 0f, 0f, h, strength, floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, fill)
            fill.shader = null
        } else {
            glow(w * (0.8f + 0.15f * sin(t * 0.5f)), h * (0.12f + 0.06f * cos(t * 0.4f)), w * 0.9f, 0x66)
            glow(w * (0.1f + 0.2f * cos(t * 0.35f)), h * (0.85f + 0.05f * sin(t * 0.6f)), w * 0.85f, 0x44)
        }
        if (card == Card.INTRO || card == Card.SHOWS) posterWall(w, h, if (card == Card.INTRO) 0.34f else 0.1f)
        val unit = w / 360f
        rings(w, 40f * unit, 150f * unit)
        rings(0f, h, 130f * unit)
    }

    private fun glow(x: Float, y: Float, radius: Float, alpha: Int) {
        // The paint's own transparency applies to gradients too, so reset it first.
        fill.color = WHITE
        fill.shader = RadialGradient(x, y, radius, (alpha shl 24) or (BLUE and 0x00FFFFFF), 0, Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, radius, fill)
        fill.shader = null
    }

    /** Two turning rings: a faint full one and bright arcs over it. */
    private fun rings(x: Float, y: Float, radius: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = radius * 0.16f
            color = BLUE
        }
        val grow = out(t / 1.1f)
        listOf(radius to 1f, radius * 0.62f to -1.6f).forEach { (r, speed) ->
            val size = r * (0.7f + 0.3f * grow)
            val box = RectF(x - size, y - size, x + size, y + size)
            p.alpha = 40
            canvas.drawCircle(x, y, size, p)
            p.alpha = 150
            canvas.drawArc(box, t * 22f * speed, 70f, false, p)
            canvas.drawArc(box, t * 22f * speed + 180f, 40f, false, p)
        }
    }

    /** Tilted columns of the top shows' posters, sliding past each other. */
    private fun posterWall(w: Float, h: Float, strength: Float) {
        val list = art.cards.filterNotNull()
        if (list.isEmpty()) return
        val cw = w / 2.6f
        val ch = cw * 1.5f
        val gap = cw * 0.08f
        canvas.save()
        canvas.rotate(-10f, w / 2f, h / 2f)
        val rows = (h / (ch + gap)).toInt() + 3
        for (column in 0..3) {
            val x = -cw * 0.55f + column * (cw + gap)
            val period = list.size * (ch + gap)
            val move = (t * cw * 0.22f * if (column % 2 == 0) 1f else -1f).mod(period)
            for (row in -1..rows + list.size) {
                val y = row * (ch + gap) - move
                if (y > h + ch || y + ch < -ch) continue
                val picture = list[(row + column * 2).mod(list.size)]
                rounded(picture, x, y, cw, ch, cw * 0.08f, strength * out(t / 1.6f))
            }
        }
        canvas.restore()
    }

    private fun particles(w: Float, h: Float, count: Int) {
        for (i in 0 until count) {
            val a = noise(i, 1)
            val b = noise(i, 2)
            val x = noise(i, 3) * w + sin(t * (0.4f + a) + i) * w * 0.02f
            val y = (b * h - t * h * (0.015f + 0.05f * a)).mod(h)
            val size = w * (0.0025f + 0.006f * noise(i, 4))
            val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * (1.5f + 2f * b) + i * 2f))
            fill.color = if (i % 3 == 0) BLUE else WHITE
            fill.alpha = (twinkle * 150).toInt()
            canvas.drawCircle(x, y, size, fill)
        }
        fill.alpha = 255
    }

    /** Anime-style focus lines rushing in from the edges. */
    private fun speedLines(w: Float, h: Float, strength: Float) {
        val s = strength.coerceIn(0f, 1f)
        if (s <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        val far = maxOf(w, h)
        val frame = (t * 24f).toInt()
        val path = Path()
        for (i in 0 until 46) {
            val angle = (noise(i, frame) * 2f * PI).toFloat()
            val near = far * (0.34f + 0.2f * noise(i, frame + 7))
            val spread = 0.006f + 0.012f * noise(i, 9)
            path.moveTo(cx + cos(angle) * near, cy + sin(angle) * near)
            path.lineTo(cx + cos(angle - spread) * far, cy + sin(angle - spread) * far)
            path.lineTo(cx + cos(angle + spread) * far, cy + sin(angle + spread) * far)
            path.close()
        }
        fill.color = WHITE
        fill.alpha = (s * 140).toInt()
        canvas.drawPath(path, fill)
        fill.alpha = 255
    }

    private fun flash(alpha: Float) {
        canvas.drawColor(((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24) or 0x00FFFFFF)
    }

    /** Rings bursting outwards from where something landed. */
    private fun shockwave(x: Float, y: Float, age: Float) {
        if (age < 0f || age > 0.9f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        for (i in 0..1) {
            val q = ((age - i * 0.12f) / 0.75f).coerceIn(0f, 1f)
            if (q <= 0f || q >= 1f) continue
            p.color = if (i == 0) WHITE else BLUE
            p.alpha = ((1f - q) * 180).toInt()
            p.strokeWidth = 14f * (1f - q) + 2f
            canvas.drawCircle(x, y, 40f + 320f * out(q), p)
        }
    }

    private fun letterbox(w: Float, h: Float) {
        val size = h * 0.11f * (1f - out((t - 2.2f) / 0.6f))
        if (size <= 0f) return
        fill.color = 0xFF000000.toInt()
        canvas.drawRect(0f, 0f, w, size, fill)
        canvas.drawRect(0f, h - size, w, h, fill)
    }

    private fun confetti(w: Float, h: Float) {
        val age = t - 1.6f
        if (age < 0f || age > 6f) return
        val colors = intArrayOf(BLUE, WHITE, 0xFF8BBCFF.toInt(), 0xFF1D4F9E.toInt())
        for (i in 0 until 90) {
            val x = noise(i, 11) * w + sin(age * 3f + i) * w * 0.03f
            val y = -h * 0.35f * noise(i, 12) + age * h * (0.22f + 0.2f * noise(i, 13))
            if (y > h) continue
            val size = w * (0.010f + 0.010f * noise(i, 14))
            canvas.save()
            canvas.rotate(age * (90f + 200f * noise(i, 15)) + i * 30f, x, y)
            fill.color = colors[i % colors.size]
            canvas.drawRect(x - size / 2f, y - size, x + size / 2f, y + size, fill)
            canvas.restore()
        }
    }

    // ---- where the time went -------------------------------------------------------------------------------

    private fun spent() {
        val s = d.summary
        kinetic("Time well spent", 36f, 24f, 90f, at = 0.3f)
        val hours = s.seconds / 3600f
        listOf(
            oneDecimal(hours / 24f) to "full days",
            number(hours.roundToInt()) to "hours",
            number(if (s.activeDays > 0) s.minutes / s.activeDays else 0) to "minutes per day you watched",
            number(s.minutes / 100) to "movies' worth of time",
            number(d.showCount) to "different shows",
            number(s.episodes) to "episodes finished",
        ).forEachIndexed { i, (value, name) ->
            val x = 24f + (i % 2) * 160f
            val y = 164f + (i / 2) * 130f
            pop(0.6f + i * 0.25f, x + 76f, y + 58f) {
                box(x, y, 152f, 116f, PANEL, 18f)
                box(x + 16f, y + 14f, 28f, 4f, BLUE, 2f)
                title(value, 40f, x + 16f, y + 28f, width = 124f)
                paragraph(name, 12f, x + 16f, y + 80f, MUTED, 124f)
            }
        }
    }

    private fun months() {
        val values = d.summary.months
        val names = java.time.Month.values().map { it.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()) }
        kinetic("Your year, month by month", 32f, 24f, 100f, at = 0.3f)
        bars(values, names, 24f, 470f, 312f, 270f, 0.6f, 0.09f)
        if (d.summary.busiestMonth.isNotEmpty()) {
            enter(2.0f) { text("You watched the most in", 16f, 24f, 508f, MUTED) }
            kinetic(d.summary.busiestMonth, 40f, 24f, 532f, BLUE, at = 2.2f)
        }
    }

    private fun habits() {
        val values = d.summary.weekdays
        val names = java.time.DayOfWeek.values().map { it.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()) }
        kinetic("When you watch", 36f, 24f, 90f, at = 0.3f)
        bars(values, names, 24f, 350f, 312f, 180f, 0.6f, 0.1f)
        val best = values.indices.maxByOrNull { values[it] } ?: 0
        enter(1.6f) {
            val day = java.time.DayOfWeek.of(best + 1).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
            text("${day}s are your anime day", 17f, 24f, 384f, WHITE)
        }
        if (d.summary.biggestSeconds <= 0) return
        pop(1.9f, 180f, 500f) {
            box(24f, 436f, 312f, 132f, PANEL, 18f)
            text("Your biggest day", 13f, 44f, 452f, MUTED)
            val date = java.time.LocalDate.ofEpochDay(d.summary.biggestDay)
                .format(java.time.format.DateTimeFormatter.ofPattern("MMMM d", java.util.Locale.getDefault()))
            title(date, 34f, 44f, 474f, width = 272f)
            val minutes = d.summary.biggestSeconds / 60
            title(if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min", 24f, 44f, 522f, BLUE, 272f)
        }
    }

    /** Bars that grow one after another, the tallest one in blue. */
    private fun bars(values: IntArray, names: List<String>, x: Float, base: Float, width: Float, height: Float, at: Float, stagger: Float) {
        val top = maxOf(1, values.maxOrNull() ?: 1)
        val slot = width / values.size
        values.forEachIndexed { i, value ->
            val grow = out((t - at - i * stagger) / 0.7f)
            val tall = maxOf(4f, height * value / top * grow)
            box(x + i * slot + slot * 0.18f, base - tall, slot * 0.64f, tall, if (value == top) BLUE else 0x66FFFFFF, slot * 0.2f)
            val p = paint(body, 12f, if (value == top) WHITE else MUTED)
            canvas.drawText(names[i], x + i * slot + (slot - p.measureText(names[i])) / 2f, base + 18f, p)
        }
    }

    private fun oneDecimal(value: Float): String = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(value)

    // ---- one page per top show -----------------------------------------------------------------------------

    /** The show's artwork over the whole page, revealed a different way for each place, then slowly zooming. */
    private fun animeArt(w: Float, h: Float) {
        val picture = art.posters.getOrNull(rank)
        if (picture == null) {
            glow(w * 0.5f, h * 0.35f, w, 0x88)
            return
        }
        val p = if (still) 1f else out(t / 0.9f)
        val zoom = 1.05f + 0.12f * (if (still) 0.5f else (t / Card.ANIME.seconds).coerceIn(0f, 1f))
        val drift = (if (rank % 2 == 0) 1f else -1f) * w * 0.02f
        // A dim copy underneath, so the page isn't black while it is being scrolled into view.
        if (p < 1f) {
            image.alpha = 70
            cover(picture, 0f, 0f, w, h, zoom, drift)
            image.alpha = 255
        }
        when {
            p >= 1f -> cover(picture, 0f, 0f, w, h, zoom, drift)
            // Vertical slats sliding in from above and below.
            rank % 4 == 0 -> for (i in 0 until 6) {
                canvas.save()
                canvas.clipRect(i * w / 6f, 0f, (i + 1) * w / 6f + 1f, h)
                canvas.translate(0f, (if (i % 2 == 0) -h else h) * (1f - p))
                cover(picture, 0f, 0f, w, h, zoom, drift)
                canvas.restore()
            }
            // A glitch: strips jumping sideways until they line up.
            rank % 4 == 2 -> for (i in 0 until 14) {
                canvas.save()
                canvas.clipRect(0f, i * h / 14f, w, (i + 1) * h / 14f + 1f)
                canvas.translate((noise(i, (t * 20f).toInt()) - 0.5f) * w * (1f - p) * 1.6f, 0f)
                cover(picture, 0f, 0f, w, h, zoom, drift)
                canvas.restore()
            }
            // A circle opening, or a slanted sweep.
            else -> {
                val path = Path()
                if (rank % 4 == 1) {
                    path.addCircle(w / 2f, h / 2f, kotlin.math.hypot(w, h) / 2f * p, Path.Direction.CW)
                } else {
                    val edge = (w + h * 0.3f) * p
                    path.moveTo(0f, 0f)
                    path.lineTo(edge, 0f)
                    path.lineTo(edge - h * 0.3f, h)
                    path.lineTo(0f, h)
                    path.close()
                }
                canvas.save()
                canvas.clipPath(path)
                cover(picture, 0f, 0f, w, h, zoom, drift)
                canvas.restore()
            }
        }
        fill.color = WHITE
        fill.shader = LinearGradient(
            0f, 0f, 0f, h, intArrayOf(0x8C000000.toInt(), 0x00000000, 0x00000000, 0xF2000000.toInt()),
            floatArrayOf(0f, 0.22f, 0.45f, 0.88f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, fill)
        fill.shader = null
    }

    private fun anime() {
        val show = d.shows.getOrNull(rank) ?: return
        // The place slides in from the side.
        enter(0.5f, fromX = -140f) {
            title("#${rank + 1}", 72f, 24f, 340f, BLUE)
        }
        val p = if (still) 1f else ((t - 0.9f) / 0.45f).coerceIn(0f, 1f)
        if (p > 0f) {
            canvas.save()
            val size = 1f + 1.4f * (1f - out(p))
            // Each place lands its own way: straight, tilted or spinning in.
            canvas.rotate(when (rank % 3) { 0 -> 0f; 1 -> -14f; else -> 14f } * (1f - out(p)), 180f, 480f)
            canvas.scale(size, size, 180f, 480f)
            val logo = art.logos.getOrNull(rank)
            if (logo != null) {
                fit(logo, 24f, 424f, 312f, 112f, center = true)
            } else {
                wrappedCentred(show.title, 36f, 440f)
            }
            canvas.restore()
        }
        pop(1.5f, 180f, 564f) {
            box(90f, 546f, 180f, 36f, BLUE, 18f)
            centred(show.detail, 16f, 554f, WHITE)
            shine(90f, 546f, 180f, 36f, t - 2.1f)
        }
    }

    // ---- the cards -----------------------------------------------------------------------------------------

    private fun content(card: Card) {
        if (card != Card.INTRO && card != Card.PROFILE && card != Card.SUMMARY) {
            enter(0.2f) {
                avatar(42f, 42f, 18f)
                title(d.viewer.name, 16f, 70f, 24f, width = 260f)
                label("KIRO WRAPPED ${d.year}", 70f, 47f, BLUE)
            }
        }
        when (card) {
            Card.EMPTY -> {
                enter(0.3f) { title("Not enough", 52f, 24f, 250f); title("yet", 52f, 24f, 308f) }
                enter(0.6f) { wrapped("Watch some anime and your ${d.year} Wrapped will fill up.", 16f, 24f, 400f, MUTED) }
            }
            Card.INTRO -> intro()
            Card.PROFILE -> profile()
            Card.SPENT -> spent()
            Card.MONTHS -> months()
            Card.HABITS -> habits()
            Card.ANIME -> anime()
            Card.MINUTES -> {
                val s = d.summary
                val counted = (s.minutes * out((t - 0.7f) / 1.85f)).roundToInt()
                kinetic("You watched", 28f, 24f, 196f, at = 0.35f)
                pop(0.6f, 24f, 290f) { title(number(counted), 96f, 24f, 238f, BLUE) }
                kinetic("minutes of anime", 32f, 24f, 366f, at = 2.6f)
                enter(3.1f) { wrapped("That's ${number(s.minutes / 60)} hours across ${count(s.activeDays, "day")}.", 16f, 24f, 412f, MUTED) }
            }
            Card.NUMBER_ONE -> numberOne()
            Card.SHOWS -> {
                kinetic("Your top anime", 36f, 24f, 82f, at = 0.3f)
                d.shows.take(5).forEachIndexed { i, show ->
                    val y = 142f + i * 90f
                    enter(0.6f + i * 0.45f, fromX = 80f) {
                        box(16f, y - 6f, 328f, 84f, PANEL, 14f)
                        title("${i + 1}", 28f, 28f, y + 22f, if (i == 0) BLUE else MUTED)
                        val poster = art.cards.getOrNull(i)
                        box(62f, y, 48f, 72f, TRACK, 8f)
                        if (poster != null) rounded(poster, 62f, y, 48f, 72f, 8f, 1f)
                        val logo = art.logos.getOrNull(i)
                        if (logo != null) fit(logo, 122f, y + 6f, 210f, 40f, center = false)
                        else title(show.title, 17f, 122f, y + 14f, width = 210f)
                        text(show.detail, 13f, 122f, y + 52f, MUTED, 210f)
                    }
                }
            }
            Card.GENRES -> {
                kinetic("Your top genres", 36f, 24f, 96f, at = 0.3f)
                val best = d.summary.genres.firstOrNull()?.share ?: 1f
                d.summary.genres.forEachIndexed { i, g ->
                    val y = 180f + i * 76f
                    val at = 0.6f + i * 0.3f
                    enter(at, fromX = -60f) {
                        title(g.name, 20f, 24f, y, width = 250f)
                        text("${(g.share * 100 * out((t - at) / 0.9f)).roundToInt()}%", 15f, 336f, y + 3f, MUTED, right = true)
                        box(24f, y + 32f, 312f, 12f, TRACK, 6f)
                        val length = (312f * g.share / best.coerceAtLeast(0.01f)).coerceAtLeast(12f) * out((t - at) / 0.9f)
                        if (length > 0f) box(24f, y + 32f, length, 12f, BLUE, 6f)
                    }
                }
            }
            Card.STREAK -> {
                val s = d.summary
                kinetic("Your longest streak", 28f, 24f, 178f, at = 0.3f)
                pop(0.5f, 24f, 270f) { title(number((s.bestStreak * out((t - 0.6f) / 1.2f)).roundToInt()), 112f, 24f, 214f, BLUE) }
                kinetic(if (s.bestStreak == 1) "day in a row" else "days in a row", 34f, 24f, 356f, at = 1.9f)
                if (s.busiestMonth.isNotEmpty()) {
                    enter(2.5f) { text("Your busiest month", 15f, 24f, 424f, MUTED) }
                    kinetic(s.busiestMonth, 48f, 24f, 448f, BLUE, at = 2.8f)
                }
            }
            Card.SUMMARY -> summary()
        }
        if (card != Card.INTRO) enter(0.6f) { brand(180f, 596f, 38f) }
    }

    /** The opening cutscene: the Kiro cat flies in, the name drops letter by letter, then the year rolls up. */
    private fun intro() {
        // The logo rises, spinning, and lands with the impact at 1.4 s.
        val p = if (still) 1f else ((t - 0.5f) / 0.9f).coerceIn(0f, 1f)
        if (p > 0f) {
            canvas.save()
            val size = 150f * (0.3f + 0.7f * out(p))
            val y = 165f + 420f * (1f - out(p))
            val breathe = if (still) 1f else 1f + 0.03f * sin(t * 3f)
            canvas.rotate(-200f * (1f - out(p)), 180f, y)
            canvas.scale(breathe, breathe, 180f, y)
            glow(180f, y, size, 0x88)
            logo(180f - size / 2f, y - size / 2f, size)
            canvas.restore()
        }
        kinetic("KIRO", 128f, 180f, 252f, at = 1.4f, stagger = 0.1f, centred = true)
        if (t >= 2.3f) {
            val open = out((t - 2.3f) / 0.6f)
            canvas.save()
            canvas.clipRect(180f - 180f * open, 390f, 180f + 180f * open, 460f)
            box(180f - 180f * open, 394f, 360f * open, 60f, BLUE, 0f)
            centred("WRAPPED", 52f, 396f, WHITE)
            shine(0f, 394f, 360f, 60f, t - 3.0f)
            canvas.restore()
        }
        rollingYear(180f, 468f, 68f, 3.0f)
        enter(4.0f) { centred("Your year in anime", 24f, 550f, WHITE) }
        enter(4.8f) { centred("Swipe up to continue", 14f, 592f, MUTED, body) }
    }

    /** "Hello": the profile's banner and picture with the name typed in. */
    private fun profile() {
        val top = 56f
        enter(0.2f) {
            canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(RectF(16f, top, 344f, top + 190f), 22f, 22f, Path.Direction.CW) })
            val banner = art.banner ?: art.posters.getOrNull(0)
            if (banner != null) {
                cover(banner, 16f, top, 328f, 190f, if (still) 1.08f else 1.02f + 0.16f * (t / Card.PROFILE.seconds).coerceIn(0f, 1f), 0f)
            } else {
                box(16f, top, 328f, 190f, 0xFF152842.toInt(), 0f)
                glow(90f + 180f * (0.5f + 0.5f * sin(t * 0.8f)), top + 40f, 200f, 0xAA)
            }
            shine(16f, top, 328f, 190f, t - 1.3f)
            canvas.restore()
        }
        pop(0.7f, 180f, 258f) {
            avatar(180f, 258f, 66f)
            orbit(180f, 258f, 76f)
        }
        kinetic("Hi, ${d.viewer.name}!", 40f, 180f, 354f, at = 1.2f, stagger = 0.05f, centred = true)
        enter(2.4f) { centred("Ready to look back at ${d.year}?", 20f, 420f, WHITE) }
        enter(3.0f) { centred("Your story starts now", 15f, 456f, MUTED, body) }
    }

    /** The big reveal of the most watched show: its artwork fills the screen and its title logo slams in. */
    private fun numberOne() {
        val show = d.shows.first()
        enter(0.3f) { centred("Your number one anime is…", 20f, 74f, WHITE) }
        if (t < 1.75f) {
            val beat = 1f + 0.12f * sin(t * (6f + t * 6f))
            canvas.save()
            canvas.scale(beat, beat, 180f, 320f)
            centred("?", 150f, 236f, WHITE)
            canvas.restore()
            return
        }
        val p = if (still) 1f else ((t - 1.75f) / 0.4f).coerceIn(0f, 1f)
        val size = 1f + 1.8f * (1f - out(p))
        canvas.save()
        canvas.scale(size, size, 180f, 450f)
        val logo = art.logos.getOrNull(0)
        if (logo != null) fit(logo, 30f, 380f, 300f, 140f, center = true)
        else wrappedCentred(show.title, 40f, 400f)
        canvas.restore()
        pop(2.3f, 180f, 556f) {
            box(96f, 538f, 168f, 36f, BLUE, 18f)
            centred(show.detail, 16f, 546f, WHITE)
        }
    }

    private fun summary() {
        // Banner and picture across the top, so the shared card is clearly theirs.
        enter(0.2f) {
            canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(RectF(16f, 16f, 344f, 126f), 20f, 20f, Path.Direction.CW) })
            val banner = art.banner ?: art.posters.getOrNull(0)
            if (banner != null) cover(banner, 16f, 16f, 328f, 110f, 1.05f, 0f) else box(16f, 16f, 328f, 110f, 0xFF152842.toInt(), 0f)
            box(16f, 16f, 328f, 110f, 0x40000000, 0f)
            label("KIRO WRAPPED ${d.year}", 30f, 30f, WHITE)
            shine(16f, 16f, 328f, 110f, t - 2.2f)
            canvas.restore()
        }
        pop(0.4f, 180f, 126f) {
            avatar(180f, 126f, 42f)
            orbit(180f, 126f, 50f)
        }
        kinetic(d.viewer.name, 28f, 180f, 176f, at = 0.6f, centred = true)
        enter(1.0f) { centred(d.persona, 17f, 212f, BLUE) }
        listOf(
            number(d.summary.minutes) to "minutes",
            number(d.summary.episodes) to "episodes",
            number(d.completed) to "series finished",
            number(d.summary.bestStreak) to "day best streak",
        ).forEachIndexed { i, (value, name) ->
            val x = 24f + (i % 2) * 160f
            val y = 244f + (i / 2) * 76f
            pop(1.1f + i * 0.2f, x + 76f, y + 34f) {
                box(x, y, 152f, 68f, PANEL, 14f)
                title(value, 28f, x + 14f, y + 8f, width = 124f)
                text(name, 12f, x + 14f, y + 45f, MUTED, 124f)
            }
        }
        if (d.shows.isEmpty()) return
        enter(1.9f) { text("Top anime", 13f, 24f, 404f, MUTED) }
        d.shows.take(3).forEachIndexed { i, show ->
            val x = 24f + i * 108f
            enter(2.0f + i * 0.2f) {
                box(x, 424f, 96f, 144f, TRACK, 10f)
                art.cards.getOrNull(i)?.let { rounded(it, x, 424f, 96f, 144f, 10f, 1f) }
                box(x + 6f, 430f, 24f, 24f, BLUE, 12f)
                title("${i + 1}", 14f, x + 14f, 434f)
                if (art.cards.getOrNull(i) == null) text(show.title, 11f, x + 6f, 540f, WHITE, 84f)
            }
        }
    }

    // ---- the Kiro logo, the profile picture and moving text ------------------------------------------------

    private fun logo(x: Float, y: Float, size: Float) {
        val picture = mark ?: return
        // Drawn at ten times the size and scaled back, so whole-number bounds don't blur or jitter it.
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(0.1f, 0.1f)
        picture.setBounds(0, 0, (size * 10).toInt(), (size * 10).toInt())
        picture.draw(canvas)
        canvas.restore()
    }

    /** The cat and the name side by side, centred on [cx]. */
    private fun brand(cx: Float, top: Float, size: Float) {
        val p = paint(bold, size, WHITE)
        val wide = size * 1.15f + 8f + p.measureText("Kiro")
        val left = cx - wide / 2f
        logo(left, top, size * 1.15f)
        val q = paint(bold, size, WHITE)
        canvas.drawText("Kiro", left + size * 1.15f + 8f, top + size * 0.575f - (q.ascent() + q.descent()) / 2f, q)
    }

    private fun avatar(cx: Float, cy: Float, radius: Float) {
        fill.color = WHITE
        canvas.drawCircle(cx, cy, radius + maxOf(2f, radius * 0.05f), fill)
        fill.color = 0xFF2A2A2E.toInt()
        canvas.drawCircle(cx, cy, radius, fill)
        val picture = art.avatar
        if (picture != null) {
            rounded(picture, cx - radius, cy - radius, radius * 2f, radius * 2f, radius, 1f)
        } else {
            val p = paint(bold, radius, WHITE)
            val letter = d.viewer.name.take(1).uppercase()
            canvas.drawText(letter, cx - p.measureText(letter) / 2f, cy - (p.ascent() + p.descent()) / 2f, p)
        }
    }

    /** Blue arcs and three dots circling the picture. */
    private fun orbit(cx: Float, cy: Float, radius: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 4f
            color = BLUE
        }
        val box = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(box, t * 90f, 80f, false, p)
        canvas.drawArc(box, t * 90f + 180f, 80f, false, p)
        for (i in 0..2) {
            val angle = -t * 1.6f + i * (2f * PI.toFloat() / 3f)
            fill.color = if (i == 0) WHITE else BLUE
            canvas.drawCircle(cx + cos(angle) * (radius + 8f), cy + sin(angle) * (radius + 8f), 3.5f, fill)
        }
    }

    /** A band of light passing over an area once. */
    private fun shine(x: Float, y: Float, w: Float, h: Float, age: Float) {
        if (still || age < 0f || age > 0.9f) return
        val at = x - w * 0.4f + (w * 1.8f) * (age / 0.9f)
        fill.color = WHITE
        fill.shader = LinearGradient(at - 50f, y, at + 50f, y + 30f, intArrayOf(0, 0x66FFFFFF, 0), null, Shader.TileMode.CLAMP)
        canvas.drawRect(x, y, x + w, y + h, fill)
        fill.shader = null
    }

    /** Headline whose letters jump in one after another. With [centred], [x] is the middle. */
    private fun kinetic(value: String, size: Float, x: Float, top: Float, color: Int = WHITE, at: Float, stagger: Float = 0.035f, centred: Boolean = false) {
        if (t < at) return
        val p = paint(bold, size, color)
        val room = if (centred) 336f else 312f
        while (p.textSize > 14f && p.measureText(value) > room) p.textSize -= 2f
        val baseline = top - p.ascent()
        var left = if (centred) x - p.measureText(value) / 2f else x
        var i = 0
        var n = 0
        while (i < value.length) {
            // Emoji take two chars; keep them together.
            val step = Character.charCount(value.codePointAt(i))
            val letter = value.substring(i, i + step)
            val q = ((t - at - n * stagger) / 0.4f).coerceIn(0f, 1f)
            if (q > 0f) {
                val r = q - 1f
                val bounce = 1f + 2.7f * r * r * r + 1.7f * r * r
                p.alpha = (out(q) * 255).toInt()
                canvas.drawText(letter, left, baseline + (1f - bounce) * size * 0.7f, p)
            }
            left += p.measureText(letter)
            i += step
            n++
        }
        p.alpha = 255
    }

    /** The year's digits spin like a counter and stop one by one. */
    private fun rollingYear(cx: Float, top: Float, size: Float, at: Float) {
        if (t < at) return
        val digits = d.year.toString()
        val p = paint(bold, size, BLUE)
        val cell = p.measureText("0") * 1.05f
        val left = cx - cell * digits.length / 2f
        val baseline = top - p.ascent()
        val line = size * 1.1f
        canvas.save()
        canvas.clipRect(left, top, left + cell * digits.length, top + line)
        digits.forEachIndexed { i, digit ->
            val remaining = 1f - out((t - at - i * 0.18f) / 0.8f)
            val turns = remaining * (12 + i * 4)
            val whole = turns.toInt()
            val part = turns - whole
            for (k in 0..1) {
                val shown = ((digit - '0') + whole + k).mod(10)
                val y = baseline + (k - part) * line
                canvas.drawText(shown.toString(), left + i * cell, y, p)
            }
        }
        canvas.restore()
    }

    // ---- animation and drawing helpers ---------------------------------------------------------------------

    /** Ease-out from 0 to 1. */
    private fun out(p: Float): Float {
        val q = 1f - p.coerceIn(0f, 1f)
        return 1f - q * q * q
    }

    /** Fades and slides [block] in, starting [at] seconds. */
    private inline fun enter(at: Float, fromX: Float = 0f, block: () -> Unit) {
        val p = out((t - at) / 0.5f)
        if (p <= 0f) return
        // Once it has arrived there is nothing to blend, so skip the off-screen layer.
        if (p >= 1f) {
            block()
            return
        }
        val saved = canvas.saveLayerAlpha(-60f, -60f, 420f, 700f, (p * 255).toInt())
        canvas.translate(fromX * (1f - p), if (fromX == 0f) 24f * (1f - p) else 0f)
        block()
        canvas.restoreToCount(saved)
    }

    /** Scales [block] in around a point with a small overshoot. */
    private inline fun pop(at: Float, cx: Float, cy: Float, block: () -> Unit) {
        val p = ((t - at) / 0.45f).coerceIn(0f, 1f)
        if (p <= 0f) return
        val q = p - 1f
        val size = 1f + 2.7f * q * q * q + 1.7f * q * q
        canvas.save()
        canvas.scale(size, size, cx, cy)
        block()
        canvas.restore()
    }

    private fun noise(i: Int, salt: Int): Float {
        val v = sin(i * 127.1f + salt * 311.7f) * 43758.547f
        return v - kotlin.math.floor(v)
    }

    private fun number(n: Int): String = NumberFormat.getIntegerInstance().format(n)
    private fun count(n: Int, word: String) = "${number(n)} $word${if (n == 1) "" else "s"}"

    private fun box(x: Float, y: Float, w: Float, h: Float, color: Int, radius: Float) {
        fill.color = color
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, fill)
    }

    /** Fills the area with the picture, cutting off what doesn't fit. */
    private fun cover(picture: Bitmap, x: Float, y: Float, w: Float, h: Float, zoom: Float, drift: Float) {
        val scale = maxOf(w / picture.width, h / picture.height) * zoom
        val m = Matrix().apply {
            setScale(scale, scale)
            postTranslate(x + (w - picture.width * scale) / 2f + drift, y + (h - picture.height * scale) / 2f)
        }
        canvas.drawBitmap(picture, m, image)
    }

    private fun rounded(picture: Bitmap, x: Float, y: Float, w: Float, h: Float, radius: Float, alpha: Float) {
        val scale = maxOf(w / picture.width, h / picture.height)
        val shader = android.graphics.BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(Matrix().apply {
            setScale(scale, scale)
            postTranslate(x + (w - picture.width * scale) / 2f, y + (h - picture.height * scale) / 2f)
        })
        image.shader = shader
        image.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, image)
        image.shader = null
        image.alpha = 255
    }

    /** The whole logo inside the area, with a soft shadow so it reads on bright artwork. */
    private fun fit(logo: Bitmap, x: Float, y: Float, w: Float, h: Float, center: Boolean) {
        val scale = minOf(w / logo.width, h / logo.height)
        val lw = logo.width * scale
        val lh = logo.height * scale
        val left = if (center) x + (w - lw) / 2f else x
        val top = y + (h - lh) / 2f
        image.setShadowLayer(8f, 0f, 2f, 0xCC000000.toInt())
        canvas.drawBitmap(logo, null, RectF(left, top, left + lw, top + lh), image)
        image.clearShadowLayer()
    }

    private fun paint(face: Typeface, size: Float, color: Int) = words.apply {
        typeface = face
        textSize = size
        letterSpacing = 0f
        this.color = color
    }

    private fun label(value: String, x: Float, top: Float, color: Int) {
        val p = paint(bold, 11f, color).apply { letterSpacing = 0.18f }
        canvas.drawText(value, x, top - p.ascent(), p)
    }

    /** One line of headline text; shrinks, then cuts with "…", to stay inside [width]. */
    private fun title(value: String, size: Float, x: Float, top: Float, color: Int = WHITE, width: Float = 312f) {
        val p = paint(bold, size, color)
        val baseline = top - p.ascent()
        while (size >= 24f && p.textSize > 20f && p.measureText(value) > width) p.textSize -= 2f
        canvas.drawText(TextUtils.ellipsize(value, p, width, TextUtils.TruncateAt.END).toString(), x, baseline, p)
    }

    private fun centred(value: String, size: Float, top: Float, color: Int, face: Typeface = bold) {
        val p = paint(face, size, color)
        val baseline = top - p.ascent()
        while (p.textSize > 12f && p.measureText(value) > 328f) p.textSize -= 2f
        canvas.drawText(value, 180f - p.measureText(value) / 2f, baseline, p)
    }

    private fun text(value: String, size: Float, x: Float, top: Float, color: Int, width: Float = 312f, right: Boolean = false) {
        val p = paint(body, size, color)
        val line = TextUtils.ellipsize(value, p, width, TextUtils.TruncateAt.END).toString()
        canvas.drawText(line, if (right) x - p.measureText(line) else x, top - p.ascent(), p)
    }

    private fun lines(value: String, p: TextPaint, width: Float): List<String> {
        val out = ArrayList<String>()
        var rest = value
        while (rest.isNotEmpty()) {
            var n = maxOf(1, p.breakText(rest, true, width, null))
            if (n < rest.length) rest.lastIndexOf(' ', n).takeIf { it > 0 }?.let { n = it }
            out.add(rest.substring(0, n).trim())
            rest = rest.substring(n).trim()
        }
        return out
    }

    private fun paragraph(value: String, size: Float, x: Float, top: Float, color: Int, width: Float) {
        val p = paint(body, size, color)
        lines(value, p, width).take(2).forEachIndexed { i, line -> canvas.drawText(line, x, top - p.ascent() + i * size * 1.3f, p) }
    }

    private fun wrapped(value: String, size: Float, x: Float, top: Float, color: Int) {
        val p = paint(body, size, color)
        lines(value, p, 312f).forEachIndexed { i, line -> canvas.drawText(line, x, top - p.ascent() + i * size * 1.45f, p) }
    }

    private fun wrappedCentred(value: String, size: Float, top: Float) {
        val p = paint(bold, size, WHITE)
        lines(value, p, 320f).take(3).forEachIndexed { i, line ->
            canvas.drawText(line, 180f - p.measureText(line) / 2f, top - p.ascent() + i * size * 1.1f, p)
        }
    }
}
