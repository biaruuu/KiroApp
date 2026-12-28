@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.data.stream

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Format
import androidx.media3.common.text.Cue
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.biaruuu.kiro.ui.player.OutlinedCaptionView
import com.biaruuu.kiro.ui.player.SubtitleStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs on a phone or emulator: each sample goes through the app's own loader (native converter included), the
 * player's parser and the caption view, and the real screen is photographed. Started by
 * tools/caption-test/phone.sh, which also copies the pictures off the device.
 */
@RunWith(AndroidJUnit4::class)
class CaptionScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val dir = File(app.filesDir, "captions").apply { mkdirs() }
    private val picture = Color.rgb(0x6E, 0x5A, 0x46) // mid brown, so a black outline is easy to see

    private fun cues(name: String, data: ByteArray, atMs: Long): List<Cue> {
        val file = File(dir, name).apply { writeBytes(data) }
        val ready = checkNotNull(CaptionFiles.load(Uri.fromFile(file).toString(), emptyMap(), dir)) { "$name did not load" }
        val parser = DefaultSubtitleParserFactory()
            .create(Format.Builder().setSampleMimeType(CaptionFiles.mime(ready)).build())
        val found = ArrayList<Cue>()
        parser.parse(ready, SubtitleParser.OutputOptions.allCues()) { group ->
            if (group.startTimeUs / 1000 == atMs) found.addAll(group.cues)
        }
        file.delete()
        return found
    }

    private fun progress(step: String) = android.util.Log.i("CaptionScreenTest", step)

    private fun sample(name: String) = instrumentation.context.assets.open(name).use { it.readBytes() }

    private fun srt(text: String) = "1\n00:00:01,000 --> 00:00:03,000\n$text\n".toByteArray()

    @Test
    fun everyFormatOnScreen() {
        val shots = linkedMapOf(
            "asta" to cues("asta.srt", srt("Right here, right now,\nI'm going to surpass my limits."), 1000),
            "wizard" to cues("wizard.srt", srt("To think I can do nothing as\nthe Wizard King at a time like this..."), 1000),
            "srt" to cues("dialogue.srt", sample("dialogue.srt"), 1000),
            "srt-top-italic" to cues("dialogue.srt", sample("dialogue.srt"), 4000),
            "vtt-missing-blank" to cues("m.vtt", sample("missing-blank-lines.vtt"), 1000),
            "sbv" to cues("plain.sbv", sample("plain.sbv"), 1000),
            "lrc" to cues("lyrics.lrc", sample("lyrics.lrc"), 1500),
            "ass" to cues("signs.ass", sample("signs.ass"), 1000),
            "ass-top" to cues("signs.ass", sample("signs.ass"), 4000),
            "ttml" to cues("story.ttml", sample("story.ttml"), 1000),
            "sami" to cues("old.smi", sample("old.smi"), 1000),
            "microdvd" to cues("frames.sub", sample("frames.sub"), 1000),
            "ass-drawing-hidden" to cues("signs.ass", sample("signs.ass"), 7000),
        )
        shots.forEach { (name, list) -> assertTrue("$name has no caption", list.isNotEmpty()) }
        // The phone's native converter must have split the two captions that had no blank line between them.
        assertTrue(shots.getValue("vtt-missing-blank").none { "-->" in it.text.toString() })

        // Not ActivityScenario: it waits for the app to go idle, and the app's start screen keeps animating.
        val monitor = instrumentation.addMonitor("com.biaruuu.kiro.MainActivity", null, false)
        app.startActivity(
            checkNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        val activity = checkNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 60_000)) { "the app did not open" }
        run {
            instrumentation.runOnMainSync { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            SystemClock.sleep(8000) // let the start screen finish
            progress("app open")
            lateinit var captions: OutlinedCaptionView
            var left = 0
            var width = 0
            var height = 0
            instrumentation.runOnMainSync {
                WindowCompat.setDecorFitsSystemWindows(activity.window, false)
                WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
                val screen = activity.resources.displayMetrics
                height = minOf(screen.widthPixels, screen.heightPixels)
                width = height * 16 / 9
                captions = OutlinedCaptionView(activity).apply { applyKiroStyle(activity, SubtitleStyle()) }
                val root = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
                val box = FrameLayout.LayoutParams(width, height, Gravity.CENTER)
                root.addView(View(activity).apply { setBackgroundColor(picture) }, box)
                root.addView(captions, FrameLayout.LayoutParams(box))
                activity.setContentView(root)
            }
            SystemClock.sleep(4000)
            for ((name, list) in shots) {
                progress(name)
                instrumentation.runOnMainSync { captions.setCues(list) }
                SystemClock.sleep(1500)
                val shot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
                File(dir, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                left = (shot.width - width) / 2
                assertEquals("$name: the test picture is not on screen", picture, shot.getPixel(left + 4, height / 2))
                var white = 0
                for (y in 0 until height) for (x in left until left + width) {
                    if (shot.getPixel(x, y) == Color.WHITE) white++
                }
                if (name == "ass-drawing-hidden") assertEquals("$name should be blank", 0, white)
                else assertTrue("$name: no caption on screen", white > 300)
            }
        }
    }
}
