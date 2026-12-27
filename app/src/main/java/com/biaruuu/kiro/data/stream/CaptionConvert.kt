package com.biaruuu.kiro.data.stream

/** Caption file types the player has no reader for, rewritten as WebVTT so they get the same look as the rest. */
internal object CaptionConvert {
    private val microDvdLine = Regex("""^\{(\d{1,8})\}\{(\d{1,8})\}(.*)$""")
    private val syncTag = Regex("""(?i)<sync\s+start\s*=\s*["']?(\d{1,9})["']?[^>]*>""")
    private val lineBreak = Regex("""(?i)<br\s*/?>""")
    private val italicTag = Regex("""(?i)<(/?)i(\s[^>]*)?>""")
    private val anyTag = Regex("""<[^>]*>""")

    /** An .ass drawing ("m 0 0 l 10 0 10 10"): shapes for signs, which would otherwise be printed as text. */
    private val drawing = Regex("""^\s*m\s+-?[\d.]+\s+-?[\d.]+(\s+([mnlbspc]|-?[\d.]+))*\s*$""")

    fun isDrawing(text: CharSequence): Boolean = drawing.matches(text)

    /** SAMI or MicroDVD as WebVTT; null when [text] is neither. */
    fun toVtt(text: String): String? = when {
        text.startsWith("<SAMI", ignoreCase = true) -> sami(text)
        microDvdLine.containsMatchIn(text.substringBefore('\n').trim()) -> microDvd(text)
        else -> null
    }

    private fun stamp(ms: Long): String {
        fun two(v: Long) = v.toString().padStart(2, '0')
        return "${two(ms / 3_600_000)}:${two(ms / 60_000 % 60)}:${two(ms / 1000 % 60)}.${(ms % 1000).toString().padStart(3, '0')}"
    }

    private fun cue(out: StringBuilder, from: Long, to: Long, body: String) {
        val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty() || to <= from) return
        out.append(stamp(from)).append(" --> ").append(stamp(to)).append('\n')
        lines.forEach { out.append(it).append('\n') }
        out.append('\n')
    }

    private fun sami(text: String): String? {
        val marks = syncTag.findAll(text).toList()
        val out = StringBuilder("WEBVTT\n\n")
        for ((index, mark) in marks.withIndex()) {
            val from = mark.groupValues[1].toLong()
            val next = marks.getOrNull(index + 1)
            val end = next?.range?.first ?: text.length
            val body = text.substring(mark.range.last + 1, end)
                .replace('\n', ' ')
                .replace(lineBreak, "\n")
                .replace(italicTag, "\u0001$1\u0002")
                .replace(anyTag, "")
                .replace("\u0001", "<").replace("\u0002", "i>")
                .replace("&nbsp;", " ")
            cue(out, from, next?.groupValues?.get(1)?.toLong() ?: (from + 4000), body)
        }
        return out.toString().takeIf { "-->" in it }
    }

    private fun microDvd(text: String): String? {
        var fps = 23.976
        val out = StringBuilder("WEBVTT\n\n")
        var first = true
        for (raw in text.lineSequence()) {
            val match = microDvdLine.find(raw.trim()) ?: continue
            val (start, end, body) = match.destructured
            // A first line of {1}{1}25.000 states the frame rate.
            if (first) {
                first = false
                val stated = body.trim().toDoubleOrNull()
                if (stated != null && stated in 10.0..120.0 && start.toLong() <= 1L) {
                    fps = stated
                    continue
                }
            }
            val italic = body.startsWith("{y:i}", ignoreCase = true)
            val words = body.replace(Regex("""\{[^}]*\}"""), "").replace('|', '\n')
            cue(out, (start.toLong() * 1000 / fps).toLong(), (end.toLong() * 1000 / fps).toLong(),
                if (italic) words.lines().joinToString("\n") { "<i>$it</i>" } else words)
        }
        return out.toString().takeIf { "-->" in it }
    }
}
