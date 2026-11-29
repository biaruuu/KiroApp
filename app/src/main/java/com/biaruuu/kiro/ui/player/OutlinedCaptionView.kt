@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.Spanned
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.util.AttributeSet
import android.view.View
import androidx.media3.common.text.Cue
import androidx.media3.ui.CaptionStyleCompat

/**
 * Draws captions the way the reference anime player does: white Trebuchet-style text with a THICK
 * black outline (stroke drawn first, fill on top), centered, balanced line breaks, sitting just above
 * the bottom of the video. Media3's own SubtitleView can only draw a ~1dp outline, so this replaces it.
 *
 * Italic lines (<i> in the subtitle file) stay italic; sizes, fonts and backgrounds from the file are ignored.
 */
class OutlinedCaptionView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private class Block(val top: Boolean, val fill: StaticLayout, val stroke: StaticLayout)

    private var cues: List<Cue> = emptyList()
    private var blocks: List<Block> = emptyList()
    private var textSizePx = 40f
    private var sizeFraction = 0.0572f
    private var minSizePx = 0f
    private var edgeType = CaptionStyleCompat.EDGE_TYPE_OUTLINE
    private var boxColor = Color.TRANSPARENT
    private var italicFace: Typeface? = null

    private val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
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
        cues = newCues
        rebuild()
    }

    /**
     * [sizeFraction] is the text size as a share of the video's height, so captions look the same on every
     * screen: 0.0572 is the reference (a 41 px font on a 720 px high picture). [minSizePx] keeps tiny pictures readable.
     */
    fun setCaptionStyle(typeface: Typeface, sizeFraction: Float, minSizePx: Float, edgeType: Int, boxColor: Int, italic: Typeface? = null) {
        this.italicFace = italic
        this.sizeFraction = sizeFraction
        this.minSizePx = minSizePx
        this.edgeType = edgeType
        this.boxColor = boxColor
        fillPaint.typeface = typeface
        strokePaint.typeface = typeface
        applySize()
        rebuild()
    }

    private fun applySize() {
        val size = maxOf(height * sizeFraction, minSizePx).coerceAtLeast(8f)
        textSizePx = size
        fillPaint.textSize = size
        strokePaint.textSize = size
        // The stroke is centred on the glyph edge, so half of it is hidden under the fill:
        // 0.16 x size leaves ~3.3 px of black around a 41 px letter, like the reference.
        strokePaint.strokeWidth = size * OUTLINE_RATIO
        // A touch of weight on the white letters, like the reference's slightly bolder face.
        fillPaint.style = Paint.Style.FILL_AND_STROKE
        fillPaint.strokeWidth = size * 0.025f
        fillPaint.strokeJoin = Paint.Join.ROUND
        // Soft dark halo under the outline, so the text stays readable on bright pictures.
        if (edgeType == CaptionStyleCompat.EDGE_TYPE_OUTLINE) {
            strokePaint.setShadowLayer(size * 0.14f, 0f, size * 0.045f, Color.argb(0xB0, 0, 0, 0))
        } else {
            strokePaint.clearShadowLayer()
        }
        if (edgeType == CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW) {
            fillPaint.setShadowLayer(size * 0.10f, size * 0.04f, size * 0.06f, Color.argb(0xD9, 0, 0, 0))
        } else {
            fillPaint.clearShadowLayer()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applySize()
        rebuild()
    }

    private fun isTop(cue: Cue) =
        cue.line != Cue.DIMEN_UNSET && cue.lineType == Cue.LINE_TYPE_FRACTION && cue.line < 0.35f

    private fun rebuild() {
        val w = width
        if (w <= 0 || cues.isEmpty()) {
            blocks = emptyList()
            invalidate()
            return
        }
        val maxW = (w * MAX_WIDTH_FRACTION).toInt().coerceAtLeast(1)
        val bottom = SpannableStringBuilder()
        val top = SpannableStringBuilder()
        for (cue in cues) {
            val t = cue.text ?: continue // picture subtitles are not drawn here
            val target = if (isTop(cue)) top else bottom
            if (target.isNotEmpty()) target.append('\n')
            target.append(t)
        }
        blocks = listOfNotNull(makeBlock(bottom, false, maxW), makeBlock(top, true, maxW))
        invalidate()
    }

    private fun makeBlock(text: SpannableStringBuilder, top: Boolean, maxW: Int): Block? {
        if (text.isBlank()) return null
        val fillText = clean(text, keepColor = true)
        val strokeText = clean(text, keepColor = false) // the outline stays black whatever the text colour
        if (fillText.isEmpty()) return null
        return Block(top, layoutOf(fillText, fillPaint, maxW), layoutOf(strokeText, strokePaint, maxW))
    }

    /** Keeps only italic / bold / underline (and colour for the fill); everything else from the file is dropped. */
    private fun clean(src: CharSequence, keepColor: Boolean): SpannableStringBuilder {
        val out = SpannableStringBuilder(src)
        // A real italic file (fonts/trebuchet_italic.ttf), when the app has one, replaces Android's slanted fake.
        val italic = italicFace
        if (italic != null && Build.VERSION.SDK_INT >= 28) {
            for (s in out.getSpans(0, out.length, StyleSpan::class.java)) {
                if (s.style and Typeface.ITALIC != 0) {
                    val a = out.getSpanStart(s)
                    val b = out.getSpanEnd(s)
                    out.removeSpan(s)
                    out.setSpan(TypefaceSpan(italic), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        for (span in out.getSpans(0, out.length, Any::class.java)) {
            val keep = span is StyleSpan || span is TypefaceSpan || span is UnderlineSpan || (keepColor && span is ForegroundColorSpan)
            if (!keep) out.removeSpan(span)
        }
        var end = out.length
        while (end > 0 && out[end - 1].isWhitespace()) end--
        out.delete(end, out.length)
        var start = 0
        while (start < out.length && out[start].isWhitespace()) start++
        out.delete(0, start)
        return out
    }

    private fun layoutOf(text: CharSequence, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED) // two even lines, like the reference
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setIncludePad(false)
            .build()

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val margin = h * BOTTOM_FRACTION
        for (b in blocks) {
            val fill = b.fill
            val y = if (b.top) margin else h - margin - fill.height
            canvas.save()
            canvas.translate((width - fill.width) / 2f, y)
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
        /** Stroke width as a share of the text size (half of it shows outside the letters). */
        const val OUTLINE_RATIO = 0.21f
        /** Gap under the captions as a share of the video height. */
        const val BOTTOM_FRACTION = 0.056f
        /** Longest line as a share of the video width. */
        const val MAX_WIDTH_FRACTION = 0.8f
    }
}

/** Applies a [SubtitleStyle] (font, size, background, edge) to the custom caption view. */
fun OutlinedCaptionView.applyKiroStyle(context: Context, style: SubtitleStyle, scale: Float = 1f) {
    val density = context.resources.displayMetrics.density
    // Medium (18) is the reference size; Small, Large and Extra Large scale from it.
    val fraction = SubtitleOptions.HEIGHT_FRACTION * (SubtitleOptions.sizes[style.size].second / 18f) * scale
    setCaptionStyle(
        SubtitleOptions.typeface(context, style.font),
        fraction,
        11f * density,
        SubtitleOptions.edges[style.edge].second,
        SubtitleOptions.backgrounds[style.background].second,
        SubtitleOptions.italicTypeface(context, style.font),
    )
}

/**
 * Swaps the player's own caption view (whose outline is a thin 1dp) for [OutlinedCaptionView], placed in the
 * same frame so it follows the video picture. Safe to call again: the same view is returned.
 */
fun androidx.media3.ui.PlayerView.kiroCaptions(): OutlinedCaptionView {
    (findViewWithTag<View>(CAPTION_TAG) as? OutlinedCaptionView)?.let { return it }
    val view = OutlinedCaptionView(context).apply { tag = CAPTION_TAG }
    val own = subtitleView
    val parent = own?.parent as? android.view.ViewGroup
    if (parent != null) {
        parent.addView(view, android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
    } else {
        overlayFrameLayout?.addView(view, android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
    }
    own?.visibility = View.GONE
    return view
}

private const val CAPTION_TAG = "kiro_captions"
