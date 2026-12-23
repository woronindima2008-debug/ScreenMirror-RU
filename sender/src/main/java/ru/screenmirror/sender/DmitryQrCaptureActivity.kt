package ru.screenmirror.sender

import com.journeyapps.barcodescanner.CaptureActivity

/**
 * Explicitly registered embedded QR scanner screen.
 * Keeping this as an app-owned Activity avoids relying on implicit library
 * manifest registration on vendor Android builds.
 */
class DmitryQrCaptureActivity : CaptureActivity()
