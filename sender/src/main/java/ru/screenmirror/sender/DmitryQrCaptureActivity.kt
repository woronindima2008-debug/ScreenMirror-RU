package ru.screenmirror.sender

import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView

/**
 * Uses a bounded, fit-center camera preview so the scanner image cannot bleed
 * beyond the phone screen edges on devices with unusual camera aspect ratios.
 */
class DmitryQrCaptureActivity : CaptureActivity() {
    override fun initializeContent(): DecoratedBarcodeView {
        setContentView(R.layout.dmitry_qr_capture)
        return findViewById(R.id.zxing_barcode_scanner)
    }
}
