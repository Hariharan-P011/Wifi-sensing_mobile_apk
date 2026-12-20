package com.example.wifisensemobile.mesh

import android.content.Context
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** The QR code of the join payload as a square of dark modules (zxing core draws nothing itself). */
object QrCode {
    fun modules(text: String): Array<BooleanArray> {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0))
        return Array(m.height) { y -> BooleanArray(m.width) { x -> m[x, y] } }
    }

    /** Google's code scanner: its own screen, so the app needs no CAMERA permission for this. */
    fun scan(context: Context, onResult: (String?) -> Unit) {
        val client = GmsBarcodeScanning.getClient(context, GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
        client.startScan().addOnSuccessListener { onResult(it.rawValue) }.addOnFailureListener { onResult(null) }.addOnCanceledListener { onResult(null) }
    }
}
