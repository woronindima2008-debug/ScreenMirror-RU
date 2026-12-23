package ru.screenmirror.receiver

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.net.wifi.WifiManager
import android.os.Build
import android.view.Gravity
import android.view.InputDevice
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import ru.screenmirror.snow.SnowfallView
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import java.io.DataInputStream
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity(), SurfaceHolder.Callback {
    private lateinit var surfaceView: SurfaceView
    private lateinit var backgroundView: ImageView
    private lateinit var backgroundShade: View
    private lateinit var status: TextView
    private lateinit var pausedLayer: TextView
    private lateinit var qrView: ImageView
    private lateinit var pairingPanel: View
    private lateinit var rootLayout: FrameLayout
    private lateinit var snowfallView: SnowfallView
    private val alive = AtomicBoolean(true)
    @Volatile private var renderSurface: Surface? = null
    @Volatile private var videoPaused = false
    @Volatile private var cinemaMode = false
    @Volatile private var lastVideoWidth = 0
    @Volatile private var lastVideoHeight = 0
    @Volatile private var server: ServerSocket? = null
    @Volatile private var controlServer: ServerSocket? = null
    @Volatile private var audioServer: ServerSocket? = null
    @Volatile private var decoder: MediaCodec? = null
    @Volatile private var audioEnabled = true
    private val surfaceLock = java.lang.Object()
    private var nsdManager: NsdManager? = null
    private var registration: NsdManager.RegistrationListener? = null
    // Keep the window-scoped display preference so the TV output mode can be restored after mirroring.
    private var originalPreferredDisplayModeId: Int? = null
    private var requestedDisplayModeId: Int? = null
    private var receiverWifiLock: WifiManager.WifiLock? = null
    private lateinit var notificationPanel: TvNotificationPanel
    private lateinit var brandingPanel: View
    private lateinit var brandingStatus: TextView
    private lateinit var tvClock: TextView
    private lateinit var phoneBatteryStatus: BatteryStatusView
    private lateinit var remoteBatteryStatus: BatteryStatusView
    private lateinit var tvStatusStrip: View
    private val statusHandler = Handler(Looper.getMainLooper())
    private val statusTicker = object : Runnable {
        override fun run() {
            if (::tvClock.isInitialized) tvClock.text = SimpleDateFormat("HH:mm\nEEE, d MMM", Locale("ru")).format(Date())
            statusHandler.postDelayed(this, 1000L)
        }
    }
    private val remoteBatteryTicker = object : Runnable {
        override fun run() {
            updateRemoteBattery()
            statusHandler.postDelayed(this, 15000L)
        }
    }
    private var notificationServer: NotificationSocketServer? = null


    @Volatile private var streamActive = false
    @Volatile private var activityVisible = false

    override fun onStart() {
        super.onStart()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onResume() {
        super.onResume()
        activityVisible = true
        if (streamActive) {
            // Keep the cosmic artwork visible in the side bands around the live video.
            backgroundView.visibility = View.VISIBLE
            backgroundShade.visibility = View.VISIBLE
            surfaceView.visibility = View.VISIBLE
            pairingPanel.visibility = View.GONE
            status.visibility = View.GONE
            pausedLayer.visibility = if (videoPaused) View.VISIBLE else View.GONE
        } else {
            backgroundView.visibility = View.VISIBLE
            backgroundShade.visibility = View.VISIBLE
            surfaceView.visibility = View.GONE
            pairingPanel.visibility = View.VISIBLE
            status.visibility = View.VISIBLE
            pausedLayer.visibility = View.GONE
        }
        updateStreamingChrome()
    }

    override fun onPause() {
        activityVisible = false
        pairingPanel.visibility = View.GONE
        status.visibility = View.GONE
        pausedLayer.visibility = View.GONE
        updateStreamingChrome()
        super.onPause()
    }

    override fun onStop() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        acquireReceiverWifiLock()
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF030916.toInt()); clipChildren = true }
        rootLayout = root
        backgroundView = ImageView(this@MainActivity).apply {
            setImageResource(R.drawable.cosmic_photo_background)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Фон DmitryTranslation"
        }
        root.addView(backgroundView, FrameLayout.LayoutParams(-1, -1))
        backgroundShade = View(this).apply { setBackgroundColor(0x55000000) }
        root.addView(backgroundShade, FrameLayout.LayoutParams(-1, -1))
        surfaceView = SurfaceView(this).apply { visibility = View.GONE }
        root.addView(surfaceView, FrameLayout.LayoutParams(-1, -1))
        pausedLayer = TextView(this@MainActivity).apply {
            text = "Передача приостановлена"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(0xFF8DE8FF.toInt())
            setBackgroundColor(0xFF030916.toInt())
            visibility = View.GONE
        }
        root.addView(pausedLayer, FrameLayout.LayoutParams(-1, -1))
        qrView = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setPadding(14, 14, 14, 14); background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(0xFFB8EFFF.toInt(), 0xFF38C8FF.toInt(), 0xFF1263A5.toInt())).apply { setStroke(4, 0xFF38C8FF.toInt()); cornerRadius = 18f } }
        status = TextView(this@MainActivity).apply {
            text = "Dmitry Translation\nОжидание подключения телефона…"
            textSize = 16f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(0xFFE7F7FF.toInt())
            setPadding(24, 12, 24, 12)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            setBackgroundColor(Color.TRANSPARENT)
        }
        val info = TextView(this@MainActivity).apply {
            text = "ОТСКАНИРУЙТЕ QR-КОД НА ТЕЛЕФОНЕ\nОба устройства должны быть в одной сети Wi-Fi"
            textSize = 14f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(0xFFB8EFFF.toInt())
            setPadding(20, 10, 20, 10)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            setBackgroundColor(Color.TRANSPARENT)
        }
        fun menuButton(label: String, action: () -> Unit) = android.widget.Button(this).apply {
            text = label
            textSize = 15f
            isAllCaps = false
            isFocusable = true
            // TV remote navigation must use a visible D-pad focus state, not touch focus.
            isFocusableInTouchMode = false
            backgroundTintList = null
            stateListAnimator = null
            setTextColor(0xFFE7F7FF.toInt())
            val density = resources.displayMetrics.density
            fun paint(focused: Boolean) = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                if (focused) intArrayOf(0xFFFFB84D.toInt(), 0xFF39254A.toInt(), 0xFF10213D.toInt())
                else intArrayOf(0xFF102B4A.toInt(), 0xFF091A32.toInt(), 0xFF040D1D.toInt())
            ).apply {
                cornerRadius = 16 * density
                setStroke(((if (focused) 4 else 2) * density).toInt(), if (focused) 0xFFFFA52E.toInt() else 0xFF38C8FF.toInt())
            }
            fun applyFocusStyle(focused: Boolean) {
                background = paint(focused)
                setTextColor(if (focused) 0xFFFFFFFF.toInt() else 0xFFE7F7FF.toInt())
                scaleX = if (focused) 1.035f else 1f
                scaleY = if (focused) 1.035f else 1f
                elevation = (if (focused) 12f else 2f) * density
            }
            applyFocusStyle(false)
            setOnFocusChangeListener { _, focused -> applyFocusStyle(focused) }
            setOnClickListener { action() }
        }
        val column = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding((26 * resources.displayMetrics.density).toInt(), (22 * resources.displayMetrics.density).toInt(),
                (26 * resources.displayMetrics.density).toInt(), (22 * resources.displayMetrics.density).toInt())
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.astronaut_mark)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "Логотип Dmitry Translation"
            }, android.widget.LinearLayout.LayoutParams((88 * resources.displayMetrics.density).toInt(), (88 * resources.displayMetrics.density).toInt()))
            addView(TextView(this@MainActivity).apply {
                text = "Dmitry Translation"
                textSize = 30f
                gravity = Gravity.CENTER
                setTextColor(0xFFE7F7FF.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
                setShadowLayer(14f, 0f, 0f, 0xFF38C8FF.toInt())
            }, android.widget.LinearLayout.LayoutParams(-1, -2))
            addView(TextView(this@MainActivity).apply {
                text = "Создатель приложения — Дмитрий Воронин"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(0xFF8DE8FF.toInt())
                setPadding(0, (2 * resources.displayMetrics.density).toInt(), 0, (10 * resources.displayMetrics.density).toInt())
            }, android.widget.LinearLayout.LayoutParams(-1, -2))
            addView(TextView(this@MainActivity).apply {
                text = "Трансляция экрана и звука"
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(0xFFB8EFFF.toInt())
                setPadding(0, (4 * resources.displayMetrics.density).toInt(), 0, (18 * resources.displayMetrics.density).toInt())
            }, android.widget.LinearLayout.LayoutParams(-1, -2))
            val actions = android.widget.LinearLayout(this@MainActivity).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            actions.addView(menuButton("▦\nПодключение\nпо QR-коду") { showQrDialog() },
                android.widget.LinearLayout.LayoutParams(0, (88 * resources.displayMetrics.density).toInt(), 1f).apply {
                    rightMargin = (8 * resources.displayMetrics.density).toInt()
                })
            actions.addView(menuButton("⚙\nНастройки") { showTvPermissionsInfo() },
                android.widget.LinearLayout.LayoutParams(0, (88 * resources.displayMetrics.density).toInt(), 1f).apply {
                    leftMargin = (4 * resources.displayMetrics.density).toInt()
                    rightMargin = (4 * resources.displayMetrics.density).toInt()
                })
            actions.addView(menuButton("ⓘ\nО приложении") { showAboutDialog() },
                android.widget.LinearLayout.LayoutParams(0, (88 * resources.displayMetrics.density).toInt(), 1f).apply {
                    leftMargin = (8 * resources.displayMetrics.density).toInt()
                })
            addView(actions, android.widget.LinearLayout.LayoutParams(-1, -2))
        }
        column.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xE8153454.toInt(), 0xE9081730.toInt(), 0xE8030918.toInt())
        ).apply {
            cornerRadius = 28f * resources.displayMetrics.density
            setStroke((2f * resources.displayMetrics.density).toInt(), 0xFF38C8FF.toInt())
        }
        column.elevation = 18f * resources.displayMetrics.density
        pairingPanel = column
        root.addView(column, FrameLayout.LayoutParams((860 * resources.displayMetrics.density).toInt(), -2, Gravity.CENTER).apply {
            leftMargin = (20 * resources.displayMetrics.density).toInt()
            rightMargin = (20 * resources.displayMetrics.density).toInt()
        })
        root.addView(status, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { leftMargin = 24; rightMargin = 24; bottomMargin = 52 })
        notificationPanel = TvNotificationPanel(this)
        val density = resources.displayMetrics.density
        val notificationWidth = (190 * density).toInt()
        val notificationHeight = (480 * density).toInt()
        root.addView(notificationPanel, FrameLayout.LayoutParams(notificationWidth, notificationHeight, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = (10 * density).toInt()
            topMargin = (14 * density).toInt()
            bottomMargin = (14 * density).toInt()
        })
        val brand = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding((12 * density).toInt(), (16 * density).toInt(), (12 * density).toInt(), (16 * density).toInt())
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xF0153454.toInt(), 0xF00A1830.toInt(), 0xF0061226.toInt())
            ).apply {
                cornerRadius = 18 * density
                setStroke((2 * density).toInt(), 0xFF38C8FF.toInt())
            }
            elevation = 14 * density
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.profile_photo)
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "Фотография владельца Dmitry Translation"
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 14 * density
                    setStroke((2 * density).toInt(), 0xFF38C8FF.toInt())
                }
                clipToOutline = true
            }, android.widget.LinearLayout.LayoutParams((132 * density).toInt(), (132 * density).toInt()))
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.astronaut_mark)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "Логотип Dmitry Translation"
            }, android.widget.LinearLayout.LayoutParams((64 * density).toInt(), (64 * density).toInt()).apply {
                topMargin = (10 * density).toInt()
            })
            addView(TextView(this@MainActivity).apply {
                text = "Dmitry Translation"
                textSize = 17f
                gravity = Gravity.CENTER
                setTextColor(0xFFE7F7FF.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
            }, android.widget.LinearLayout.LayoutParams(-1, -2))
            addView(TextView(this@MainActivity).apply {
                text = "Создатель приложения — Дмитрий Воронин"
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(0xFF8DE8FF.toInt())
                setPadding(0, (5 * density).toInt(), 0, (8 * density).toInt())
            }, android.widget.LinearLayout.LayoutParams(-1, -2))
            addView(TextView(this@MainActivity).apply {
                text = "Трансляция экрана"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(0xFF8DE8FF.toInt())
                setPadding(0, (6 * density).toInt(), 0, (10 * density).toInt())
            }, android.widget.LinearLayout.LayoutParams(-1, -2))
            brandingStatus = TextView(this@MainActivity).apply {
                text = "ОЖИДАНИЕ ПОДКЛЮЧЕНИЯ"
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(0xFF8DE8FF.toInt())
                setPadding((6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt())
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 10 * density
                    setColor(0xAA061226.toInt())
                    setStroke((1 * density).toInt(), 0xFF38C8FF.toInt())
                }
            }
            addView(brandingStatus, android.widget.LinearLayout.LayoutParams(-1, -2))
        }
        brandingPanel = brand
        root.addView(brandingPanel, FrameLayout.LayoutParams((190 * density).toInt(), -2, Gravity.END or Gravity.CENTER_VERTICAL).apply {
            rightMargin = (10 * density).toInt()
            topMargin = (14 * density).toInt()
            bottomMargin = (14 * density).toInt()
        })
        brandingPanel.visibility = View.GONE

        // TV-only status strip: local TV clock, phone battery and remote battery.
        fun statusChip(label: String): TextView = TextView(this).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(0xFFE7F7FF.toInt())
            setPadding((14 * density).toInt(), (9 * density).toInt(), (14 * density).toInt(), (9 * density).toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 14 * density
                setColor(0xE8173554.toInt())
                setStroke((1 * density).toInt(), 0xFF38C8FF.toInt())
            }
        }
        val statusStrip = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 18 * density
                setColor(0x99030D1D.toInt())
                setStroke((1 * density).toInt(), 0x8838C8FF.toInt())
            }
        }
        tvClock = statusChip("00:00")
        phoneBatteryStatus = BatteryStatusView(this, "Телефон")
        remoteBatteryStatus = BatteryStatusView(this, "Пульт")
        statusStrip.addView(tvClock, android.widget.LinearLayout.LayoutParams(-2, -2).apply { rightMargin = (8 * density).toInt() })
        statusStrip.addView(phoneBatteryStatus, android.widget.LinearLayout.LayoutParams(-2, -2).apply { rightMargin = (8 * density).toInt() })
        statusStrip.addView(remoteBatteryStatus, android.widget.LinearLayout.LayoutParams(-2, -2))
        tvStatusStrip = statusStrip
        root.addView(statusStrip, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = (10 * density).toInt()
        })

        snowfallView = SnowfallView(this)
        root.addView(snowfallView, FrameLayout.LayoutParams(-1, -1))
        applyFrostText(root)
        setContentView(root)
        // Recalculate the video viewport if Android TV changes its usable screen size.
        rootLayout.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val sizeChanged = (right - left) != (oldRight - oldLeft) ||
                (bottom - top) != (oldBottom - oldTop)
            val videoWidth = lastVideoWidth
            val videoHeight = lastVideoHeight
            if (sizeChanged && streamActive && videoWidth > 1 && videoHeight > 1) {
                rootLayout.post { fitSurfaceToAspect(videoWidth, videoHeight) }
            }
        }
        // Put the first menu tile into focus immediately so the TV remote always
        // has an obvious selected item when the receiver opens.
        pairingPanel.post {
            val firstAction = (pairingPanel as? android.widget.LinearLayout)
                ?.let { panel -> (0 until panel.childCount).map { panel.getChildAt(it) }
                    .filterIsInstance<android.widget.LinearLayout>()
                    .firstOrNull { it.childCount >= 3 } }
                ?.getChildAt(0)
            firstAction?.requestFocus()
        }
        surfaceView.holder.addCallback(this)
        Thread({ listenVideo() }, "screenmirror-video-listener").start()
        Thread({ listenControl() }, "screenmirror-control-listener").start()
        Thread({ listenAudio() }, "screenmirror-audio-listener").start()
        notificationServer = NotificationSocketServer { item -> runOnUiThread { notificationPanel.accept(item) } }
        notificationServer?.start()
        registerDiscovery()
        statusTicker.run()
        remoteBatteryTicker.run()
    }


    private fun updateStreamingChrome() {
        val density = resources.displayMetrics.density
        val sideInset = if (streamActive && !cinemaMode) (202 * density).toInt() else 0
        val topInset = if (streamActive && !cinemaMode) (74 * density).toInt() else 0
        (surfaceView.layoutParams as? FrameLayout.LayoutParams)?.let { params ->
            params.leftMargin = sideInset
            params.rightMargin = sideInset
            params.topMargin = topInset
            params.gravity = if (cinemaMode) Gravity.CENTER else Gravity.TOP or Gravity.CENTER_HORIZONTAL
            surfaceView.layoutParams = params
        }
        (pausedLayer.layoutParams as? FrameLayout.LayoutParams)?.let { params ->
            params.leftMargin = sideInset
            params.rightMargin = sideInset
            params.topMargin = topInset
            params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            pausedLayer.layoutParams = params
        }
        val visible = streamActive && activityVisible
        val showCinemaChrome = visible && !cinemaMode
        if (::tvStatusStrip.isInitialized) tvStatusStrip.visibility = if (streamActive && cinemaMode) View.GONE else View.VISIBLE
        snowfallView.sideBandWidthDp = if (streamActive && !cinemaMode) 202 else 0
        snowfallView.visibility = if (streamActive && cinemaMode) View.GONE else View.VISIBLE
        notificationPanel.setStreaming(showCinemaChrome)
        brandingPanel.visibility = if (showCinemaChrome) View.VISIBLE else View.GONE
        brandingStatus.text = if (streamActive) "● ПОДКЛЮЧЕНО" else "ОЖИДАНИЕ ПОДКЛЮЧЕНИЯ"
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

    private fun attachDialogSnow(dialog: AlertDialog) {
        val decor = dialog.window?.decorView as? android.view.ViewGroup ?: return
        applyFrostText(decor)
        val snow = SnowfallView(this)
        decor.addView(snow, android.view.ViewGroup.LayoutParams(-1, -1))
    }

    private fun styleCosmicDialog(dialog: AlertDialog) {
        val density = resources.displayMetrics.density
        dialog.window?.setBackgroundDrawableResource(R.drawable.connection_photo_background)
    }

    private fun showQrDialog() {
        (qrView.parent as? android.view.ViewGroup)?.removeView(qrView)
        val density = resources.displayMetrics.density
        val content = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding((18 * density).toInt(), (12 * density).toInt(), (18 * density).toInt(), (12 * density).toInt())
            addView(qrView, android.widget.LinearLayout.LayoutParams((300 * density).toInt(), (300 * density).toInt()))
            addView(TextView(this@MainActivity).apply {
                text = "Откройте Dmitry Translation на телефоне и отсканируйте этот QR-код. Оба устройства должны быть в одной сети."
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(0xFFE7F7FF.toInt())
                setPadding(0, (12 * density).toInt(), 0, 0)
            }, android.widget.LinearLayout.LayoutParams(-1, -2))
        }
        val dialog = AlertDialog.Builder(this).setTitle("Подключение по QR-коду").setView(content)
            .setPositiveButton("Готово", null).show()
        styleCosmicDialog(dialog)
        attachDialogSnow(dialog)
    }

    private fun showAboutDialog() {
        val dialog = AlertDialog.Builder(this).setTitle("О Dmitry Translation")
            .setMessage("Dmitry Translation передаёт изображение и звук с телефона на телевизор по локальной сети.\n\nДля подключения используйте QR-код. Устройства должны находиться в одной сети.")
            .setPositiveButton("Закрыть", null).show()
        styleCosmicDialog(dialog)
        attachDialogSnow(dialog)
    }

    private fun showTvPermissionsInfo() {
        val dialog = AlertDialog.Builder(this)
            .setTitle("Разрешения Dmitry Translation")
            .setMessage(
                "На телевизоре приложение работает как приёмник трансляции.\n\n" +
                "Сеть и Wi-Fi — необходимые системные разрешения уже объявлены в приложении и выдаются Android автоматически.\n\n" +
                "Камера — не требуется.\n" +
                "Микрофон — не требуется: звук приходит с телефона по сети.\n" +
                "Показ поверх других приложений — не требуется.\n" +
                "Уведомления — не требуются для приёма трансляции.\n\n" +
                "Экран телевизора удерживается включённым, пока приложение активно. " +
                "Если прошивка телевизора ограничивает работу в фоне, это настраивается отдельно в системных настройках и зависит от производителя."
            )
            .setPositiveButton("Понятно", null)
            .show()
        styleCosmicDialog(dialog)
        attachDialogSnow(dialog)
    }

    private fun acquireReceiverWifiLock() {
        try {
            val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            if (wifi.isWifiEnabled) {
                @Suppress("DEPRECATION")
                receiverWifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "DmitryTranslation:TV-Wifi").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("DmitryTranslation", "TV Wi-Fi lock unavailable", e)
        }
    }

    private fun releaseReceiverWifiLock() {
        try { receiverWifiLock?.let { if (it.isHeld) it.release() } } catch (e: Exception) {
            android.util.Log.w("DmitryTranslation", "TV Wi-Fi lock release failed", e)
        } finally { receiverWifiLock = null }
    }

    private fun registerDiscovery() {
        try {
            nsdManager = getSystemService(NSD_SERVICE) as NsdManager
            val service = NsdServiceInfo().apply {
                serviceName = "DmitryTranslation"
                serviceType = "_screenmirror._tcp."
                port = 8988
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) {}
                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) { android.util.Log.w("DmitryTranslation", "NSD registration failed: $errorCode") }
                override fun onServiceUnregistered(info: NsdServiceInfo) {}
                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            }
            registration = listener
            nsdManager?.registerService(service, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) { android.util.Log.w("DmitryTranslation", "Discovery unavailable", e) }
        val ip = localIpv4()
        if (ip != null) {
            try {
                val matrix = MultiFormatWriter().encode("screenmirror://$ip:8988", BarcodeFormat.QR_CODE, 420, 420)
                val pixels = IntArray(420 * 420)
                for (y in 0 until 420) for (x in 0 until 420) pixels[y * 420 + x] = if (matrix[x, y]) 0xFF07365C.toInt() else 0xFFEAFBFF.toInt()
                qrView.setImageBitmap(Bitmap.createBitmap(pixels, 420, 420, Bitmap.Config.ARGB_8888))
                status.text = "Dmitry Translation\nАдрес телевизора: $ip"
            } catch (e: Exception) { android.util.Log.w("DmitryTranslation", "QR generation failed", e) }
        }
    }

    private fun localIpv4(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList().asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList().asSequence() }
            .firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }?.hostAddress
    } catch (_: Exception) { null }

    override fun surfaceCreated(holder: SurfaceHolder) { renderSurface = holder.surface; synchronized(surfaceLock) { surfaceLock.notifyAll() } }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) { renderSurface = holder.surface }
    override fun surfaceDestroyed(holder: SurfaceHolder) { renderSurface = null }

    /** Request the highest TV mode that can display the incoming stream, preferring ~60 Hz.
     * This is a window-level hint; Android/firmware may ignore it. No global display settings are changed.
     */
    private fun applyOptimalDisplayMode(videoWidth: Int, videoHeight: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val ready = java.util.concurrent.CountDownLatch(1)
        runOnUiThread {
            try {
                val display = windowManager.defaultDisplay
                val modes = display.supportedModes
                if (modes.isNullOrEmpty()) return@runOnUiThread
                if (originalPreferredDisplayModeId == null) {
                    originalPreferredDisplayModeId = window.attributes.preferredDisplayModeId
                }
                val streamPixels = videoWidth.toLong() * videoHeight.toLong()
                val largestPixels = modes.maxOf { it.physicalWidth.toLong() * it.physicalHeight.toLong() }
                val targetPixels = if (largestPixels >= streamPixels) {
                    modes.filter { it.physicalWidth.toLong() * it.physicalHeight.toLong() >= streamPixels }
                        .maxOf { it.physicalWidth.toLong() * it.physicalHeight.toLong() }
                } else largestPixels
                val candidates = modes.filter {
                    it.physicalWidth.toLong() * it.physicalHeight.toLong() == targetPixels
                }
                val selected = candidates.minByOrNull { kotlin.math.abs(it.refreshRate - 60f) } ?: return@runOnUiThread
                requestedDisplayModeId = selected.modeId
                val attributes = window.attributes
                if (attributes.preferredDisplayModeId != selected.modeId) {
                    attributes.preferredDisplayModeId = selected.modeId
                    window.attributes = attributes
                }
                android.util.Log.i("DmitryTranslation", "Display modes: " + modes.joinToString { "${it.physicalWidth}x${it.physicalHeight}@${it.refreshRate}Hz(id=${it.modeId})" })
                android.util.Log.i("DmitryTranslation", "Requested TV display mode ${selected.physicalWidth}x${selected.physicalHeight}@${selected.refreshRate}Hz for stream ${videoWidth}x${videoHeight}")
            } catch (e: Exception) {
                android.util.Log.w("DmitryTranslation", "Automatic TV display mode selection unavailable; keeping current mode", e)
            } finally {
                ready.countDown()
            }
        }
        try { ready.await(3, java.util.concurrent.TimeUnit.SECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }

    /** Restore only this Activity window's previous preference; never write global display settings. */
    private fun restorePreferredDisplayMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val original = originalPreferredDisplayModeId ?: return
        try {
            val attributes = window.attributes
            if (attributes.preferredDisplayModeId != original) {
                attributes.preferredDisplayModeId = original
                window.attributes = attributes
            }
            android.util.Log.i("DmitryTranslation", "Restored original TV display mode preference: $original")
        } catch (e: Exception) {
            android.util.Log.w("DmitryTranslation", "Could not restore original TV display mode preference", e)
        } finally {
            originalPreferredDisplayModeId = null
            requestedDisplayModeId = null
        }
    }

    private fun fitSurfaceToAspect(videoWidth: Int, videoHeight: Int) {
        val applyFit: () -> Unit = {
            val screenWidth = rootLayout.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val screenHeight = rootLayout.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
            // Normal mirroring reserves the side bands; cinema mode uses the complete TV viewport.
            val density = resources.displayMetrics.density
            val sideInset = if (streamActive && !cinemaMode) (202 * density).toInt() else 0
            val topInset = if (streamActive && !cinemaMode) (74 * density).toInt() else 0
            val usableWidth = (screenWidth - sideInset * 2).coerceAtLeast(2)
            val usableHeight = (screenHeight - topInset).coerceAtLeast(2)
            val scale = minOf(
                usableWidth.toFloat() / videoWidth.toFloat(),
                usableHeight.toFloat() / videoHeight.toFloat()
            )
            val fittedWidth = (videoWidth * scale).toInt().coerceAtLeast(2)
            val fittedHeight = (videoHeight * scale).toInt().coerceAtLeast(2)
            surfaceView.holder.setFixedSize(videoWidth, videoHeight)
            val videoGravity = if (cinemaMode) Gravity.CENTER else Gravity.TOP or Gravity.CENTER_HORIZONTAL
            surfaceView.layoutParams = FrameLayout.LayoutParams(fittedWidth, fittedHeight, videoGravity).apply {
                leftMargin = sideInset
                rightMargin = sideInset
                topMargin = topInset
            }
        }
        // Avoid posting to, then blocking, the main thread when a TV layout change triggers this method.
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyFit()
        } else {
            val ready = java.util.concurrent.CountDownLatch(1)
            runOnUiThread {
                try { applyFit() } finally { ready.countDown() }
            }
            try { ready.await(3, java.util.concurrent.TimeUnit.SECONDS) }
            catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
    }

    private fun awaitSurface(): Surface? {
        synchronized(surfaceLock) {
            var remaining = 20000L
            while (alive.get() && (renderSurface == null || renderSurface?.isValid != true) && remaining > 0) {
                val before = System.currentTimeMillis()
                surfaceLock.wait(remaining)
                remaining -= (System.currentTimeMillis() - before).coerceAtLeast(1)
            }
            return renderSurface?.takeIf { it.isValid }
        }
    }

    private fun listenControl() {
        try {
            controlServer = ServerSocket(8989)
            while (alive.get()) {
                val peer = controlServer!!.accept().apply { keepAlive = true; tcpNoDelay = true }
                Thread({
                    peer.use { s ->
                        val input = DataInputStream(s.getInputStream())
                        while (alive.get()) {
                            when (input.readInt()) {
                                7 -> setCinemaMode(true)
                                8 -> setCinemaMode(false)
                                2 -> { audioEnabled = true; runOnUiThread { if (activityVisible) status.text = "DmitryTranslation\nЗвук включён" } }
                                3 -> { audioEnabled = false; runOnUiThread { if (activityVisible) status.text = "DmitryTranslation\nЗвук выключен" } }
                                4 -> { videoPaused = false; runOnUiThread { if (activityVisible) { pausedLayer.visibility = View.GONE; status.visibility = View.GONE } } }
                                5 -> { videoPaused = true; runOnUiThread { if (activityVisible) { pausedLayer.visibility = View.VISIBLE; status.visibility = View.GONE } } }
                                6 -> {
                                    val level = input.readInt().coerceIn(0, 100)
                                    runOnUiThread { updatePhoneBattery(level) }
                                }
                            }
                        }
                    }
                }, "screenmirror-control-client").start()
            }
        } catch (e: Exception) { if (alive.get()) android.util.Log.e("DmitryTranslation", "control listener", e) }
    }

    private fun setCinemaMode(enabled: Boolean) {
        if (cinemaMode == enabled) return
        cinemaMode = enabled
        runOnUiThread { updateStreamingChrome() }
        val width = lastVideoWidth
        val height = lastVideoHeight
        if (width > 1 && height > 1) fitSurfaceToAspect(width, height)
        android.util.Log.i("DmitryTranslation", "Cinema mode " + (if (enabled) "enabled" else "disabled") + "; TV viewport=" + rootLayout.width + "x" + rootLayout.height)
    }

    private fun updatePhoneBattery(level: Int) {
        if (::phoneBatteryStatus.isInitialized) phoneBatteryStatus.setLevel(level)
    }

    private fun updateRemoteBattery() {
        if (!::remoteBatteryStatus.isInitialized) return
        val capacity = try {
            if (Build.VERSION.SDK_INT < 31) null else {
                val manager = getSystemService(INPUT_SERVICE) as? android.hardware.input.InputManager
                val devices = manager?.inputDeviceIds?.asSequence()
                    ?.mapNotNull { id -> manager.getInputDevice(id) }
                    ?.filter { !it.isVirtual }
                    ?.toList().orEmpty()
                android.util.Log.d("DmitryTranslation", "Checking remote/input battery on: " +
                    devices.joinToString { "${it.name} (sources=${it.sources})" })
                devices.asSequence().mapNotNull { device ->
                    try {
                        val state = device.javaClass.getMethod("getBatteryState").invoke(device) ?: return@mapNotNull null
                        val present = state.javaClass.getMethod("isPresent").invoke(state) as? Boolean ?: false
                        if (!present) return@mapNotNull null
                        val value = state.javaClass.getMethod("getCapacity").invoke(state) as? Float
                        value?.takeIf { it >= 0f }?.let { (it * 100f).toInt().coerceIn(0, 100) }
                    } catch (e: Exception) {
                        android.util.Log.d("DmitryTranslation", "Battery unavailable for ${device.name}: ${e.message}")
                        null
                    }
                }.firstOrNull()
            }
        } catch (e: Exception) {
            android.util.Log.d("DmitryTranslation", "Remote battery information unavailable: ${e.message}")
            null
        }
        remoteBatteryStatus.setLevel(capacity)
    }

    private fun listenVideo() {        try {
            server = ServerSocket(8988)
            while (alive.get()) {
                val client = server!!.accept().apply { keepAlive = true; tcpNoDelay = true }
                cinemaMode = false
                streamActive = true
                runOnUiThread {
                    updateStreamingChrome()
                    backgroundView.visibility = View.VISIBLE
                    backgroundShade.visibility = View.VISIBLE
                    surfaceView.visibility = View.VISIBLE
                    if (activityVisible) { pairingPanel.visibility = View.GONE; status.visibility = View.GONE }
                }
                handle(client)
            }
        } catch (e: Exception) { if (alive.get()) runOnUiThread { if (activityVisible) status.text = "Не удалось запустить приём. Перезапустите DmitryTranslation." } }
        finally { try { server?.close() } catch (_: Exception) {} }
    }

    private fun handle(peer: Socket) {
        peer.use { socket ->
            var codec: MediaCodec? = null
            try {
                socket.tcpNoDelay = true
                val input = DataInputStream(socket.getInputStream())
                val width = input.readInt()
                val height = input.readInt()
                lastVideoWidth = width
                lastVideoHeight = height
                require(width in 2..3840 && height in 2..2160)
                applyOptimalDisplayMode(width, height)
                val sps = readPacket(input)
                val pps = readPacket(input)
                fitSurfaceToAspect(width, height)
                val surface = awaitSurface() ?: throw IllegalStateException("Поверхность ТВ не готова")
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    if (Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                    setByteBuffer("csd-0", ByteBuffer.wrap(sps))
                    setByteBuffer("csd-1", ByteBuffer.wrap(pps))
                }
                codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                decoder = codec
                codec.configure(format, surface, null, 0)
                codec.start()
                runOnUiThread { status.visibility = View.GONE }
                val info = MediaCodec.BufferInfo()
                while (alive.get() && !socket.isClosed) {
                    val packet = readPacket(input)
                    val ix = codec.dequeueInputBuffer(10000)
                    if (ix >= 0) {
                        val buffer = codec.getInputBuffer(ix) ?: throw IllegalStateException("Видеодекодер недоступен")
                        buffer.clear()
                        require(packet.size <= buffer.remaining())
                        buffer.put(packet)
                        codec.queueInputBuffer(ix, 0, packet.size, System.nanoTime() / 1000, 0)
                    }
                    var out = codec.dequeueOutputBuffer(info, 0)
                    while (out >= 0) {
                        codec.releaseOutputBuffer(out, !videoPaused)
                        out = codec.dequeueOutputBuffer(info, 0)
                    }
                }
            } catch (e: Exception) {
                streamActive = false
                runOnUiThread { updateStreamingChrome() }
                if (alive.get()) runOnUiThread {
                    if (activityVisible) {
                        backgroundView.visibility = View.VISIBLE
                        backgroundShade.visibility = View.VISIBLE
                        surfaceView.visibility = View.GONE
                        pairingPanel.visibility = View.VISIBLE
                        status.visibility = View.VISIBLE
                        status.text = "Соединение завершено. Ожидание телефона…"
                    }
                }
            } finally {
                streamActive = false
                cinemaMode = false
                runOnUiThread { updateStreamingChrome(); restorePreferredDisplayMode() }
                try { codec?.stop() } catch (_: Exception) {}
                try { codec?.release() } catch (_: Exception) {}
                if (decoder === codec) decoder = null
                if (alive.get()) runOnUiThread { if (activityVisible) {
                    backgroundView.visibility = View.VISIBLE
                    backgroundShade.visibility = View.VISIBLE
                    surfaceView.visibility = View.GONE
                    pairingPanel.visibility = View.VISIBLE
                    status.visibility = View.VISIBLE
                    status.text = "DmitryTranslation\nОжидание подключения телефона…"
                } }
            }
        }
    }

    private fun listenAudio() {
        try {
            audioServer = ServerSocket(8990)
            while (alive.get()) {
                val peer = audioServer!!.accept().apply { keepAlive = true; tcpNoDelay = true }
                Thread({ decodeAudio(peer) }, "screenmirror-audio-client").start()
            }
        } catch (e: Exception) { if (alive.get()) android.util.Log.e("DmitryTranslation", "audio listener", e) }
    }

    private fun decodeAudio(peer: Socket) {
        var codec: MediaCodec? = null
        var track: AudioTrack? = null
        try {
            peer.use { socket ->
                socket.tcpNoDelay = true
                val input = DataInputStream(socket.getInputStream())
                val sampleRate = input.readInt()
                val channels = input.readInt()
                val audioCsdSize = input.readInt()
                require(audioCsdSize in 0..4096)
                val audioCsd = ByteArray(audioCsdSize).also { if (audioCsdSize > 0) input.readFully(it) }
                require(sampleRate in 8000..96000 && channels in 1..2)
                val channelOut = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
                val min = AudioTrack.getMinBufferSize(sampleRate, channelOut, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(8192)
                track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate).setChannelMask(channelOut).build())
                    .setBufferSizeInBytes(min * 2).setTransferMode(AudioTrack.MODE_STREAM).build()
                val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, android.media.MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    if (audioCsd.isNotEmpty()) setByteBuffer("csd-0", ByteBuffer.wrap(audioCsd))
                }
                codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                codec.configure(format, null, null, 0)
                codec.start()
                track.play()
                val info = MediaCodec.BufferInfo()
                while (alive.get() && !socket.isClosed) {
                    val size = input.readInt()
                    require(size in 1..65536)
                    val packet = ByteArray(size)
                    input.readFully(packet)
                    val ix = codec.dequeueInputBuffer(10000)
                    if (ix >= 0) {
                        val buf = codec.getInputBuffer(ix)!!
                        buf.clear()
                        buf.put(packet)
                        codec.queueInputBuffer(ix, 0, packet.size, System.nanoTime() / 1000, 0)
                    }
                    var out = codec.dequeueOutputBuffer(info, 0)
                    while (out >= 0) {
                        val pcm = codec.getOutputBuffer(out)
                        if (pcm != null && info.size > 0 && audioEnabled) {
                            val bytes = ByteArray(info.size)
                            pcm.position(info.offset)
                            pcm.limit(info.offset + info.size)
                            pcm.get(bytes)
                            track.write(bytes, 0, bytes.size)
                        }
                        codec.releaseOutputBuffer(out, false)
                        out = codec.dequeueOutputBuffer(info, 0)
                    }
                }
            }
        } catch (e: Exception) { if (alive.get()) android.util.Log.w("DmitryTranslation", "Audio stream ended: ${e.message}") }
        finally {
            try { track?.pause(); track?.flush(); track?.release() } catch (_: Exception) {}
            try { codec?.stop(); codec?.release() } catch (_: Exception) {}
        }
    }

    private fun readPacket(input: DataInputStream): ByteArray {
        val size = input.readInt()
        require(size in 1..8_000_000) { "Некорректный размер пакета" }
        return ByteArray(size).also { input.readFully(it) }
    }

    override fun onDestroy() {
        statusHandler.removeCallbacks(statusTicker)
        statusHandler.removeCallbacks(remoteBatteryTicker)
        restorePreferredDisplayMode()
        releaseReceiverWifiLock()
        alive.set(false)
        synchronized(surfaceLock) { surfaceLock.notifyAll() }
        try { server?.close(); controlServer?.close(); audioServer?.close() } catch (_: Exception) {}
        notificationServer?.stop()
        try { nsdManager?.unregisterService(registration) } catch (_: Exception) {}
        try { decoder?.stop(); decoder?.release() } catch (_: Exception) {}
        decoder = null
        super.onDestroy()
    }
}
