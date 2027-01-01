package ir.urmia.acdownloader

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class RnaDlApplication : Application() {

    override fun onCreate() {
        // Apply saved theme BEFORE any Activity is created to avoid mid-onCreate recreation crashes
        try {
            val prefs = getSharedPreferences("rna_dl_prefs", Context.MODE_PRIVATE)
            val isDark = prefs.getBoolean("dark_mode", true)
            val mode = if (isDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            if (AppCompatDelegate.getDefaultNightMode() != mode) {
                AppCompatDelegate.setDefaultNightMode(mode)
            }
        } catch (_: Throwable) {
            // Keep system default if preferences cannot be read
        }

        // Save any unexpected crash stack trace so the next launch can display it in the log pane
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val trace = sw.toString().take(4000)
                File(filesDir, "last_crash.txt").writeText(
                    "Thread: ${thread.name}\n${throwable.javaClass.name}: ${throwable.message}\n$trace"
                )
            } catch (_: Throwable) {
            }
            previousHandler?.uncaughtException(thread, throwable)
        }

        super.onCreate()
    }
}
