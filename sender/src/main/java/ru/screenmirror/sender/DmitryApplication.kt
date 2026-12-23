package ru.screenmirror.sender

import android.app.Application
import android.util.Log
import java.io.File

/**
 * Persists uncaught Java/Kotlin crashes so device-only failures (such as QR
 * scanner startup) can be diagnosed without requiring a PC or adb.
 */
class DmitryApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val report = buildString {
                    appendLine("Dmitry Translation crash report")
                    appendLine("Thread: ${thread.name}")
                    appendLine("Android: ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})")
                    appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                    appendLine()
                    append(error.stackTraceToString())
                }
                File(filesDir, "last_crash.txt").writeText(report)
                Log.e("DmitryTranslation", "Uncaught exception saved to last_crash.txt", error)
            } catch (writeError: Throwable) {
                Log.e("DmitryTranslation", "Could not save crash report", writeError)
            }
            previousHandler?.uncaughtException(thread, error)
        }
    }
}
