package ru.screenmirror.receiver

import org.json.JSONObject
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class TvNotification(val id: String, val app: String, val title: String, val text: String)

class NotificationSocketServer(private val onNotification: (TvNotification) -> Unit) {
    private val running = AtomicBoolean(false)
    @Volatile private var server: ServerSocket? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        thread(name = "DmitryNotificationServer") {
            try {
                ServerSocket(8991).use { listener ->
                    server = listener
                    while (running.get()) {
                        val peer = listener.accept()
                        thread(name = "DmitryNotificationClient") { read(peer) }
                    }
                }
            } catch (_: Exception) {
                // The notification channel is optional and isolated from the video/audio ports.
            } finally { server = null; running.set(false) }
        }
    }

    private fun read(peer: Socket) {
        peer.use { socket ->
            try {
                socket.soTimeout = 2500
                val line = socket.getInputStream().bufferedReader(Charsets.UTF_8).readLine() ?: return
                if (line.length > 12000) return
                val json = JSONObject(line)
                val id = json.optString("id")
                if (id.isBlank()) return
                onNotification(TvNotification(
                    id,
                    json.optString("app").take(160),
                    json.optString("title").take(180),
                    json.optString("text").take(600)
                ))
            } catch (_: Exception) {}
        }
    }

    fun stop() {
        running.set(false)
        try { server?.close() } catch (_: Exception) {}
    }
}
