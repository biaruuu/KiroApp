package com.biaruuu.kiro.data

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Remembers the last crash on the device so the next launch can show what went wrong (and let it be copied),
 * then hands the crash on to the system as usual.
 */
object CrashLog {
    private const val FILE = "crash_log"
    private const val KEY = "trace"
    private const val BLUR_OFF = "blur_off"

    @JvmStatic
    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val writer = StringWriter()
                error.printStackTrace(PrintWriter(writer))
                val version = try {
                    app.packageManager.getPackageInfo(app.packageName, 0).versionName
                } catch (_: Throwable) { "?" }
                val text = "Kiro $version  |  ${Build.MANUFACTURER} ${Build.MODEL}  |  Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
                    "Thread: ${thread.name}\n\n" + writer.toString().take(8000)
                val prefs = app.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, text)
                // If the blur library is in the trace, switch the blur off for good so a crash can never loop.
                if (writer.toString().contains("chrisbanes.haze")) prefs.putString(BLUR_OFF, version)
                prefs.commit()
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The saved crash text, or null when the last run ended normally. */
    fun last(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)

    /** True after a crash that involved the blur library; the top bar then falls back to a plain dark bar. */
    fun blurDisabled(context: Context): Boolean {
        val offIn = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(BLUR_OFF, null) ?: return false
        // The switch only lasts for the version that crashed; an update gets a fresh try.
        val now = try { context.packageManager.getPackageInfo(context.packageName, 0).versionName } catch (_: Throwable) { null }
        return offIn == now
    }

    fun clear(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}
