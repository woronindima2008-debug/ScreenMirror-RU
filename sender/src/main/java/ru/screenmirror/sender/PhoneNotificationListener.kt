package ru.screenmirror.sender

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

class PhoneNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(android.app.Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && body.isBlank()) return
        val prefs = getSharedPreferences("dmitry_translation", Context.MODE_PRIVATE)
        val host = prefs.getString("tv_ip", null) ?: return
        val payload = JSONObject()
            .put("id", sbn.key)
            .put("app", sbn.packageName)
            .put("title", title.take(180))
            .put("text", body.take(600))
            .toString()
        thread(name = "DmitryNotificationSend") {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, 8991), 1500)
                    socket.soTimeout = 1500
                    socket.getOutputStream().bufferedWriter(Charsets.UTF_8).use { out ->
                        out.write(payload)
                        out.newLine()
                        out.flush()
                    }
                }
            } catch (_: Exception) {
                // Notifications are optional; never interrupt screen/audio streaming.
            }
        }
    }
}
