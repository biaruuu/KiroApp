@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.style.MetricAffectingSpan
import android.text.Spanned
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.AttributeSet
import android.view.View
import androidx.media3.common.text.Cue
import androidx.media3.ui.CaptionStyleCompat

/**
 * Draws captions following Netflix's Timed Text Style Guides: white sans-serif with a soft dark shadow,
 * centred, at most 42 characters a line (see [NetflixLines]), sitting just above the bottom of the video.
 *
 * Smart mode preserves inline emphasis. Bitmap subtitles use Media3's own layout.
 */
class OutlinedCaptionView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private class Block(val fill: StaticLayout, val stroke: StaticLayout, val x: Float, val y: Float)
    private class Italic(private val face: Typeface?) : MetricAffectingSpan() {
        override fun updateMeasureState(p: TextPaint) {
            if (face != null) p.typeface = face else p.textSkewX = -.20f
        }
        override fun updateDrawState(tp: TextPaint) = updateMeasureState(tp)
    }

    internal var bitmapLayer: androidx.media3.ui.SubtitleView? = null
    private var cues: List<Cue> = emptyList()
    private var playerCues: List<Cue> = emptyList()
    private var recovering = false
    private var blocks: List<Block> = emptyList()
    private var textSizePx = 40f
    private var options: SubtitleStyle? = null
    private var controlHeight = 0f
    private var stackBottom = 0f
    private var stackTop = 0f
    private var edgeType = CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
    private var boxColor = Color.TRANSPARENT
    private var italicFace: Typeface? = null

    private val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { color = Color.WHITE }
    private val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boxRect = RectF()

    init {
        isClickable = false
        isFocusable = false
        setWillNotDraw(false)
    }

    fun setCues(newCues: List<Cue>) {
        playerCues = newCues
        if (!recovering) display(newCues)
    }

    internal fun showRecovery(recovered: List<Cue>?) {
        recovering = recovered != null
        display(recovered ?: playerCues)
    }

    private fun display(newCues: List<Cue>) {
        if (cues == newCues) return
        cues = newCues
        bitmapLayer?.setCues(cues.filter { it.bitmap != null })
        rebuild()
    }

    fun setControlHeight(px: Float) {
        if (controlHeight == px) return
        controlHeight = px
        invalidate()
    }

    fun applyKiroStyle(context: Context, style: SubtitleStyle) {
        if (style == options) return
        options = style
        strokePaint.color = SubtitleOptions.outlineColors[style.outline].second
        italicFace = SubtitleOptions.italicTypeface(context, style.font)
        edgeType = SubtitleOptions.edges[style.edge].second
        boxColor = SubtitleOptions.backgrounds[style.background].second
        val face = SubtitleOptions.typeface(context, style.font)
        val forceItalic = style.dialogue == DialogueMode.ITALIC
        fillPaint.typeface = if (forceItalic) italicFace ?: face else face
        fillPaint.textSkewX = if (forceItalic && italicFace == null) -.20f else 0f
        strokePaint.typeface = fillPaint.typeface
        strokePaint.textSkewX = fillPaint.textSkewX
        applySize()
        rebuild()
    }

    private fun applySize() {
        val style = options ?: return
        val scale = SubtitleOptions.sizes[style.size].second / 18f
        var size = height * SubtitleOptions.HEIGHT_FRACTION *
            scale * SubtitleOptions.opticalScale(style.font)
        // 42 characters must fit across the picture, which matters for tall (portrait) videos.
        if (size > 0f && width > 0) {
            fillPaint.textSize = size
            val line = fillPaint.measureText(FULL_LINE)
            if (line > width * .9f) size *= width * .9f / line
        }
        textSizePx = size
        fillPaint.textSize = size
        strokePaint.textSize = size
        strokePaint.strokeWidth = size * style.strokePercent / 100f
        if (edgeType == CaptionStyleCompat.EDGE_TYPE_OUTLINE && size > 0f) {
            strokePaint.setShadowLayer(size * .045f, size * .025f, size * .055f, Color.argb(205, 0, 0, 0))
        } else strokePaint.clearShadowLayer()
        if (edgeType == CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW) {
            // Measured on Netflix's phone preview. Android turns a radius r into a blur of 0.577r + 0.5.
            val radius = maxOf(1f, (size * .09f - .5f) / .57735f)
            fillPaint.setShadowLayer(radius, size * .16f, size * .14f, Color.argb(240, 0, 0, 0))
        } else {
            fillPaint.clearShadowLayer()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applySize()
        rebuild()
    }

    private fun anchor(anchor: Int, fallback: Float) = when (anchor) {
        Cue.ANCHOR_TYPE_START -> 0f
        Cue.ANCHOR_TYPE_MIDDLE -> 0.5f
        Cue.ANCHOR_TYPE_END -> 1f
        else -> fallback
    }

    private fun rebuild() {
        val style = options ?: return
        if (width <= 0 || height <= 0 || cues.isEmpty()) {
            blocks = emptyList()
            invalidate()
            return
        }
        val result = ArrayList<Block>()
        val margin = height * style.bottomPermille / 1000f
        val edge = height * .02f
        stackBottom = 0f
        stackTop = height.toFloat()
        // Resolve the lines as a group so a second speaker pushes the first one up.
        for (cue in cues.asReversed()) {
            val text = clean(cue.text ?: continue)
            if (text.isBlank()) continue
            // Signs and other text the file places itself keep their own lines.
            val placed = placed(cue)
            if (!placed) netflixText(text)
            val widthFraction = if (cue.size in .1f..1f) minOf(.92f, cue.size) else .92f
            val w = (width * widthFraction).toInt().coerceAtLeast(1)
            val alignment = if (cue.position != Cue.DIMEN_UNSET) cue.textAlignment ?: Layout.Alignment.ALIGN_CENTER
                else Layout.Alignment.ALIGN_CENTER
            var fill = layoutOf(text, fillPaint, w, alignment)
            // Dialogue never takes a third line: a line still too wide is set a little smaller.
            // Lines of 42 characters or fewer must not wrap either, whatever the phone's font is.
            val written = text.toString().split('\n')
            val allowed = if (written.all { it.length <= NetflixLines.MAX_CHARS }) maxOf(1, minOf(2, written.size)) else 2
            var shrink = 1f
            while (!placed && fill.lineCount > allowed && shrink > .65f) {
                shrink -= .05f
                fillPaint.textSize = textSizePx * shrink
                strokePaint.textSize = textSizePx * shrink
                fill = layoutOf(text, fillPaint, w, alignment)
            }
            val stroke = layoutOf(text, strokePaint, w, alignment)
            fillPaint.textSize = textSizePx
            strokePaint.textSize = textSizePx
            val x = if (cue.position == Cue.DIMEN_UNSET) (width - w) / 2f else
                (cue.position * width - w * anchor(cue.positionAnchor, .5f)).coerceIn(0f, (width - w).toFloat())
            val fractional = cue.lineType == Cue.LINE_TYPE_FRACTION && cue.line != Cue.DIMEN_UNSET
            val numbered = cue.lineType == Cue.LINE_TYPE_NUMBER && cue.line != Cue.DIMEN_UNSET
            val top = (fractional && cue.line < .5f) || (numbered && cue.line >= 0f)
            val low = if (top) height * .055f else edge
            val high = maxOf(low, height - margin - fill.height)
            val ideal = when {
                fractional -> cue.line * height - anchor(cue.lineAnchor, if (top) 0f else 1f) * fill.height
                numbered && top -> low + cue.line * textSizePx
                numbered -> high + (cue.line + 1f) * textSizePx
                else -> high
            }
            var y = ideal.coerceIn(low, high)
            val gap = textSizePx * .09f
            for (other in result) {
                if (x >= other.x + other.fill.width || x + w <= other.x) continue
                if (y + fill.height > other.y && y < other.y + other.fill.height) {
                    y = (if (top) other.y + other.fill.height + gap else other.y - gap - fill.height)
                        .coerceIn(edge, maxOf(edge, height - edge - fill.height))
                }
            }
            result.add(Block(fill, stroke, x, y))
            stackBottom = maxOf(stackBottom, y + fill.height)
            stackTop = minOf(stackTop, y)
        }
        blocks = result
        invalidate()
    }

    private fun clean(src: CharSequence): SpannableStringBuilder {
        val out = SpannableStringBuilder(src)
        // Decode the source's style spans first, then apply inline SSA overrides.
        // An explicit \i0 within an italic SSA style must be able to turn it off.
        val smart = options?.dialogue == DialogueMode.SMART
        val emphasis = BooleanArray(src.length)
        for (span in out.getSpans(0, out.length, Any::class.java)) {
            val start = out.getSpanStart(span)
            val end = out.getSpanEnd(span)
            when (span) {
                is StyleSpan -> {
                    out.removeSpan(span)
                    if (start >= end || start < 0) continue
                    if (smart && span.style and Typeface.ITALIC != 0) emphasis.fill(true, start, end)
                    if (span.style and Typeface.BOLD != 0) {
                        out.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                is UnderlineSpan, is android.text.style.StrikethroughSpan -> Unit
                else -> out.removeSpan(span)
            }
        }
        val markers = ITALIC_MARKER.findAll(src).toList()
        if (smart) {
            for ((index, marker) in markers.withIndex()) {
                val token = marker.value
                if (token == "\uE002" || token.equals("</i>", true)) continue
                val until = markers.getOrNull(index + 1)?.range?.first ?: src.length
                emphasis.fill(token != "\uE001" && '0' !in token, marker.range.last + 1, until)
            }
            var at = 0
            while (at < emphasis.size) {
                if (!emphasis[at]) { at++; continue }
                val start = at
                while (at < emphasis.size && emphasis[at]) at++
                out.setSpan(Italic(italicFace), start, at, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        for (marker in markers.asReversed()) out.delete(marker.range.first, marker.range.last + 1)
        var end = out.length
        while (end > 0 && out[end - 1].isWhitespace()) end--
        out.delete(end, out.length)
        var start = 0
        while (start < out.length && out[start].isWhitespace()) start++
        out.delete(0, start)
        return out
    }

    /** The style guides' text rules that can be applied to a finished caption. Styling spans are kept. */
    private fun netflixText(text: SpannableStringBuilder) {
        var at = text.indexOf("...")
        while (at >= 0) {
            text.replace(at, at + 3, "\u2026")
            at = text.indexOf("...")
        }
        val lines = text.toString().split('\n')
        val speakers = lines.count { SPEAKER.containsMatchIn(it) }
        if (speakers > 1) {
            // Two speakers: one a line, a hyphen with no space.
            for (match in SPEAKER.findAll(text.toString()).toList().asReversed()) {
                text.replace(match.range.first, match.range.last + 1, "-")
            }
            return
        }
        var i = 0
        while (i < text.length) {
            if (text[i] == '\n') text.replace(i, i + 1, " ")
            if (i > 0 && text[i] == ' ' && text[i - 1] == ' ') text.delete(i, i + 1) else i++
        }
        val split = NetflixLines.breakAt(text.toString())
        if (split >= 0) text.replace(split, split + 1, "\n")
    }

    private fun layoutOf(text: CharSequence, paint: TextPaint, width: Int, alignment: Layout.Alignment): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(alignment)
            .setLineSpacing(paint.textSize * 1.54f - (paint.descent() - paint.ascent()), 1f)
            .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED) // only for a line still too wide
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setIncludePad(false)
            .build()

    override fun onDraw(canvas: Canvas) {
        // The content frame is already fitted to the picture. Subtract any letterbox
        // below it before moving the cue stack clear of the control strip.
        val lift = (stackBottom + controlHeight - height - top).coerceIn(0f, maxOf(0f, stackTop - 1f))
        for (index in blocks.indices) {
            val b = blocks[index]
            val fill = b.fill
            canvas.save()
            canvas.translate(b.x, b.y - lift)
            if (boxColor != Color.TRANSPARENT) {
                boxPaint.color = boxColor
                val pad = textSizePx * 0.18f
                for (i in 0 until fill.lineCount) {
                    boxRect.set(
                        fill.getLineLeft(i) - pad, fill.getLineTop(i).toFloat(),
                        fill.getLineRight(i) + pad, fill.getLineBottom(i).toFloat(),
                    )
                    canvas.drawRoundRect(boxRect, pad * 0.5f, pad * 0.5f, boxPaint)
                }
            }
            if (edgeType == CaptionStyleCompat.EDGE_TYPE_OUTLINE) b.stroke.draw(canvas)
            fill.draw(canvas)
            canvas.restore()
        }
    }

    private companion object {
        const val FULL_LINE = "I have to tell you something before you go"
        val SPEAKER = Regex("""(?m)^[-\u2013\u2014][ \t]*(?=[^-\u2013\u2014 ])""")
        val ITALIC_MARKER = Regex("""(?i)</?i>|\{\\i[01]\}|[\uE000-\uE002]""")
    }
}

/**
 * Swaps the player's own caption view (whose outline is a thin 1dp) for [OutlinedCaptionView], placed in the
 * same frame so it follows the video picture. Safe to call again: the same view is returned.
 */
fun androidx.media3.ui.PlayerView.kiroCaptions(): OutlinedCaptionView {
    (findViewWithTag<View>(CAPTION_TAG) as? OutlinedCaptionView)?.let { return it }
    val view = OutlinedCaptionView(context).apply { tag = CAPTION_TAG }
    val own = subtitleView
    val parent = videoSurfaceView?.parent as? android.view.ViewGroup ?: own?.parent as? android.view.ViewGroup
    val frame = parent ?: overlayFrameLayout ?: return view
    // PlayerView updates its internal SubtitleView with every cue. A separate layer
    // avoids double text while preserving bitmap dimensions and authored positions.
    view.bitmapLayer = androidx.media3.ui.SubtitleView(context).also {
        frame.addView(it, android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
    }
    frame.addView(view, android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
    own?.visibility = View.GONE
    return view
}

private const val CAPTION_TAG = "kiro_captions"
