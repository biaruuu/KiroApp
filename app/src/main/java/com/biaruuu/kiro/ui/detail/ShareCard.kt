package com.biaruuu.kiro.ui.detail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.biaruuu.kiro.R
import java.io.File
import java.io.FileOutputStream

/**
 * The picture that goes with a share: 1080 x 1920, black. A 16:9 image, "Check Out <title>" under it and the
 * Kiro mark near the bottom (the same layout the Stories-style share cards use).
 */
object ShareCard {
    private const val W = 1080
    private const val H = 1920
    private const val IMG_W = 810f
    private const val IMG_X = 135f
    private const val IMG_Y = 480f
    private const val TEXT_X = 175f
    private const val TEXT_W = 730
    private const val LINE_H = 72f

    suspend fun create(context: Context, animeId: Int, title: String, imageUrl: String?): File? {
        val img = load(context, imageUrl)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.BLACK)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // 16:9 picture, centre-cropped.
        val imgH = IMG_W * 9f / 16f
        val dst = RectF(IMG_X, IMG_Y, IMG_X + IMG_W, IMG_Y + imgH)
        fill.color = Color.parseColor("#1B1B20")
        c.drawRoundRect(dst, 12f, 12f, fill)
        if (img != null) {
            val clip = Path().apply { addRoundRect(dst, 12f, 12f, Path.Direction.CW) }
            c.save()
            c.clipPath(clip)
            val want = 16f / 9f
            val have = img.width.toFloat() / img.height
            val src = if (have > want) {
                val w = img.height * want
                android.graphics.Rect(((img.width - w) / 2).toInt(), 0, ((img.width + w) / 2).toInt(), img.height)
            } else {
                val h = img.width / want
                android.graphics.Rect(0, ((img.height - h) / 2).toInt(), img.width, ((img.height + h) / 2).toInt())
            }
            c.drawBitmap(img, src, dst, fill)
            c.restore()
        }

        // Headline: sized so "Check Out Overgeared" is 592 px wide, wrapped to at most 3 lines.
        val bold: Typeface = ResourcesCompat.getFont(context, R.font.crunchyroll_atyp_bold) ?: Typeface.DEFAULT_BOLD
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = bold; textSize = 100f }
        tp.textSize = 100f * 592f / tp.measureText("Check Out Overgeared")
        val layout = StaticLayout.Builder.obtain("Check Out $title", 0, "Check Out $title".length, tp, TEXT_W)
            .setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1f).build()
        val fm = tp.fontMetrics
        val lineH = LINE_H
        val blockH = lineH * layout.lineCount
        val centreY = dst.bottom + 82f
        var y = centreY - blockH / 2f
        for (i in 0 until layout.lineCount) {
            val line = "Check Out $title".substring(layout.getLineStart(i), layout.getLineEnd(i)).trimEnd()
            val base = y + lineH / 2f - (fm.ascent + fm.descent) / 2f
            c.drawText(line, TEXT_X, base, tp)
            y += lineH
        }

        // Keep the share card and welcome screen on the same cat and wordmark.
        val markY = dst.bottom + 493f
        val word = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = bold; textSize = 56f }
        val markSize = 72f
        val gap = 16f
        val total = markSize + gap + word.measureText("Kiro")
        val left = (W - total) / 2f
        val top = (markY - markSize / 2).toInt()
        context.getDrawable(R.drawable.ic_kiro_mark)?.mutate()?.apply {
            setBounds(left.toInt(), top, left.toInt() + markSize.toInt(), top + markSize.toInt())
            draw(c)
        }
        val wfm = word.fontMetrics
        c.drawText("Kiro", left + markSize + gap, markY - (wfm.ascent + wfm.descent) / 2f, word)

        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "kiro-$animeId.png")
        return try {
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            file
        } catch (_: Exception) {
            null
        } finally {
            bmp.recycle()
        }
    }

    private suspend fun load(context: Context, url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return try {
            val request = ImageRequest.Builder(context).data(url).allowHardware(false).size(1600, 900).build()
            (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
        } catch (_: Exception) {
            null
        }
    }
}
