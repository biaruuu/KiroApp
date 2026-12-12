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
                app.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, text).commit()
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The saved crash text, or null when the last run ended normally. */
    fun last(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)

    fun clear(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}
