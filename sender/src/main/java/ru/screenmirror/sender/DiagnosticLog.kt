package ru.screenmirror.sender

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Persistent technical event log; no screen contents or personal messages are stored. */
object DiagnosticLog {
    private const val PREFS = "diagnostic_state"
    private const val ACTIVE_KEY = "session_active"
    private const val MAX_BYTES = 512 * 1024

    @Synchronized
    fun record(context: Context, event: String) {
        try {
            val file = File(context.applicationContext.filesDir, "dmitry_diagnostics.log")
            if (file.exists() && file.length() > MAX_BYTES) {
                val old = File(context.applicationContext.filesDir, "dmitry_diagnostics.previous.log")
                if (old.exists()) old.delete()
                file.renameTo(old)
            }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())
            file.appendText("$stamp | $event\\n", Charsets.UTF_8)
        } catch (_: Exception) { }
    }

    @Synchronized
    fun beginSession(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(ACTIVE_KEY, false)) record(context, "PREVIOUS_SESSION_DID_NOT_SHUT_DOWN_CLEANLY (process/service may have been killed)")
        prefs.edit().putBoolean(ACTIVE_KEY, true).apply()
        record(context, "SESSION_BEGIN device=${Build.MANUFACTURER} ${Build.MODEL}; android=${Build.VERSION.RELEASE} api=${Build.VERSION.SDK_INT}")
    }

    @Synchronized
    fun detectPreviousUncleanExit(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(ACTIVE_KEY, false)) {
            record(context, "UNCLEAN_EXIT_DETECTED_ON_NEXT_LAUNCH: previous service/process did not record clean shutdown")
            prefs.edit().putBoolean(ACTIVE_KEY, false).apply()
        }
    }

    @Synchronized
    fun endSession(context: Context, reason: String) {
        record(context, "SESSION_END reason=$reason")
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ACTIVE_KEY, false).apply()
    }

    @Synchronized
    fun buildReport(context: Context): String {
        val file = File(context.applicationContext.filesDir, "dmitry_diagnostics.log")
        val header = buildString {
            append("Dmitry Translation diagnostics\\n")
            append("Device: ${Build.MANUFACTURER} ${Build.MODEL}\\n")
            append("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\\n")
            append("App version: ")
            try {
                @Suppress("DEPRECATION")
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                append("${info.versionName} (${info.longVersionCode})")
            } catch (_: Exception) { append("unknown") }
            append("\\nNotification permission: ")
            append(if (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) "granted" else "denied")
            append("\\nSession flag active: ")
            append(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ACTIVE_KEY, false))
            append("\\n\\n--- event log ---\\n")
        }
        val body = try { if (file.exists()) file.readText(Charsets.UTF_8) else "(no events recorded yet)\\n" } catch (_: Exception) { "(unable to read log)\\n" }
        return (header + body).takeLast(18000)
    }
}