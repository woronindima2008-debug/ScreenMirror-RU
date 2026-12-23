package ru.screenmirror.sender

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import com.google.zxing.integration.android.IntentIntegrator

import ru.screenmirror.snow.SnowfallView

class MainActivity : Activity() {
    private lateinit var address: EditText
    private lateinit var status: TextView
    private val projectionRequest = 4102
    private val overlayRequest = 4103
    private val audioPermissionRequest = 4104
    private val notificationPermissionRequest = 4105
    private val cameraPermissionRequest = 4106
    private val panelMicPermissionRequest = 4107
    private val panelNotificationPermissionRequest = 4108
    private val panelOverlaySettingsRequest = 4109
    private val panelPowerSettingsRequest = 4110
    private var notificationPermissionHandled = false
    private var pendingQrLaunch = false
    private var permissionPanelReturn = false
    private var permissionsDialog: AlertDialog? = null
    private var discovery: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private fun applyFrostText(view: android.view.View) {
        if (view is TextView) {
            view.paint.shader = android.graphics.LinearGradient(
                0f, 0f, 0f, (view.textSize.coerceAtLeast(12f) * 1.35f),
                intArrayOf(0xFFFFFFFF.toInt(), 0xFF73DFFF.toInt(), 0xFFEAFBFF.toInt()),
                null, android.graphics.Shader.TileMode.CLAMP
            )
            view.setShadowLayer(2.2f, 0f, 0f, 0x7738C8FF)
            view.invalidate()
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) applyFrostText(view.getChildAt(index))
        }
    }

    private fun attachDialogSnow(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawableResource(R.drawable.connection_photo_background)
        val decor = dialog.window?.decorView as? ViewGroup ?: return
        applyFrostText(decor)
        decor.addView(SnowfallView(this), ViewGroup.LayoutParams(-1, -1))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        fun emberSurface(radius: Float = 18f, fill: Int = 0xEE0B1C35.toInt()) = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xF5153454.toInt(), fill, 0xF5061226.toInt())
        ).apply { cornerRadius = radius * resources.displayMetrics.density; setStroke((1.5f * resources.displayMetrics.density).toInt(), 0xFF31C8FF.toInt()) }
        fun emberButton(label: String, action: () -> Unit) = Button(this).apply {
            text = label
            setTextColor(0xFFE7F7FF.toInt())
            textSize = 15f
            isAllCaps = false
            isFocusable = true
            isFocusableInTouchMode = false
            backgroundTintList = null
            stateListAnimator = null
            setPadding(pad, pad / 2, pad, pad / 2)
            fun focusBackground(focused: Boolean) = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                if (focused) intArrayOf(0xFF3B270F.toInt(), 0xFF153B61.toInt(), 0xFF07152C.toInt())
                else intArrayOf(0xFF153454.toInt(), 0xFF102947.toInt(), 0xFF061226.toInt())
            ).apply {
                cornerRadius = 14f * resources.displayMetrics.density
                setStroke(
                    ((if (focused) 4f else 1.5f) * resources.displayMetrics.density).toInt(),
                    if (focused) 0xFFFFA52E.toInt() else 0xFF31C8FF.toInt()
                )
            }
            fun applyFocus(focused: Boolean) {
                background = focusBackground(focused)
                setTextColor(if (focused) 0xFFFFFFFF.toInt() else 0xFFE7F7FF.toInt())
                scaleX = if (focused) 1.025f else 1f
                scaleY = if (focused) 1.025f else 1f
                elevation = (if (focused) 12f else 5f) * resources.displayMetrics.density
            }
            applyFocus(false)
            setOnFocusChangeListener { _, focused -> applyFocus(focused) }
            setOnClickListener { action() }
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            background = emberSurface(24f, 0xEE07162C.toInt())
            elevation = 12f
        }
        layout.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.profile_photo)
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            contentDescription = "Фотография владельца приложения"
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 16 * resources.displayMetrics.density
                setStroke((2 * resources.displayMetrics.density).toInt(), 0xFF38C8FF.toInt())
            }
            clipToOutline = true
            elevation = 8f
        }, LinearLayout.LayoutParams((104 * resources.displayMetrics.density).toInt(), (104 * resources.displayMetrics.density).toInt()).apply {
            bottomMargin = (10 * resources.displayMetrics.density).toInt()
        })
        layout.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.astronaut_mark)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            contentDescription = "Астронавт Dmitry Translation"
        }, LinearLayout.LayoutParams((104 * resources.displayMetrics.density).toInt(), (104 * resources.displayMetrics.density).toInt()))
        layout.addView(TextView(this).apply {
            text = "✦ Dmitry Translation"
            textSize = 28f
            setTextColor(0xFFE7F7FF.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        }, ViewGroup.LayoutParams(-1, -2))
        layout.addView(TextView(this).apply {
            text = "ASTRONAUT LINK  •  БЕСПРОВОДНАЯ ПЕРЕДАЧА"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFF8DE8FF.toInt())
            setPadding(0, pad, 0, pad)
        })
        layout.addView(emberButton("Разрешения и работа в фоне") { showPermissionsPanel() },
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = pad / 2 })
        address = EditText(this).apply {
            setTextColor(0xFFE7F7FF.toInt())
            setHintTextColor(0xFF9BCFE8.toInt())
            background = emberSurface(12f, 0xFF0B1C35.toInt())
            setPadding(pad / 2, pad / 2, pad / 2, pad / 2)
            hint = "IP-адрес телевизора"
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        layout.addView(address, ViewGroup.LayoutParams(-1, -2))
        layout.addView(emberButton("Найти телевизор автоматически") { discoverTv() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = pad / 2 })
        layout.addView(emberButton("Сканировать QR-код") {
                // Let JourneyApps CaptureActivity own the first-run camera permission flow.
                // This is the scanner path used by the earlier working builds.
                launchQrScanner()
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = pad / 2 })
        layout.addView(emberButton("Начать трансляцию") {
                if (address.text.toString().trim().isBlank()) {
                    status.text = "Укажите IP или найдите телевизор автоматически"
                    return@emberButton
                }
                // Overlay permission controls only the floating control; it must not block screen mirroring.
                continueToCapture()
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = pad / 2 })
        status = TextView(this).apply {
            text = "Готово к подключению"
            textSize = 14f
            setTextColor(0xFF8DE8FF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, pad, 0, 0)
        }
        layout.addView(status)
        layout.addView(TextView(this).apply {
            text = "Создатель приложения — Дмитрий Воронин"
            textSize = 12f
            setTextColor(0xFF8DE8FF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, (10 * resources.displayMetrics.density).toInt(), 0, (4 * resources.displayMetrics.density).toInt())
        }, ViewGroup.LayoutParams(-1, -2))
        val root = android.widget.FrameLayout(this).apply { clipChildren = true; clipToPadding = true }
        val backdrop = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.cosmic_photo_background)
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        }
        root.addView(backdrop, android.widget.FrameLayout.LayoutParams(-1, -1))
        root.addView(android.view.View(this).apply { setBackgroundColor(0x66000000.toInt()) }, android.widget.FrameLayout.LayoutParams(-1, -1))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipChildren = true
            clipToPadding = true
            setPadding(pad / 2, pad / 2, pad / 2, pad / 2)
            isVerticalScrollBarEnabled = false
            addView(layout, android.widget.FrameLayout.LayoutParams(-1, -2).apply {
                setMargins(pad / 2, pad / 2, pad / 2, pad / 2)
            })
        }
        root.addView(scroll, android.widget.FrameLayout.LayoutParams(-1, -1))
        val snowfall = SnowfallView(this).apply {
            isClickable = false
            isLongClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(snowfall, android.widget.FrameLayout.LayoutParams(-1, -1))
        applyFrostText(root)
        setContentView(root)
        layout.post { layout.getChildAt(4)?.requestFocus() }
        root.post { showPreviousCrashReport() }
    }



    private fun showPreviousCrashReport() {
        val reportFile = java.io.File(filesDir, "last_crash.txt")
        if (!reportFile.isFile) return
        val report = try { reportFile.readText() } catch (_: Exception) { return }
        AlertDialog.Builder(this)
            .setTitle("Сохранён отчёт о предыдущем вылете")
            .setMessage("Это поможет точно определить причину сбоя QR-сканера. Нажмите «Копировать отчёт» и отправьте скопированный текст сюда.")
            .setPositiveButton("Копировать отчёт") { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Dmitry Translation crash report", report))
                android.widget.Toast.makeText(this, "Отчёт скопирован. Вставьте его в чат.", android.widget.Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Позже", null)
            .show()
    }

    private fun launchQrScanner() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            status.text = "На этом устройстве нет камеры для сканирования QR-кода."
            return
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pendingQrLaunch = true
            requestPermissions(arrayOf(Manifest.permission.CAMERA), cameraPermissionRequest)
            return
        }
        try {
            // Explicitly use the scanner bundled in JourneyApps; never delegate to an external ZXing app.
            IntentIntegrator(this)
                .setCaptureActivity(DmitryQrCaptureActivity::class.java)
                .setDesiredBarcodeFormats(listOf("QR_CODE"))
                .setPrompt("Наведите камеру на QR-код телевизора")
                .setBeepEnabled(false)
                .setOrientationLocked(false)
                .initiateScan()
        } catch (e: Exception) {
            pendingQrLaunch = false
            android.util.Log.e("DmitryTranslation", "QR scanner unavailable: embedded scanner launch failed", e)
            status.text = "Не удалось открыть камеру. Проверьте разрешение и повторите попытку."
        }
    }

    private fun openSystemSettings(intent: Intent, requestCode: Int? = null) {
        try {
            if (intent.resolveActivity(packageManager) == null) {
                android.widget.Toast.makeText(this, "Эти системные настройки недоступны на данном устройстве. Для телевизора установите ТВ-версию приёмника.", android.widget.Toast.LENGTH_LONG).show()
                return
            }
            if (requestCode == null) startActivity(intent) else startActivityForResult(intent, requestCode)
        } catch (e: Exception) {
            android.util.Log.w("DmitryTranslation", "Cannot open system settings: ${intent.action}", e)
            android.widget.Toast.makeText(this, "Не удалось открыть системные настройки на данном устройстве.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun dismissPermissionsPanelForExternalAction() {
        permissionsDialog?.dismiss()
        permissionsDialog = null
    }

    private fun showPermissionsPanel() {
        dismissPermissionsPanelForExternalAction()
        val density = resources.displayMetrics.density
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * density).toInt(), (12 * density).toInt(), (18 * density).toInt(), (12 * density).toInt())
        }
        fun addRow(title: String, description: String, granted: Boolean, actionLabel: String, action: () -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((12 * density).toInt(), (9 * density).toInt(), (12 * density).toInt(), (9 * density).toInt())
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 12 * density
                    setColor(0xFF102947.toInt())
                    setStroke((1 * density).toInt(), 0xFF31C8FF.toInt())
                }
            }
            card.addView(TextView(this).apply {
                text = "$title  •  " + if (granted) "РАЗРЕШЕНО" else "ТРЕБУЕТСЯ"
                textSize = 15f
                setTextColor(if (granted) 0xFF8DE8FF.toInt() else 0xFFFFD18A.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            card.addView(TextView(this).apply {
                text = description
                textSize = 12f
                setTextColor(0xFFD4E9F7.toInt())
                setPadding(0, (3 * density).toInt(), 0, (5 * density).toInt())
            })
            card.addView(Button(this).apply {
                text = if (granted) "Настройки" else actionLabel
                isAllCaps = false
                setOnClickListener { action() }
            })
            content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (8 * density).toInt() })
        }
        val camera = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notifications = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val overlay = Settings.canDrawOverlays(this)
        val power = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            (getSystemService(POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(packageName)
        } else true
        addRow("Камера", "Нужна только для сканирования QR-кода телевизора.", camera, "Разрешить") {
            if (!camera) {
                permissionPanelReturn = true
                dismissPermissionsPanelForExternalAction()
                requestPermissions(arrayOf(Manifest.permission.CAMERA), cameraPermissionRequest)
            } else openSystemSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        addRow("Микрофон", "Нужен для передачи звука вместе с изображением.", mic, "Разрешить") {
            if (!mic) {
                permissionPanelReturn = true
                dismissPermissionsPanelForExternalAction()
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), panelMicPermissionRequest)
            } else openSystemSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        addRow("Уведомления", "Нужны для видимого уведомления активной трансляции (Android 13+).", notifications, "Разрешить") {
            if (Build.VERSION.SDK_INT >= 33 && !notifications) {
                permissionPanelReturn = true
                dismissPermissionsPanelForExternalAction()
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), panelNotificationPermissionRequest)
            } else openSystemSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
        val listenerEnabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")?.contains(packageName) == true
        addRow("Уведомления на телевизоре", "Разрешите доступ к уведомлениям, чтобы показывать их на ТВ. Удаление на ТВ не удаляет уведомление с телефона.", listenerEnabled, "Открыть настройки") {
            permissionPanelReturn = true
            dismissPermissionsPanelForExternalAction()
            openSystemSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), panelPowerSettingsRequest)
        }
        addRow("Плавающая кнопка", "Разрешение на отображение поверх других приложений.", overlay, "Включить") {
            permissionPanelReturn = true
            dismissPermissionsPanelForExternalAction()
            openSystemSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")), panelOverlaySettingsRequest)
        }
        addRow("Работа в фоне", "Исключение из оптимизации батареи может помочь прошивке не останавливать трансляцию. Это не гарантирует обход ограничений производителя.", power, "Настроить") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                permissionPanelReturn = true
                dismissPermissionsPanelForExternalAction()
                openSystemSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), panelPowerSettingsRequest)
            }
        }
        content.addView(TextView(this).apply {
            text = "Автозапуск и дополнительные ограничения фона зависят от производителя телефона. Если прошивка предлагает отдельные настройки автозапуска или фоновой активности, их нужно разрешить вручную. Приложение не может включить их без вашего участия."
            textSize = 12f
            setTextColor(0xFFD4E9F7.toInt())
            setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
        })
        addRow("Захват экрана", "Android отдельно спрашивает подтверждение перед каждой новой сессией трансляции.", false, "Понятно") {
            val dialog = android.app.AlertDialog.Builder(this).setMessage("Это системное подтверждение нельзя выдать заранее. Оно появится, когда вы нажмёте «Начать трансляцию».").setPositiveButton("Понятно", null).show()
            attachDialogSnow(dialog)
        }
        val scroll = ScrollView(this).apply { addView(content) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Разрешения Dmitry Translation")
            .setView(scroll)
            .setPositiveButton("Готово", null)
            .show()
        permissionsDialog = dialog
        dialog.setOnDismissListener { if (permissionsDialog === dialog) permissionsDialog = null }
        attachDialogSnow(dialog)
    }

    private fun discoverTv() {
        try {
            discovery = getSystemService(NSD_SERVICE) as NsdManager
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(type: String) {
                    runOnUiThread { status.text = "Поиск DmitryTranslation в сети…" }
                }
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (service.serviceType.contains("_screenmirror._tcp")) {
                        discovery?.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                                runOnUiThread { status.text = "Не удалось определить адрес телевизора" }
                            }
                            @Suppress("DEPRECATION")
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                val host = info.host?.hostAddress
                                if (!host.isNullOrBlank()) runOnUiThread {
                                    address.setText(host)
                                    status.text = "Телевизор найден: $host"
                                }
                            }
                        })
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onStartDiscoveryFailed(type: String, errorCode: Int) {
                    runOnUiThread { status.text = "Ошибка поиска телевизора" }
                    try { discovery?.stopServiceDiscovery(this) } catch (_: Exception) {}
                }
                override fun onStopDiscoveryFailed(type: String, errorCode: Int) {}
                override fun onDiscoveryStopped(type: String) {}
            }
            discoveryListener = listener
            discovery?.discoverServices("_screenmirror._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            status.text = "Автопоиск недоступен. Можно ввести IP вручную."
        }
    }

    @Deprecated("Activity result API retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val scan = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (scan != null) {
            if (scan.contents?.startsWith("screenmirror://") == true) {
                val hostPort = scan.contents.removePrefix("screenmirror://")
                val host = hostPort.substringBefore(":").trim()
                if (host.isNotEmpty()) {
                    address.setText(host)
                    status.text = "Телевизор выбран. Запрашиваем разрешение на трансляцию…"
                    continueToCapture()
                } else {
                    status.text = "QR-код не содержит адрес телевизора"
                }
            } else if (scan.contents != null) status.text = "Это не QR-код DmitryTranslation"
            return
        }
        if (requestCode == panelOverlaySettingsRequest || requestCode == panelPowerSettingsRequest) {
            if (permissionPanelReturn) { permissionPanelReturn = false; showPermissionsPanel() }
        } else if (requestCode == overlayRequest) {
            if (Settings.canDrawOverlays(this)) continueToCapture()
            else status.text = "Для плавающей панели разрешите показ поверх других приложений."
        } else if (requestCode == projectionRequest && resultCode == RESULT_OK && data != null) {
            val service = Intent(this, MirrorService::class.java).apply {
                putExtra("ip", address.text.toString().trim())
                putExtra("resultCode", resultCode)
                putExtra("projectionData", data)
            }
            startForegroundService(service)
            status.text = "Запуск DmitryTranslation…"
        } else if (requestCode == projectionRequest) status.text = "Разрешение на трансляцию не выдано."
    }

    private fun continueToCapture() {
        if (Build.VERSION.SDK_INT >= 33 && !notificationPermissionHandled &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), notificationPermissionRequest)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), audioPermissionRequest)
        } else requestCapture()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == cameraPermissionRequest) {
            if (permissionPanelReturn) {
                permissionPanelReturn = false
                showPermissionsPanel()
            } else if (pendingQrLaunch) {
                pendingQrLaunch = false
                if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                    launchQrScanner()
                } else {
                    status.text = if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                        "Для сканирования QR-кода нужно разрешить доступ к камере."
                    } else {
                        "Доступ к камере запрещён. Разрешите его в настройках приложения."
                    }
                }
            }
        } else if (requestCode == panelMicPermissionRequest || requestCode == panelNotificationPermissionRequest) {
            if (permissionPanelReturn) { permissionPanelReturn = false; showPermissionsPanel() }
        } else if (requestCode == notificationPermissionRequest) {
            notificationPermissionHandled = true
            if (grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
                status.text = "Уведомления не разрешены: Android может скрывать уведомление трансляции."
            }
            continueToCapture()
        } else if (requestCode == audioPermissionRequest) {
            if (grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
                status.text = "Доступ к звуку не выдан: трансляция продолжится без звука."
            }
            requestCapture()
        }
    }

    private fun requestCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), projectionRequest)
    }

    override fun onDestroy() {
        try { discoveryListener?.let { discovery?.stopServiceDiscovery(it) } } catch (_: Exception) {}
        super.onDestroy()
    }
}
