package ru.screenmirror.sender

import android.app.Notification
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

class PhoneNotificationListener : NotificationListenerService() {
    private val flushReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            activeNotifications?.forEach { forwardNotification(it) }
        }
    }
    private var flushReceiverRegistered = false

    override fun onListenerConnected() {
        super.onListenerConnected()
        val filter = IntentFilter(ACTION_FLUSH_ACTIVE)
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(flushReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(flushReceiver, filter)
            }
            flushReceiverRegistered = true
        } catch (_: Exception) {}
        // Existing notifications are sent now and again when the TV address becomes available.
        activeNotifications?.forEach { forwardNotification(it) }
    }

    override fun onListenerDisconnected() {
        if (flushReceiverRegistered) {
            try { unregisterReceiver(flushReceiver) } catch (_: Exception) {}
            flushReceiverRegistered = false
        }
        super.onListenerDisconnected()
    }

    companion object {
        const val ACTION_FLUSH_ACTIVE = "ru.screenmirror.sender.FLUSH_ACTIVE_NOTIFICATIONS"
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
        val appName = try {
            val appInfo = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            sbn.packageName.substringAfterLast('.')
        }
        val payload = JSONObject()
            .put("id", sbn.key)
            .put("app", appName)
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
