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

/** A card of the story and how long it plays, in seconds. */
internal enum class Card(val seconds: Float) {
    EMPTY(8f), INTRO(7f), MINUTES(7f), NUMBER_ONE(7.5f), SHOWS(8f), GENRES(7f), STREAK(6.5f), SUMMARY(9f);

    /** Sounds and when they play, in seconds from the start of the card. */
    fun cues(d: Wrapped.Data): List<Pair<Float, Sfx>> = when (this) {
        EMPTY -> listOf(0f to Sfx.WHOOSH)
        INTRO -> listOf(0.05f to Sfx.RISER, 1.4f to Sfx.IMPACT, 2.2f to Sfx.WHOOSH, 2.9f to Sfx.SPARKLE)
        MINUTES -> listOf(0f to Sfx.WHOOSH) + (0..17).map { 0.7f + it * 0.1f to Sfx.TICK } + (2.55f to Sfx.IMPACT)
        NUMBER_ONE -> listOf(0f to Sfx.WHOOSH, 0.35f to Sfx.RISER, 1.75f to Sfx.IMPACT, 2.3f to Sfx.SPARKLE)
        SHOWS -> listOf(0f to Sfx.WHOOSH) + d.shows.take(5).indices.map { 0.6f + it * 0.45f to Sfx.POP }
        GENRES -> listOf(0f to Sfx.WHOOSH) + d.summary.genres.indices.map { 0.6f + it * 0.3f to Sfx.POP }
        STREAK -> listOf(0f to Sfx.WHOOSH) + (0..9).map { 0.6f + it * 0.12f to Sfx.TICK } + (1.85f to Sfx.IMPACT)
        SUMMARY -> listOf(0f to Sfx.WHOOSH) + (0..3).map { 0.7f + it * 0.2f to Sfx.POP } + (1.7f to Sfx.SPARKLE)
    }

    companion object {
        /** A time by which every animation on every card has finished. Used for the shared picture. */
        const val SETTLED = 30f

        fun of(d: Wrapped.Data): List<Card> = if (d.isEmpty) listOf(EMPTY) else listOfNotNull(
            INTRO, MINUTES,
            NUMBER_ONE.takeIf { d.shows.isNotEmpty() },
            SHOWS.takeIf { d.shows.size > 1 },
            GENRES.takeIf { d.summary.genres.isNotEmpty() },
            STREAK, SUMMARY,
        )
    }
}

/**
 * Draws one moment of the story. The screen calls it every frame; sharing calls it once with everything finished.
 * Content sits on the 360 x 640 grid of the Figma design, fitted into the space given; the background and effects
 * always fill the whole picture, so no screen shape gets black bars.
 */
internal class WrappedPainter(context: Context, private val d: Wrapped.Data, private val art: WrappedArt) {
    private val bold: Typeface = font(context, R.font.crunchyroll_atyp_bold, Typeface.DEFAULT_BOLD)
    private val body: Typeface = font(context, R.font.dm_sans, Typeface.DEFAULT)
    private lateinit var canvas: Canvas
    private var t = 0f
    private var still = false

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val image = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    private fun font(c: Context, id: Int, fallback: Typeface) = try {
        ResourcesCompat.getFont(c, id) ?: fallback
    } catch (_: Exception) {
        fallback
    }

    /** [top] and [bottom] are the parts of the picture covered by buttons, in pixels. */
    fun draw(target: Canvas, width: Float, height: Float, card: Card, time: Float, top: Float = 0f, bottom: Float = 0f, forShare: Boolean = false) {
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
            else -> -1f
        }
        if (!still && hit >= 0f && t in hit..(hit + 0.35f)) {
            val power = (1f - (t - hit) / 0.35f) * 7f
            canvas.translate(sin(t * 90f) * power, cos(t * 70f) * power)
        }
        content(card)
        canvas.restore()

        if (!still) {
            if (card == Card.INTRO && t < 2.4f) speedLines(width, height, (1f - (t - 1.4f).coerceAtLeast(0f)))
            if (card == Card.NUMBER_ONE && t in 0.35f..2.4f) speedLines(width, height, if (t < 1.75f) (t - 0.35f) / 1.4f else 1f - (t - 1.75f) / 0.65f)
            if (hit >= 0f && t in hit..(hit + 0.3f)) flash(0.55f * (1f - (t - hit) / 0.3f))
            wipe(width, height)
            if (card == Card.INTRO) letterbox(width, height)
        }
        if (card == Card.SUMMARY && !still) confetti(width, height)
    }

    // ---- backgrounds and effects ---------------------------------------------------------------------------

    private fun background(card: Card, w: Float, h: Float) {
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
        val list = art.posters.filterNotNull()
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

    /** The cut between cards: slanted blue bands sweep off to the right. */
    private fun wipe(w: Float, h: Float) {
        if (t >= 0.55f) return
        val slant = h * 0.25f
        listOf(Triple(0.00f, 0xFF000000.toInt(), 0.42f), Triple(0.05f, BLUE, 0.46f), Triple(0.12f, 0xFF1D4F9E.toInt(), 0.43f))
            .reversed().forEach { (delay, color, length) ->
                val p = ((t - delay) / length).coerceIn(0f, 1f)
                if (p >= 1f) return@forEach
                val left = p * p * (w + slant)
                val path = Path().apply {
                    moveTo(left, 0f)
                    lineTo(w, 0f)
                    lineTo(w, h)
                    lineTo(left - slant, h)
                    close()
                }
                fill.color = color
                canvas.drawPath(path, fill)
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

    // ---- the cards -----------------------------------------------------------------------------------------

    private fun content(card: Card) {
        if (card != Card.INTRO) enter(0.2f) { label("KIRO WRAPPED ${d.year}", 24f, 36f, BLUE) }
        when (card) {
            Card.EMPTY -> {
                enter(0.3f) { title("Not enough", 52f, 24f, 250f); title("yet", 52f, 24f, 308f) }
                enter(0.6f) { wrapped("Watch some anime and your ${d.year} Wrapped will fill up.", 16f, 24f, 400f, MUTED) }
            }
            Card.INTRO -> intro()
            Card.MINUTES -> {
                val s = d.summary
                val counted = (s.minutes * out((t - 0.7f) / 1.85f)).roundToInt()
                enter(0.45f) { text("You watched", 20f, 24f, 210f, WHITE) }
                pop(0.6f, 24f, 290f) { title(number(counted), 96f, 24f, 238f, BLUE) }
                enter(2.6f) { title("minutes of anime", 28f, 24f, 366f) }
                enter(3.1f) { wrapped("That's ${number(s.minutes / 60)} hours across ${count(s.activeDays, "day")}.", 16f, 24f, 412f, MUTED) }
            }
            Card.NUMBER_ONE -> numberOne()
            Card.SHOWS -> {
                enter(0.3f) { title("Your top anime", 32f, 24f, 78f) }
                d.shows.take(5).forEachIndexed { i, show ->
                    val y = 142f + i * 90f
                    enter(0.6f + i * 0.45f, fromX = 80f) {
                        box(16f, y - 6f, 328f, 84f, PANEL, 14f)
                        title("${i + 1}", 28f, 28f, y + 22f, if (i == 0) BLUE else MUTED)
                        val poster = art.posters.getOrNull(i)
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
                enter(0.3f) { title("Your top genres", 32f, 24f, 96f) }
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
                enter(0.3f) { text("Your longest streak", 20f, 24f, 190f, WHITE) }
                pop(0.5f, 24f, 270f) { title(number((s.bestStreak * out((t - 0.6f) / 1.2f)).roundToInt()), 112f, 24f, 214f, BLUE) }
                enter(1.9f) { title(if (s.bestStreak == 1) "day in a row" else "days in a row", 28f, 24f, 356f) }
                if (s.busiestMonth.isNotEmpty()) {
                    enter(2.5f) { text("Your busiest month", 15f, 24f, 424f, MUTED) }
                    pop(2.8f, 24f, 470f) { title(s.busiestMonth, 40f, 24f, 448f) }
                }
            }
            Card.SUMMARY -> summary()
        }
        enter(0.6f) { title("Kiro", 18f, 24f, 600f, BLUE) }
    }

    /** The opening cutscene: KIRO slams in, WRAPPED opens up, then the year. */
    private fun intro() {
        if (t >= 1.4f) {
            val p = if (still) 1f else ((t - 1.4f) / 0.35f).coerceIn(0f, 1f)
            canvas.save()
            val size = 1f + 2.4f * (1f - out(p))
            canvas.scale(size, size, 180f, 250f)
            centred("KIRO", 112f, 196f, WHITE)
            canvas.restore()
        }
        if (t >= 2.2f) {
            val open = out((t - 2.2f) / 0.6f)
            canvas.save()
            canvas.clipRect(180f - 180f * open, 300f, 180f + 180f * open, 372f)
            box(180f - 180f * open, 312f, 360f * open, 50f, BLUE, 0f)
            centred("WRAPPED", 42f, 314f, WHITE)
            canvas.restore()
        }
        pop(2.9f, 180f, 420f) { centred("${d.year}", 64f, 388f, BLUE) }
        enter(3.6f) { centred("Your year in anime", 22f, 492f, WHITE) }
        enter(4.1f) { centred("Tap right to go on, hold to pause", 14f, 532f, MUTED, body) }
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
        enter(0.3f) { title("My ${d.year}", 44f, 24f, 72f) }
        enter(0.5f) { title(d.persona, 20f, 24f, 130f, BLUE) }
        listOf(
            number(d.summary.minutes) to "minutes",
            number(d.summary.episodes) to "episodes",
            number(d.completed) to "series finished",
            number(d.summary.bestStreak) to "day best streak",
        ).forEachIndexed { i, (value, name) ->
            val x = 24f + (i % 2) * 160f
            val y = 170f + (i / 2) * 100f
            pop(0.7f + i * 0.2f, x + 76f, y + 44f) {
                box(x, y, 152f, 90f, PANEL, 14f)
                title(value, 32f, x + 14f, y + 13f, width = 124f)
                text(name, 12f, x + 14f, y + 59f, MUTED, 124f)
            }
        }
        if (d.shows.isEmpty()) return
        enter(1.5f) { text("Top anime", 13f, 24f, 384f, MUTED) }
        d.shows.take(3).forEachIndexed { i, show ->
            val x = 24f + i * 108f
            enter(1.6f + i * 0.2f) {
                box(x, 406f, 96f, 144f, TRACK, 10f)
                art.posters.getOrNull(i)?.let { rounded(it, x, 406f, 96f, 144f, 10f, 1f) }
                box(x + 6f, 412f, 24f, 24f, BLUE, 12f)
                title("${i + 1}", 14f, x + 14f, 416f)
                val logo = art.logos.getOrNull(i)
                if (logo != null) fit(logo, x, 556f, 96f, 34f, center = true)
                else text(show.title, 11f, x, 560f, WHITE, 96f)
            }
        }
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
