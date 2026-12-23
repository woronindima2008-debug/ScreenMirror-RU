package ru.screenmirror.sender

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.net.wifi.WifiManager
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import kotlin.concurrent.thread

class MirrorService : Service() {
    @Volatile private var running = false
    @Volatile private var stopReason = "not_started"
    @Volatile private var videoEnabled = true
    @Volatile private var audioEnabled = true
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var encoder: MediaCodec? = null
    private var audioEncoder: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var videoSocket: Socket? = null
    private var controlSocket: Socket? = null
    private var audioSocket: Socket? = null
    private var panel: View? = null
    private var wm: WindowManager? = null
    private val main = Handler(Looper.getMainLooper())
    private val batteryUpdate = object : Runnable {
        override fun run() {
            if (running) {
                sendPhoneBattery()
                main.postDelayed(this, 30000L)
            }
        }
    }
    @Volatile private var cpuWakeLock: PowerManager.WakeLock? = null
    @Volatile private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(7, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(7, notification())
        }
        android.util.Log.i("DmitryTranslation", "Foreground media-projection service started; startId=$startId")
        acquireStreamingLocks()
        val ip = intent?.getStringExtra("ip") ?: run { releaseStreamingLocks(); stopSelf(startId); return START_NOT_STICKY }
        getSharedPreferences("dmitry_translation", MODE_PRIVATE).edit().putString("tv_ip", ip).apply()
        // The notification listener may have connected before the TV address was known.
        sendBroadcast(Intent(PhoneNotificationListener.ACTION_FLUSH_ACTIVE).setPackage(packageName))
        val resultCode = intent.getIntExtra("resultCode", 0)
        val data = projectionIntent(intent)
        if (data == null) { releaseStreamingLocks(); stopSelf(startId); return START_NOT_STICKY }
        thread(name = "screenmirror-video") { stream(ip, resultCode, data) }
        return START_NOT_STICKY
    }

    private fun acquireStreamingLocks() {
        try {
            val power = getSystemService(POWER_SERVICE) as PowerManager
            if (cpuWakeLock?.isHeld != true) {
                cpuWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DmitryTranslation:Cpu").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("DmitryTranslation", "CPU wake lock unavailable", e)
        }
        try {
            val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            if (wifi.isWifiEnabled && wifiLock?.isHeld != true) {
                @Suppress("DEPRECATION")
                wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "DmitryTranslation:Wifi").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("DmitryTranslation", "Wi-Fi lock unavailable", e)
        }
    }

    private fun releaseStreamingLocks() {
        try { cpuWakeLock?.let { if (it.isHeld) it.release() } } catch (e: Exception) {
            android.util.Log.w("DmitryTranslation", "CPU wake lock release failed", e)
        } finally { cpuWakeLock = null }
        try { wifiLock?.let { if (it.isHeld) it.release() } } catch (e: Exception) {
            android.util.Log.w("DmitryTranslation", "Wi-Fi lock release failed", e)
        } finally { wifiLock = null }
    }

    @Suppress("DEPRECATION")
    private fun projectionIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra("projectionData", Intent::class.java)
        else intent.getParcelableExtra("projectionData")

    private fun createNotification() {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("mirror", "DmitryTranslation", NotificationManager.IMPORTANCE_LOW))
    }

    private fun notification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "mirror") else Notification.Builder(this)
        return builder.setContentTitle("DmitryTranslation").setContentText("Идёт трансляция экрана")
            .setSmallIcon(android.R.drawable.ic_menu_view).build()
    }

    private fun applyFrostText(view: View) {
        if (view is TextView) {
            view.paint.shader = android.graphics.LinearGradient(
                0f, 0f, 0f, (view.textSize.coerceAtLeast(12f) * 1.35f),
                intArrayOf(0xFFFFFFFF.toInt(), 0xFF73DFFF.toInt(), 0xFFEAFBFF.toInt()),
                null, android.graphics.Shader.TileMode.CLAMP
            )
            view.setShadowLayer(2.2f, 0f, 0f, 0x7738C8FF)
            view.invalidate()
        }
        if (view is android.view.ViewGroup) {
            for (index in 0 until view.childCount) applyFrostText(view.getChildAt(index))
        }
    }

    private fun createPanel() {
        if (Build.VERSION.SDK_INT < 26 || !Settings.canDrawOverlays(this)) return
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        fun panelLabel(title: String, action: String): CharSequence {
            val value = android.text.SpannableString("$title\n$action")
            val split = title.length
            value.setSpan(android.text.style.ForegroundColorSpan(0xFF38C8FF.toInt()), 0, split, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            value.setSpan(android.text.style.ForegroundColorSpan(0xFFE7F7FF.toInt()), split + 1, value.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return value
        }
        fun panelText(label: CharSequence, fill: Int, stroke: Int, foreground: Int, height: Int = 48): TextView =
            TextView(this).apply {
                text = label
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(foreground)
                setPadding(dp(4), dp(5), dp(4), dp(5))
                minHeight = dp(height)
                isClickable = true
                isFocusable = true
                background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF153454.toInt(), fill, 0xFF061226.toInt())).apply { cornerRadius = dp(13).toFloat(); setStroke(dp(2), stroke) }
            }
        fun actionBackground(view: TextView, fill: Int, stroke: Int) {
            view.background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF153454.toInt(), fill, 0xFF061226.toInt())).apply { cornerRadius = dp(13).toFloat(); setStroke(dp(2), stroke) }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            val cosmic = resources.getDrawable(R.drawable.panel_cosmic_fire, theme)
            background = cosmic

            elevation = dp(12).toFloat()
            clipToOutline = true
        }
        fun addPanelRow(view: View, width: Int = 66) {
            root.addView(view, LinearLayout.LayoutParams(dp(width), dp(64)).apply { rightMargin = dp(4) })
        }

        val head = panelText("", 0xFF0B1C35.toInt(), 0xFF56D9FF.toInt(), 0xFF8DE8FF.toInt(), 48).apply {
            textSize = 0f
            gravity = Gravity.CENTER
            compoundDrawablePadding = 0
            setCompoundDrawablesWithIntrinsicBounds(null, getDrawable(R.drawable.floating_cast_mark), null, null)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(4) }
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(0xEE081A30.toInt())
                setStroke(dp(2), 0xFF56D9FF.toInt())
            }
        }
        val expandedRootBackground = root.background
        val expandedHeadBackground = head.background
        val sound = panelText(panelLabel("◖  Звук", "Выключить"), 0xFF0B1C35.toInt(), 0xFF37BFFF.toInt(), 0xFFE7F7FF.toInt())
        val picture = panelText(panelLabel("▧  Изображение", "Выключить"), 0xFF0B1C35.toInt(), 0xFF37BFFF.toInt(), 0xFFE7F7FF.toInt()).apply { textSize = 10f }
        val finish = panelText(panelLabel("■", "Остановить"), 0xFF102947.toInt(), 0xFF38C8FF.toInt(), 0xFFE7F7FF.toInt()).apply {
            layoutParams = LinearLayout.LayoutParams(dp(66), dp(64))
        }
        sound.setOnClickListener {
            audioEnabled = !audioEnabled
            sound.text = panelLabel("◖  Звук", if (audioEnabled) "Выключить" else "Включить")
            actionBackground(sound, if (audioEnabled) 0x99060912.toInt() else 0xAA210B0A.toInt(),
                if (audioEnabled) 0xFF37BFFF.toInt() else 0xFFFF6B7A.toInt())
            sendControl(if (audioEnabled) 2 else 3)
        }
        picture.setOnClickListener {
            videoEnabled = !videoEnabled
            picture.text = panelLabel("▧  Изображение", if (videoEnabled) "Выключить" else "Включить")
            actionBackground(picture, if (videoEnabled) 0x99060912.toInt() else 0xAA210B0A.toInt(),
                if (videoEnabled) 0xFF37BFFF.toInt() else 0xFFFF6B7A.toInt())
            sendControl(if (videoEnabled) 4 else 5)
        }
        finish.setOnClickListener { stopSelf() }
        root.addView(head, LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(4) })
        addPanelRow(sound)
        addPanelRow(picture, 100)
        root.addView(finish)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = dp(20); y = dp(120) }
        var compact = false
        head.setOnClickListener {
            compact = !compact
            sound.visibility = if (compact) View.GONE else View.VISIBLE
            picture.visibility = if (compact) View.GONE else View.VISIBLE
            finish.visibility = if (compact) View.GONE else View.VISIBLE
            if (compact) {
                // The compact control must be a single circular view, not a small
                // panel retaining the expanded panel's cosmic background.
                root.setPadding(0, 0, 0, 0)
                root.background = null
                root.elevation = 0f
                root.clipToOutline = false
                head.text = ""
                head.textSize = 0f
                head.setPadding(0, 0, 0, 0)
                head.minimumWidth = dp(44)
                head.minimumHeight = dp(44)
                head.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(0xEE081A30.toInt())
                    setStroke(dp(2), 0xFF56D9FF.toInt())
                }
                head.layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            } else {
                root.setPadding(dp(10), dp(10), dp(10), dp(10))
                root.background = expandedRootBackground
                root.elevation = dp(12).toFloat()
                root.clipToOutline = true
                head.text = ""
                head.textSize = 0f
                head.minimumWidth = dp(48)
                head.minimumHeight = dp(48)
                head.background = expandedHeadBackground
                head.setPadding(0, 0, 0, 0)
                head.layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(4) }
            }
            root.requestLayout()
            try { wm?.updateViewLayout(root, params) } catch (e: Exception) {
                android.util.Log.w("DmitryTranslation", "Overlay resize failed", e)
            }
        }
        head.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragged = false
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; startX = params.x; startY = params.y; dragged = false; return true }
                    MotionEvent.ACTION_MOVE -> {
                        if (kotlin.math.abs(event.rawX - downX) > dp(8) || kotlin.math.abs(event.rawY - downY) > dp(8)) dragged = true
                        val screenWidth = resources.displayMetrics.widthPixels
                        val screenHeight = resources.displayMetrics.heightPixels
                        params.x = (startX + (downX - event.rawX).toInt())
                            .coerceIn(0, (screenWidth - root.width).coerceAtLeast(0))
                        params.y = (startY + (event.rawY - downY).toInt())
                            .coerceIn(0, (screenHeight - root.height).coerceAtLeast(0))
                        try { wm?.updateViewLayout(root, params) } catch (_: Exception) {}
                        return true
                    }
                    MotionEvent.ACTION_UP -> { if (!dragged) head.performClick(); return true }
                }
                return false
            }
        })
        applyFrostText(root)
        panel = root
        val snowfall = ru.screenmirror.snow.SnowfallView(this)
        root.addOnLayoutChangeListener { changed, _, _, _, _, _, _, _, _ ->
            snowfall.layout(0, 0, changed.width, changed.height)
        }
        try {
            wm?.addView(root, params)
            root.overlay.add(snowfall)
            root.post { snowfall.layout(0, 0, root.width, root.height) }
        } catch (e: Exception) {
            android.util.Log.e("DmitryTranslation", "Overlay unavailable", e)
            panel = null
        }
    }

    private fun sendPhoneBattery() {
        val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = battery.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return
        val percent = (level * 100 / scale).coerceIn(0, 100)
        val socket = controlSocket ?: return
        thread(name = "screenmirror-phone-battery") {
            try {
                synchronized(this) {
                    DataOutputStream(socket.getOutputStream()).apply { writeInt(6); writeInt(percent); flush() }
                }
            } catch (e: Exception) {
                android.util.Log.d("DmitryTranslation", "Phone battery update skipped: ${e.message}")
            }
        }
    }

    private fun sendControl(command: Int) {
        thread {
            try { synchronized(this) { controlSocket?.getOutputStream()?.let { DataOutputStream(it).apply { writeInt(command); flush() } } } }
            catch (e: Exception) { android.util.Log.w("DmitryTranslation", "Control channel error", e) }
        }
    }

    private fun requestKeyFrame() {
        try { encoder?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) }
        catch (_: Exception) {}
    }

    private fun connectWithRetry(host: String, port: Int): Socket {
        var lastError: Exception? = null
        repeat(4) { attempt ->
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(host, port), 5000)
                socket.keepAlive = true
                socket.tcpNoDelay = true
                return socket
            } catch (e: Exception) {
                lastError = e
                try { socket.close() } catch (_: Exception) {}
                if (attempt < 3) Thread.sleep(500L * (attempt + 1))
            }
        }
        throw lastError ?: IllegalStateException("Не удалось подключиться к телевизору")
    }

    private fun stream(ip: String, resultCode: Int, data: Intent) {
        try {
            videoSocket = connectWithRetry(ip, 8988).apply { tcpNoDelay = true; sendBufferSize = 2 * 1024 * 1024 }
            controlSocket = connectWithRetry(ip, 8989).apply { tcpNoDelay = true }
            val metrics = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
            val sourceW = metrics.widthPixels.coerceAtLeast(2)
            val sourceH = metrics.heightPixels.coerceAtLeast(2)
            val refresh = metricsRefreshRate()
            val setup = createBestEncoder(sourceW, sourceH, refresh)
            val width = setup.second.first
            val height = setup.second.second
            encoder = setup.first
            val inputSurface = encoder!!.createInputSurface()
            encoder!!.start()
            projection = (getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).getMediaProjection(resultCode, data)
            projection!!.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopReason = "media_projection_onStop"
                    android.util.Log.e("DmitryTranslation", "MediaProjection.Callback.onStop: Android revoked/stopped screen capture")
                    running = false
                    try { videoSocket?.close() } catch (e: Exception) {
                        android.util.Log.w("DmitryTranslation", "Socket close after projection stop failed", e)
                    }
                }
            }, Handler(Looper.getMainLooper()))
            display = projection!!.createVirtualDisplay("DmitryTranslation", width, height, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, inputSurface, null, null)
            running = true
            main.post { createPanel(); batteryUpdate.run() }
            thread(name = "screenmirror-audio") { captureAudio(ip) }
            val out = DataOutputStream(videoSocket!!.getOutputStream())
            out.writeInt(width); out.writeInt(height); out.flush()
            val info = MediaCodec.BufferInfo()
            var formatSent = false
            while (running) {
                val index = encoder!!.dequeueOutputBuffer(info, 5000)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = encoder!!.outputFormat
                        val sps = f.getByteBuffer("csd-0") ?: ByteBuffer.allocate(0)
                        val pps = f.getByteBuffer("csd-1") ?: ByteBuffer.allocate(0)
                        val a = ByteArray(sps.remaining()); sps.get(a)
                        val b = ByteArray(pps.remaining()); pps.get(b)
                        out.writeInt(a.size); out.write(a); out.writeInt(b.size); out.write(b); out.flush()
                        formatSent = true
                    }
                    index >= 0 -> {
                        val buffer = encoder!!.getOutputBuffer(index)
                        if (buffer != null && info.size > 0 && formatSent) {
                            buffer.position(info.offset); buffer.limit(info.offset + info.size)
                            val bytes = ByteArray(info.size); buffer.get(bytes)
                            // Preserve the encoder's source presentation timestamp for A/V timeline alignment.
                            out.writeLong(info.presentationTimeUs)
                            out.writeInt(bytes.size); out.write(bytes)
                        }
                        encoder!!.releaseOutputBuffer(index, false)
                    }
                }
            }
        } catch (e: Exception) {
            stopReason = "video_stream_exception:${e.javaClass.simpleName}:${e.message}"
            android.util.Log.e("DmitryTranslation", "Video stream failed; reason=$stopReason", e)
        }
        finally {
            android.util.Log.w("DmitryTranslation", "Stream cleanup started; reason=$stopReason; projectionPresent=${projection != null}; videoSocketClosed=${videoSocket?.isClosed}")
            running = false
            main.removeCallbacks(batteryUpdate)
            main.post { try { panel?.let { wm?.removeView(it) } } catch (_: Exception) {}; panel = null }
            try { audioRecord?.stop(); audioRecord?.release() } catch (_: Exception) {}
            try { audioEncoder?.stop(); audioEncoder?.release() } catch (_: Exception) {}
            try { display?.release() } catch (_: Exception) {}
            try { projection?.stop() } catch (_: Exception) {}
            try { encoder?.stop(); encoder?.release() } catch (_: Exception) {}
            try { videoSocket?.close(); controlSocket?.close(); audioSocket?.close() } catch (_: Exception) {}
            releaseStreamingLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    @Suppress("DEPRECATION")
    private fun metricsRefreshRate(): Float = (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.refreshRate


    private fun captureAudio(ip: String) {
        if (Build.VERSION.SDK_INT < 29) return
        var record: AudioRecord? = null
        var codec: MediaCodec? = null
        var headerSent = false
        try {
            audioSocket = connectWithRetry(ip, 8990).apply { tcpNoDelay = true }
            val mp = projection ?: return
            val config = android.media.AudioPlaybackCaptureConfiguration.Builder(mp)
                .addMatchingUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(android.media.AudioAttributes.USAGE_GAME)
                .build()
            val audioFormat = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
            val min = AudioRecord.getMinBufferSize(48000, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(16384)
            record = AudioRecord.Builder().setAudioFormat(audioFormat).setBufferSizeInBytes(min * 2)
                .setAudioPlaybackCaptureConfig(config).build()
            audioRecord = record
            val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48000, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 192000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, min)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            audioEncoder = codec
            val out = DataOutputStream(audioSocket!!.getOutputStream())
            record.startRecording()
            // Feed AAC in ~21 ms stereo chunks instead of waiting for a large AudioRecord buffer.
            val pcm = ByteArray(4096)
            val info = MediaCodec.BufferInfo()
            var inputPtsUs = System.nanoTime() / 1000L

            while (running && audioSocket?.isClosed == false) {
                val n = record.read(pcm, 0, pcm.size)
                if (n > 0) {
                    val ix = codec.dequeueInputBuffer(10000)
                    if (ix >= 0) {
                        val input = codec.getInputBuffer(ix)
                        if (input != null) {
                            input.clear()
                            val writable = minOf(n, input.remaining())
                            val aligned = writable - (writable % 4)
                            if (aligned > 0) {
                                input.put(pcm, 0, aligned)
                                codec.queueInputBuffer(ix, 0, aligned, inputPtsUs, 0)
                                inputPtsUs += (aligned / 4L) * 1_000_000L / 48000L
                            } else codec.queueInputBuffer(ix, 0, 0, inputPtsUs, 0)
                        } else codec.queueInputBuffer(ix, 0, 0, inputPtsUs, 0)
                    }
                }

                var outputIndex = codec.dequeueOutputBuffer(info, 0)
                while (true) {
                    when {
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val csd = codec.outputFormat.getByteBuffer("csd-0")
                            val configBytes = if (csd != null) ByteArray(csd.remaining()).also { csd.get(it) } else ByteArray(0)
                            // Receiver expects the complete AAC header before length-prefixed frames.
                            out.writeInt(48000)
                            out.writeInt(2)
                            out.writeInt(configBytes.size)
                            if (configBytes.isNotEmpty()) out.write(configBytes)
                            out.flush()
                            headerSent = true
                        }
                        outputIndex >= 0 -> {
                            val buffer = codec.getOutputBuffer(outputIndex)
                            if (buffer != null && info.size > 0 && headerSent) {
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                val packet = ByteArray(info.size)
                                buffer.get(packet)
                                out.writeLong(info.presentationTimeUs)
                                out.writeInt(packet.size)
                                out.write(packet)
                            }
                            codec.releaseOutputBuffer(outputIndex, false)
                        }
                        else -> break
                    }
                    outputIndex = codec.dequeueOutputBuffer(info, 0)
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("DmitryTranslation", "Audio capture unavailable: ${e.message}")
        } finally {
            try { record?.stop(); record?.release() } catch (_: Exception) {}
            try { codec?.stop(); codec?.release() } catch (_: Exception) {}
            audioRecord = null
            audioEncoder = null
            try { audioSocket?.close() } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        android.util.Log.w("DmitryTranslation", "MirrorService.onDestroy; reason=$stopReason")
        running = false
        main.removeCallbacks(batteryUpdate)
        releaseStreamingLocks()
        try { videoSocket?.close(); controlSocket?.close(); audioSocket?.close() } catch (_: Exception) {}
        main.post {
            try { panel?.let { wm?.removeView(it) } } catch (_: Exception) {}
            panel = null
        }
        try { audioRecord?.stop(); audioRecord?.release() } catch (_: Exception) {}
        try { audioEncoder?.stop(); audioEncoder?.release() } catch (_: Exception) {}
        try { display?.release() } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        try { encoder?.stop(); encoder?.release() } catch (_: Exception) {}
        super.onDestroy()
    }
    private fun createBestEncoder(sourceWidth: Int, sourceHeight: Int, refreshRate: Float): Pair<MediaCodec, Pair<Int, Int>> {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        // Prefer a hardware AVC encoder. A software encoder can advertise the same
        // dimensions but may struggle to preserve fine UI text in real time.
        val avcEncoders = codecList.codecInfos
            .filter { info -> info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } }
            .sortedBy { info ->
                if (Build.VERSION.SDK_INT >= 29 && info.isHardwareAccelerated) 0 else 1
            }
        // Automatically step down only when no available encoder supports a higher mode.
        val bounds = listOf(1920 to 1080, 1600 to 900, 1280 to 720, 960 to 540, 640 to 360)
        // Favor a stable, detailed stream over 60 fps: on Wi-Fi, 60 fps can
        // saturate the encoder/network path and make the picture temporarily soften.
        val fpsOptions = listOf(30)
        for ((maxW, maxH) in bounds) {
            val scale = minOf(1f, maxW.toFloat() / sourceWidth, maxH.toFloat() / sourceHeight)
            val width = ((sourceWidth * scale).toInt() / 2) * 2
            val height = ((sourceHeight * scale).toInt() / 2) * 2
            for (fps in fpsOptions) {
                for (info in avcEncoders) {
                    val capabilities = try {
                        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    } catch (_: Exception) { continue }
                    if (!capabilities.videoCapabilities.areSizeAndRateSupported(width, height, fps.toDouble())) continue
                    val pixels = width.toLong() * height
                    val bitrate = when {
                        pixels >= 1920L * 1080L -> 10_000_000
                        pixels >= 1600L * 900L -> 7_500_000
                        pixels >= 1280L * 720L -> 5_000_000
                        pixels >= 960L * 540L -> 3_000_000
                        else -> 2_000_000
                    }
                    val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                        setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                        // Ask Android to schedule this encoder for real-time screen capture.
                        if (Build.VERSION.SDK_INT >= 23) setInteger(MediaFormat.KEY_PRIORITY, 0)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                        if (capabilities.encoderCapabilities.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)) {
                            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                        }
                        if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                    }
                    val codec = try {
                        MediaCodec.createByCodecName(info.name).apply { configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }
                    } catch (e: Exception) {
                        android.util.Log.w("DmitryTranslation", "Encoder ${info.name} rejected ${width}x${height}@${fps}", e)
                        continue
                    }
                    android.util.Log.i("DmitryTranslation", "Selected AVC encoder=${info.name}, hardware=${Build.VERSION.SDK_INT >= 29 && info.isHardwareAccelerated}, mode=${width}x${height}@${fps}, bitrate=${bitrate}")
                    return codec to (width to height)
                }
            }
        }
        throw IllegalStateException("Телефон не нашёл аппаратный H.264-режим для трансляции")
    }

}
