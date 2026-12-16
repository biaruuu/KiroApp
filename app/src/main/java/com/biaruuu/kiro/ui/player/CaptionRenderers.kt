@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.content.Context
import android.os.Looper
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Consumer
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.TextOutput

/** Offset the subtitle clock only. Pauses, speed changes and seeks still use media time. */
internal class CaptionRenderers(context: Context) : DefaultRenderersFactory(context) {
    @Volatile var delayUs = 0L

    override fun buildTextRenderers(
        context: Context, output: TextOutput, outputLooper: Looper,
        extensionRendererMode: Int, out: ArrayList<Renderer>,
    ) {
        val first = out.size
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
        for (index in first until out.size) {
            val original = out[index]
            out[index] = object : Renderer by original {
                override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
                    original.render(positionUs - delayUs, elapsedRealtimeUs)
                }
            }
        }
    }
}

/** Preserve inline italics before the SSA/SubRip parsers strip override blocks.
 * Pass bytes through unchanged for all other formats and non-UTF-8 files. */
internal class CaptionParsers(
    private val standard: SubtitleParser.Factory = DefaultSubtitleParserFactory(),
) : SubtitleParser.Factory by standard {
    override fun create(format: Format): SubtitleParser {
        val parser = standard.create(format)
        if (format.sampleMimeType != MimeTypes.TEXT_SSA && format.sampleMimeType != MimeTypes.APPLICATION_SUBRIP) return parser
        return object : SubtitleParser by parser {
            override fun parse(data: ByteArray, options: SubtitleParser.OutputOptions, output: Consumer<CuesWithTiming>) {
                parse(data, 0, data.size, options, output)
            }

            override fun parse(
                data: ByteArray, offset: Int, length: Int,
                options: SubtitleParser.OutputOptions, output: Consumer<CuesWithTiming>,
            ) {
                val original = String(data, offset, length, Charsets.UTF_8)
                if ('\uFFFD' in original || "{\\i" !in original) {
                    parser.parse(data, offset, length, options, output)
                    return
                }
                val marked = original.replace("{\\i1}", "\uE000").replace("{\\i0}", "\uE001")
                    .toByteArray(Charsets.UTF_8)
                parser.parse(marked, 0, marked.size, options, output)
            }
        }
    }
}
