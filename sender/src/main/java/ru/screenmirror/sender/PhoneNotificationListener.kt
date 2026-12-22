package ru.screenmirror.sender

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

class PhoneNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        // Send notifications that were already present when access was enabled.
        activeNotifications?.forEach { forwardNotification(it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        forwardNotification(sbn)
    }

    private fun forwardNotification(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName || sbn.isOngoing) return

        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && body.isBlank()) return

        val host = getSharedPreferences("dmitry_translation", Context.MODE_PRIVATE)
            .getString("tv_ip", null) ?: return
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
