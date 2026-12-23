@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.content.Context
import android.os.Looper
import androidx.media3.common.text.Cue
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

/** Embedded streams keep their decoder and initialization data. External files
 * get a fresh parser for their detected content, including extensionless URLs. */
internal class CaptionParsers(
    private val onFailure: (String) -> Unit,
    private val standard: SubtitleParser.Factory = DefaultSubtitleParserFactory(),
) : SubtitleParser.Factory by standard {
    override fun create(format: Format): SubtitleParser = decoder(format)

    private fun decoder(format: Format): SubtitleParser {
        val parser = standard.create(format)
        val id = format.id.orEmpty()
        val external = id.startsWith(CaptionSources.PREFIX)
        if (!external && format.sampleMimeType != MimeTypes.TEXT_SSA && format.sampleMimeType != MimeTypes.APPLICATION_SUBRIP) return parser
        return object : SubtitleParser by parser {
            override fun parse(data: ByteArray, options: SubtitleParser.OutputOptions, output: Consumer<CuesWithTiming>) {
                parse(data, 0, data.size, options, output)
            }

            override fun parse(
                data: ByteArray, offset: Int, length: Int,
                options: SubtitleParser.OutputOptions, output: Consumer<CuesWithTiming>,
            ) {
                if (!external) {
                    val marked = markItalics(data, offset, length)
                    if (marked == null) parser.parse(data, offset, length, options, output)
                    else parser.parse(marked, 0, marked.size, options, output)
                    return
                }
                val file = if (offset == 0 && length == data.size) data else data.copyOfRange(offset, offset + length)
                val mime = com.biaruuu.kiro.data.stream.CaptionFiles.mime(file)
                val body = if (mime == MimeTypes.APPLICATION_TTML) file else markItalics(file, 0, file.size) ?: file
                var emitted = false
                try {
                    val decoder = standard.create(format.buildUpon().setSampleMimeType(mime).build())
                    decoder.parse(body, 0, body.size, options, Consumer { sample ->
                        if (sample.cues.isNotEmpty()) emitted = true
                        output.accept(sample)
                    })
                } catch (_: RuntimeException) {
                    // Keep any cues successfully decoded before a malformed block.
                }
                if (!emitted) onFailure(id)
            }
        }
    }

    private fun markItalics(data: ByteArray, offset: Int, length: Int): ByteArray? {
        val text = String(data, offset, length, Charsets.UTF_8)
        if ('\uFFFD' in text || ("\\i" !in text && "\\r" !in text)) return null
        return overrides.replace(text) { block ->
            val flag = italic.findAll(block.value).lastOrNull() ?: return@replace block.value
            val keep = italic.replace(block.value, "").removeSurrounding("{", "}")
            val marker = when (flag.groupValues[1]) {
                "1", "-1" -> "\uE000"
                "0" -> "\uE001"
                else -> "\uE002"
            }
            (if (keep.isEmpty()) "" else "{$keep}") + marker
        }.toByteArray()
    }

    private val overrides = Regex("""\{\\[^{}\r\n]{1,512}\}""")
    private val italic = Regex("""(?i)\\(?:i(-?1|0)|r)(?=\\|\})""")
}

/** True for text the subtitle file places itself (signs), and for picture subtitles. */
internal fun placed(cue: Cue): Boolean = cue.bitmap != null ||
    (cue.position != Cue.DIMEN_UNSET && kotlin.math.abs(cue.position - .5f) > .02f) ||
    (cue.lineType == Cue.LINE_TYPE_FRACTION && cue.line != Cue.DIMEN_UNSET && cue.line < .5f) ||
    (cue.lineType == Cue.LINE_TYPE_NUMBER && cue.line != Cue.DIMEN_UNSET && cue.line >= 0f)
