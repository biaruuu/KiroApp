package com.biaruuu.kiro.data.stream

import android.graphics.Typeface
import android.text.Spanned
import android.text.style.StyleSpan
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Feeds sample captions through the same Media3 parsers the player uses and checks the words and times that
 * reach the caption view. The samples for the native converter are its checked output, in tools/caption-test.
 * A plain Application keeps the app's own start-up (Firebase and the rest) out of the test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CaptionFormatsTest {

    private data class Shown(val startMs: Long, val cue: Cue) {
        val text get() = cue.text.toString().trim()
    }

    private fun file(path: String) = File("../tools/caption-test/$path").readText()

    private fun parse(mime: String, data: ByteArray): List<Shown> {
        val parser = DefaultSubtitleParserFactory().create(Format.Builder().setSampleMimeType(mime).build())
        val out = ArrayList<Shown>()
        parser.parse(data, SubtitleParser.OutputOptions.allCues()) { group ->
            group.cues.forEach { out.add(Shown(group.startTimeUs / 1000, it)) }
        }
        return out.sortedBy { it.startMs }
    }

    private fun parse(mime: String, text: String) = parse(mime, text.toByteArray())

    private fun List<Shown>.words() = map { it.startMs to it.text }

    private fun Cue.hasItalic(): Boolean {
        val spanned = text as? Spanned ?: return false
        return spanned.getSpans(0, spanned.length, StyleSpan::class.java).any { it.style and Typeface.ITALIC != 0 }
    }

    private val twoLines = "Right here, right now,\nI'm going to surpass my limits."

    @Test
    fun subRip() {
        val cues = parse(MimeTypes.TEXT_VTT, file("expected/dialogue.srt.out"))
        assertEquals(listOf(1000L to twoLines, 4000L to "Meanwhile..."), cues.words())
        assertTrue(cues[1].cue.hasItalic())
        assertEquals(.05f, cues[1].cue.line, .001f)
    }

    @Test
    fun webVttWithMissingBlankLines() {
        val cues = parse(MimeTypes.TEXT_VTT, file("expected/missing-blank-lines.vtt.out"))
        assertEquals(
            listOf(1000L to "To think I can do nothing as\nthe Wizard King at a time like this...", 4000L to "A sign at the top"),
            cues.words(),
        )
    }

    @Test
    fun youTubeSbv() {
        val cues = parse(MimeTypes.TEXT_VTT, file("expected/plain.sbv.out"))
        assertEquals(listOf(1000L to "Hello there.", 4500L to "Goodbye."), cues.words())
    }

    @Test
    fun lrcLyrics() {
        val cues = parse(MimeTypes.TEXT_VTT, file("expected/lyrics.lrc.out"))
        assertEquals(listOf(1500L to "First line", 4500L to "Second line"), cues.words())
    }

    @Test
    fun ass() {
        val cues = parse(MimeTypes.TEXT_SSA, file("expected/signs.ass.out"))
        assertEquals(listOf(1000L to twoLines, 4000L to "A sign at the top"), cues.words().take(2))
        assertTrue("sign stays at the top", cues[1].cue.line < .5f)
        // The third event is a drawing: the caption view must recognise it and leave it out.
        assertTrue(cues.drop(2).all { CaptionConvert.isDrawing(it.text) })
    }

    @Test
    fun ttml() {
        val cues = parse(MimeTypes.APPLICATION_TTML, file("expected/story.ttml.out"))
        assertEquals(listOf(1000L to twoLines), cues.words())
    }

    @Test
    fun sami() {
        val cues = parse(MimeTypes.TEXT_VTT, CaptionConvert.toVtt(file("samples/old.smi").trim())!!)
        assertEquals(listOf(1000L to "Hello there.\nSecond line"), cues.words())
        assertTrue(cues[0].cue.hasItalic())
    }

    @Test
    fun microDvd() {
        val cues = parse(MimeTypes.TEXT_VTT, CaptionConvert.toVtt(file("samples/frames.sub"))!!)
        assertEquals(listOf(1000L to "Hello there.\nSecond line", 4000L to "Thinking..."), cues.words())
        assertTrue(cues[1].cue.hasItalic())
    }

    @Test
    fun tx3gFromMp4() {
        val words = "Hello there.".toByteArray()
        val sample = byteArrayOf(0, words.size.toByte()) + words
        assertEquals(listOf("Hello there."), parse(MimeTypes.APPLICATION_TX3G, sample).map { it.text })
    }
}
