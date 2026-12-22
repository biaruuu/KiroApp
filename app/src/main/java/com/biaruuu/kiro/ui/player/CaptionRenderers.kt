@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.content.Context
import android.os.Looper
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import androidx.media3.common.C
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
    override fun create(format: Format): SubtitleParser = shaped(decoder(format), format.language)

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

    /** Netflix's timing and interruption rules on top of whatever decoded the file. */
    private fun shaped(parser: SubtitleParser, language: String?): SubtitleParser = object : SubtitleParser by parser {
        override fun parse(data: ByteArray, options: SubtitleParser.OutputOptions, output: Consumer<CuesWithTiming>) {
            parse(data, 0, data.size, options, output)
        }

        override fun parse(
            data: ByteArray, offset: Int, length: Int,
            options: SubtitleParser.OutputOptions, output: Consumer<CuesWithTiming>,
        ) {
            val all = ArrayList<CuesWithTiming>()
            parser.parse(data, offset, length, SubtitleParser.OutputOptions.allCues(), Consumer { all.add(it) })
            val shaped = shape(all, language?.substringBefore('-')?.lowercase())
            val from = options.startTimeUs
            if (from == C.TIME_UNSET) shaped.forEach { output.accept(it) }
            else {
                // The same order the decoders use: from the asked time first, the earlier ones after.
                fun later(c: CuesWithTiming) = c.durationUs == C.TIME_UNSET || c.startTimeUs + c.durationUs >= from
                shaped.filter(::later).forEach { output.accept(it) }
                if (options.outputAllCues) shaped.filterNot(::later).forEach { output.accept(it) }
            }
        }
    }

    private fun shape(all: List<CuesWithTiming>, language: String?): List<CuesWithTiming> {
        // A lone embedded sample has no start time of its own: only the 7 second limit applies.
        if (all.any { it.startTimeUs == C.TIME_UNSET || it.durationUs == C.TIME_UNSET }) {
            return all.map { group ->
                val d = group.durationUs
                val placed = group.cues.any { placed(it) }
                CuesWithTiming(
                    group.cues.map { styled(it, language) }, group.startTimeUs,
                    if (d == C.TIME_UNSET || placed) d else minOf(d, CaptionTiming.MAX_US),
                )
            }
        }
        // Decoders cut a caption wherever another one starts or ends; join it back together first.
        class Open(val cue: Cue, val start: Long, var end: Long)
        val joined = ArrayList<Open>()
        var previous = emptyList<Open>()
        for (group in all.sortedBy { it.startTimeUs }) {
            val end = group.startTimeUs + group.durationUs
            previous = group.cues.map { cue ->
                previous.firstOrNull { it.end == group.startTimeUs && it.cue == cue }?.also { it.end = end }
                    ?: Open(cue, group.startTimeUs, end).also { joined.add(it) }
            }
        }
        val cues = joined.map { styled(it.cue, language) }
        val parts = CaptionTiming.shape(joined.mapIndexed { i, e ->
            CaptionTiming.Event(i, e.start, e.end, cues[i].text?.toString().orEmpty(), placed(cues[i]))
        })
        val edges = CaptionTiming.edges(parts)
        val result = ArrayList<CuesWithTiming>()
        for (i in 0 until edges.size - 1) {
            val active = parts.filter { it.start <= edges[i] && it.end >= edges[i + 1] }
            if (active.isEmpty()) continue
            result.add(CuesWithTiming(active.map { slice(cues[it.source], it.from, it.to) }, edges[i], edges[i + 1] - edges[i]))
        }
        return result
    }

    private fun slice(cue: Cue, from: Int, to: Int): Cue {
        val text = cue.text ?: return cue
        if (from == 0 && to == text.length) return cue
        val piece = SpannableStringBuilder(text.subSequence(from, to))
        // An italic switch opened earlier in the caption still applies to this part.
        text.subSequence(0, from).lastOrNull { it in '\uE000'..'\uE002' }?.let { piece.insert(0, it.toString()) }
        return cue.buildUpon().setText(piece).build()
    }

    /** Punctuation and lyric rules from the style guides (see [NetflixText]). Signs are left as written. */
    private fun styled(cue: Cue, language: String?): Cue {
        val text = cue.text ?: return cue
        if (placed(cue)) return cue
        val out = SpannableStringBuilder(text)
        val lyric = NetflixText.isLyric(out.toString())
        for (rule in 0 until NetflixText.rules(language, lyric)) {
            for (change in NetflixText.changes(out.toString(), language, rule)) {
                out.replace(change.from, change.to, change.with)
            }
        }
        for (at in NetflixText.lyricCapitals(out.toString(), language)) {
            out.replace(at, at + 1, out[at].uppercaseChar().toString())
        }
        // Song lyrics are set in italics, line by line, so spoken lines beside them stay upright.
        var start = 0
        for (line in out.toString().split('\n')) {
            if (NetflixText.isLyric(line)) {
                out.setSpan(StyleSpan(Typeface.ITALIC), start, start + line.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            start += line.length + 1
        }
        return cue.buildUpon().setText(out).build()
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
