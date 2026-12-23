#!/usr/bin/env python3
"""Release guardrails for the agreed Dmitry Translation phone/TV feature set.

These checks are intentionally structural: they catch accidental omissions in
source/resources before APK creation. They do not replace device-level testing.
"""
from pathlib import Path
import hashlib
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ANDROID = "{http://schemas.android.com/apk/res/android}"
errors = []

def read(path):
    p = ROOT / path
    if not p.is_file():
        errors.append(f"Missing required file: {path}")
        return ""
    return p.read_text(encoding="utf-8")

def require(condition, message):
    if not condition:
        errors.append(message)

def xml(path):
    raw = read(path)
    if not raw:
        return None
    try:
        return ET.fromstring(raw)
    except ET.ParseError as exc:
        errors.append(f"Invalid XML {path}: {exc}")
        return None

# Both variants must declare their expected entry points and share the snowfall implementation.
for module in ("sender", "receiver"):
    manifest = xml(f"{module}/src/main/AndroidManifest.xml")
    require(manifest is not None, f"{module}: Android manifest must parse")
    if manifest is not None:
        app = manifest.find("application")
        require(app is not None, f"{module}: application element missing")
        if app is not None:
            require(app.get(ANDROID + "label") == "Dmitry Translation",
                    f"{module}: application label changed")
        activities = manifest.findall("./application/activity")
        activity = next((candidate for candidate in activities
                         if any(e.get(ANDROID + "name") == "android.intent.category.LAUNCHER"
                                for intent_filter in candidate.findall("intent-filter")
                                for e in intent_filter.findall("category"))), None)
        require(activity is not None, f"{module}: launcher activity missing")
        if activity is not None:
            cats = [e.get(ANDROID + "name") for f in activity.findall("intent-filter")
                    for e in f.findall("category")]
            expected = "android.intent.category.LAUNCHER"
            require(expected in cats, f"{module}: launcher category missing")
            if module == "receiver":
                require("android.intent.category.LEANBACK_LAUNCHER" in cats,
                        "TV: LEANBACK_LAUNCHER category missing")
                require(app is not None and app.get(ANDROID + "banner") == "@drawable/tv_banner_cosmic",
                        "TV: application banner resource missing")
                require(activity.get(ANDROID + "banner") == "@drawable/tv_banner_cosmic",
                        "TV: activity banner resource missing")

snow_sender = read("sender/src/main/java/ru/screenmirror/snow/SnowfallView.kt")
snow_receiver = read("receiver/src/main/java/ru/screenmirror/snow/SnowfallView.kt")
require(bool(snow_sender) and snow_sender == snow_receiver,
        "Phone and TV must use the same snowfall implementation")
require("postInvalidateDelayed(66L)" in snow_sender and "List(14)" in snow_sender and "(34f + random.nextFloat() * 22f)" in snow_sender and
        "canvas.drawLine" in snow_sender and "drawCircle" not in snow_sender and
        "isClickable = false" in snow_sender and "isLongClickable = false" in snow_sender and
        "isFocusable = false" in snow_sender and "isFocusableInTouchMode = false" in snow_sender and
        "importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO" in snow_sender,
        "Snowflakes must remain low-cost and unable to intercept touch, accessibility or D-pad focus")

phone = read("sender/src/main/java/ru/screenmirror/sender/MainActivity.kt")
service = read("sender/src/main/java/ru/screenmirror/sender/MirrorService.kt")
tv = read("receiver/src/main/java/ru/screenmirror/receiver/MainActivity.kt")
notifications = read("receiver/src/main/java/ru/screenmirror/receiver/TvNotificationPanel.kt")
battery_view = read("receiver/src/main/java/ru/screenmirror/receiver/BatteryStatusView.kt")

require("SnowfallView(this)" in phone and "applyFrostText(root)" in phone,
        "Phone main screen must include snowfall and frost typography")
require("attachDialogSnow(dialog)" in phone,
        "Phone dialogs must attach decorative snowfall")
require("Создатель приложения — Дмитрий Воронин" in phone,
        "Phone creator caption missing")
for label in ("Звук", "Изображение", "Остановить"):
    require(label in service, f"Floating panel action missing: {label}")
require("Кино" not in service and "cinemaMode" not in service,
        "Phone floating panel and sender protocol must not contain cinema mode")
require("panelLabel(" in service and "addPanelRow(picture, 100)" in service and
        "Включить" in service and "Выключить" in service,
        "Phone floating panel must show full two-line labels with a wider Image button")
require("TYPE_APPLICATION_OVERLAY" in service and "FLAG_NOT_FOCUSABLE" in service,
        "Floating panel overlay behavior changed")
require("root.overlay.add(snowfall)" in service,
        "Floating panel must retain decorative snowfall without replacing its controls")
require("isFocusable = true" in phone and "setOnFocusChangeListener" in phone and
        "applyFocus(focused)" in phone,
        "Phone controls must expose a visible focus state when used with a TV remote")
require("openSystemSettings(intent" in phone and "intent.resolveActivity(packageManager)" in phone,
        "Unsupported system settings must not crash the sender app")
require("FEATURE_CAMERA_ANY" in phone and "QR scanner unavailable" in phone,
        "QR scanning must fail safely on devices without a camera")
require('implementation("androidx.core:core:1.15.0")' in read("sender/build.gradle.kts"),
        "Phone QR scanner must package AndroidX Core for JourneyApps ContextCompat at runtime")
require("IntentIntegrator(this)" in phone and
        ".setCaptureActivity(DmitryQrCaptureActivity::class.java)" in phone and
        "android:screenOrientation=\"portrait\"" in read("sender/src/main/AndroidManifest.xml") and
        "continueToCapture()" in phone and
        "pendingQrLaunch" in phone and
        "requestPermissions(arrayOf(Manifest.permission.CAMERA), cameraPermissionRequest)" in phone and
        "grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED" in phone and
        "class DmitryQrCaptureActivity : CaptureActivity()" in read("sender/src/main/java/ru/screenmirror/sender/DmitryQrCaptureActivity.kt") and
        ".DmitryQrCaptureActivity" in read("sender/src/main/AndroidManifest.xml") and
        "@style/zxing_CaptureTheme" in read("sender/src/main/AndroidManifest.xml"),
        "Phone QR scanner must request CAMERA permission and launch its explicitly registered embedded JourneyApps capture Activity")

require("SnowfallView(this)" in tv and "applyFrostText(root)" in tv,
        "TV main screen must include snowfall and frost typography")

# The photo artwork must be generated from the exact approved reference, not replaced by a blue gradient.
art_generator = read("scripts/generate_cosmic_reference_art.py")
require("generate_cosmic_reference_art.py" in read("sender/build.gradle.kts") and
        "cosmic_photo_background.png" in art_generator and
        'crop((96, 66, 286, 256))' in art_generator and
        'resize((768, 768), Image.Resampling.LANCZOS)' in art_generator and
        "launcher_icon_art.png" in art_generator and
        "draw_astronaut_emblem" not in art_generator,
        "Phone launcher icon must preserve the exact approved astronaut artwork from the menu reference")
require("generate_cosmic_reference_art.py" in read("receiver/build.gradle.kts") and
        "cosmic_photo_background.png" in read("scripts/generate_cosmic_reference_art.py") and
        "connection_photo_background.png" in read("scripts/generate_cosmic_reference_art.py") and
        "tv_banner_art.png" in read("scripts/generate_cosmic_reference_art.py") and
        "tv_banner_background.png" in read("scripts/generate_cosmic_reference_art.py") and
        "tv_banner_wordmark_art.png" in read("scripts/generate_cosmic_reference_art.py"),
        "TV artwork and frost wordmark must be generated from the approved menu reference")
require("R.drawable.cosmic_photo_background" in phone and
        "R.drawable.cosmic_photo_background" in tv,
        "Both app home screens must use the approved cosmic photograph")
require("ImageOps.fit(photo, canvas_size" in art_generator and
        "Image.Resampling.LANCZOS" in art_generator and
        (ROOT / "assets/99px_ru_wallpaper_346478_kosmonavt_v_kosmose_v_oblakah.jpg").is_file(),
        "Phone and TV backgrounds must use the approved full-resolution photograph with native aspect-ratio crops")
require("dialog.window?.setBackgroundDrawableResource(R.drawable.connection_photo_background)" in phone,
        "Phone permission dialogs must use the approved cosmic connection background")
require("clipChildren = true" in phone and "clipToPadding = true" in phone and
        "setMargins(pad / 2, pad / 2, pad / 2, pad / 2)" in phone,
        "Phone main-menu card and decorative borders must remain inside screen bounds")
require("android:hardwareAccelerated=\"true\"" in read("sender/src/main/AndroidManifest.xml"),
        "QR camera preview requires hardware acceleration")
require("sendBufferSize = 2 * 1024 * 1024" in service and
        "out.writeLong(info.presentationTimeUs)" in service and
        "input.readLong()" in tv and
        "codec.queueInputBuffer(ix, 0, packet.size, presentationTimeUs, 0)" in tv and
        "out.writeInt(bytes.size)" in service and "out.write(bytes)" in service and
        "pixels >= 1920L * 1080L -> 10_000_000" in service and
        "pixels >= 1600L * 900L -> 7_500_000" in service and
        "pixels >= 1280L * 720L -> 5_000_000" in service and
        "info.isHardwareAccelerated" in service and
        "val fpsOptions = listOf(30)" in service and
        "MediaFormat.KEY_PRIORITY, 0" in service and
        "MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR" in service,
        "Mirroring video transport must retain the stable 2 MiB length-prefixed protocol, source timestamps and higher quality bitrate tiers")
require("R.drawable.connection_photo_background" in tv,
        "TV dialogs must use the approved connection photograph")
require("@drawable/tv_banner_background" in read("receiver/src/main/res/drawable/tv_banner_cosmic.xml") and
        "@drawable/tv_banner_art" in read("receiver/src/main/res/drawable/tv_banner_cosmic.xml") and
        "@drawable/tv_banner_wordmark_art" in read("receiver/src/main/res/drawable/tv_banner_cosmic.xml"),
        "TV launcher banner must use approved photo art and readable frost lettering")
require("DejaVuSans-Bold.ttf" in art_generator and
        "fill=(255, 255, 255, 255)" in art_generator and
        "stroke_width=7" in art_generator and
        "stroke_fill=(28, 115, 176, 255)" in art_generator and
        "Strong navy outline" in art_generator and
        "Translation" in art_generator and
        '("Dmitry", 145, 230), ("Translation", 385, 190)' in art_generator,
        "TV launcher wordmark must use bold high-contrast lettering with a dark outline for downscaled readability")
for module in ("sender", "receiver"):
    icon = read(f"{module}/src/main/res/drawable/launcher_icon_cosmic.xml")
    require("@drawable/launcher_icon_art" in icon and "@drawable/astronaut_mark" not in icon,
            f"{module}: launcher icon must use the photo crop without tiny text")

require("attachDialogSnow(dialog)" in tv,
        "TV dialogs must attach decorative snowfall")
require("snowfallView.sideBandWidthDp = 128" in tv and
        "snowfallView.visibility = View.VISIBLE" in tv,
        "TV stream must retain the approved cosmic side bands and snowfall")
require("cinemaMode" not in tv and "setCinemaMode" not in tv and "Кино" not in tv,
        "TV receiver must not contain cinema mode or its control protocol")
require("val leftInset = (220 * density).toInt()" in tv and
        "val rightInset = (172 * density).toInt()" in tv and
        "params.topMargin = 0" in tv and "params.bottomMargin = 0" in tv and
        "params.gravity = Gravity.CENTER" in tv and
        "tvStatusStrip.visibility = if (visible) View.VISIBLE else View.GONE" in tv and
        "tvRightPanel.visibility = if (visible) View.VISIBLE else View.GONE" in tv,
        "TV live video must remain centered between the left clock/notifications rail and right phone-battery/profile rail")
tv_full = read("receiver/src/main/java/ru/screenmirror/receiver/MainActivity.kt")
require("val usableWidth = (screenWidth - leftInset - rightInset).coerceAtLeast(2)" in tv_full and
        "val usableHeight = screenHeight.coerceAtLeast(2)" in tv_full and
        "leftMargin = leftInset" in tv_full and "rightMargin = rightInset" in tv_full and
        "FrameLayout.LayoutParams(fittedWidth, fittedHeight, Gravity.CENTER)" in tv_full,
        "TV decoder surface must be aspect-fitted and centered in the space between the side rails")
require("params.gravity = Gravity.CENTER" in tv_full and
        "params.topMargin = 0" in tv_full and "params.bottomMargin = 0" in tv_full,
        "TV mirroring and paused layer must remain centered within the side-rail viewport without vertical inset")
require("rootLayout.addOnLayoutChangeListener" in tv_full and
        "rootLayout.post { fitSurfaceToAspect(videoWidth, videoHeight) }" in tv_full and
        "Looper.myLooper() == Looper.getMainLooper()" in tv_full,
        "TV video viewport must re-fit safely when the actual screen dimensions change")
require("Создатель приложения — Дмитрий Воронин" in tv,
        "TV creator caption missing")

# The TV shows the phone battery and a Metro-style clock with the complete local date.
# Remote-control battery is intentionally absent because the stock TV does not expose it reliably.
clock_view = read("receiver/src/main/java/ru/screenmirror/receiver/MetroNixieClockView.kt")
require("MetroNixieClockView" in tv and "tvClock.update(Date())" in tv and
        "HH:mm:ss" in clock_view and "EEEE" in clock_view and
        "drawRoundRect" in clock_view and "drawText" in clock_view and
        "0xFFFFA34B" in clock_view and
        "desiredWidth = (230f * density)" in clock_view and
        "desiredHeight = (76f * density)" in clock_view and
        "val tubeCenterY = (21f + 66f) / 2f" in clock_view,
        "TV must display the compact Metro 2033 Nixie clock with seconds and full date in the left side rail")
require("phoneBatteryStatus" in tv and "remoteBatteryStatus" not in tv and
        "remoteBatteryTicker" not in tv and "updateRemoteBattery" not in tv,
        "TV must show phone battery only and completely omit unavailable remote battery")
require("drawRect(left, top" in tv and "matrix.width" in tv and
        "0xFFFFFFFF.toInt()" in tv and "0xFF064B78.toInt()" in tv and
        "D M T   •   METRO LINK" not in tv,
        "TV pairing QR must retain high-contrast icy white-blue square modules without the unwanted Metro Link heading")
require("R.drawable.profile_photo" in tv and "Фотография создателя приложения" in tv and
        "FrameLayout.LayoutParams((176 * density).toInt(), -1, Gravity.END)" in tv and
        "(194 * density).toInt()" in tv,
        "TV main menu must show a large full-height creator portrait on the right without covering menu content")
require("pendingQrLaunch" in phone and
        "setCaptureActivity(DmitryQrCaptureActivity::class.java)" in phone and
        "if (requestCode == cameraPermissionRequest)" in phone,
        "Phone QR scanner must resume safely after the runtime camera permission result")
require("writeInt(6)" in service and "BatteryManager.EXTRA_LEVEL" in service and
        "6 ->" in tv,
        "Phone battery percentage must be sent to the TV during mirroring")
require("cinemaMode" not in service and "setCinemaMode" not in service and
        "sendControl(7)" not in service and "sendControl(8)" not in service and
        "cinemaMode" not in tv and "setCinemaMode" not in tv,
        "Cinema mode and its phone-to-TV control protocol must be completely removed")
require("tvClock" not in phone and "phoneBatteryStatus" not in phone and "remoteBatteryStatus" not in phone,
        "Clock and battery status strip must not be added to the phone UI")
require("setOnFocusChangeListener" in tv and "applyFocusStyle(focused)" in tv and
        "firstAction?.requestFocus()" in tv,
        "TV main-menu buttons must show a visible D-pad focus state and initial selection")
sender_gradle = read("sender/build.gradle.kts")
receiver_gradle = read("receiver/build.gradle.kts")
require('applicationId = "ru.screenmirror.sender"' in sender_gradle and
        'applicationId = "ru.screenmirror.receiver"' in receiver_gradle,
        "Phone and TV APK package identities must remain distinct")
require("isFocusableInTouchMode = false" in tv and "isFocusable = true" in tv,
        "TV menu controls must be reachable by D-pad without touch mode")
require("snow.isFocusable = false" in tv or "isFocusable = false" in snow_sender,
        "Decorative snow must never be focusable")
for label in ("Очистить все", "Удалить", "УВЕДОМЛЕНИЯ ТЕЛЕФОНА"):
    require(label in notifications, f"TV notification panel feature missing: {label}")

# Preserve the exact user-provided portrait across the shared asset and both apps.
photo_paths = [
    ROOT / "assets/personal_photo.png",
    ROOT / "sender/src/main/res/drawable-nodpi/profile_photo.png",
    ROOT / "receiver/src/main/res/drawable-nodpi/profile_photo.png",
]
if all(p.is_file() for p in photo_paths):
    hashes = [hashlib.sha256(p.read_bytes()).hexdigest() for p in photo_paths]
    require(len(set(hashes)) == 1, "Portrait asset differs between source, phone and TV")
else:
    errors.append("Portrait source or one of its app copies is missing")

banner = xml("receiver/src/main/res/drawable/tv_banner_cosmic.xml")
if banner is not None:
    require("tv_banner_wordmark" in read("receiver/src/main/res/drawable/tv_banner_cosmic.xml"),
            "TV banner must include the wordmark")
wordmark = read("receiver/src/main/res/drawable/tv_banner_wordmark.xml")
require("Frost caps sit directly on the glyphs" in wordmark and "#FFF7FEFF" in wordmark,
        "TV banner wordmark must retain frost directly on the lettering")

if errors:
    print("Release guardrails FAILED:")
    for item in errors:
        print(f" - {item}")
    sys.exit(1)

print("Release guardrails passed: manifests, launchers, shared snowfall, phone controls,")
print("TV side-band mirroring, notifications, Metro clock, phone-only battery, QR styling,")
print("creator portrait identity and icy banner.")
print("Note: structural checks do not replace visual/device testing.")

# Release build trigger: both phone and TV APKs are assembled only after this guardrail suite passes.
