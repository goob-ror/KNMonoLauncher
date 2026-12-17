package com.kuroneko.monolauncher

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.StrictMode
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

class KNApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        if (BuildConfig.DEBUG) {
            // Debug only: log slow disk/network work on the main thread and leaked objects.
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build()
            )
        }
    }
}

/**
 * Local crash log. The app has no internet permission, so crashes are written to a private file
 * that the user can read and share from Settings.
 */
object CrashLog {
    private const val FILE = "crash_log.txt"
    private const val MAX_BYTES = 200_000L

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val f = File(appContext.filesDir, FILE)
                if (f.length() > MAX_BYTES) f.writeText("")
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                f.appendText(
                    "=== ${Date()} · v${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MODEL}\n" +
                        "thread: ${thread.name}\n$trace\n"
                )
            } catch (e: Exception) {
                // Never let logging hide the real crash.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String {
        val f = File(context.filesDir, FILE)
        return if (f.exists()) f.readText() else ""
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).writeText("")
    }
}
