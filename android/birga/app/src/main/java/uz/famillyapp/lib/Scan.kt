package uz.famillyapp.lib

import android.app.Activity
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/**
 * The only file that calls Google's code scanner: reading a QR code inside the app (the teacher's
 * group code, kinder/KinderActivity). Google Play services shows its own camera screen and gives back
 * only the text of the code, so the app needs no camera permission for it and no picture reaches it.
 */
object Scan {
    /** [done] gets the code's text; [failed] runs when the scanner is missing or broke. A cancel calls neither. */
    fun qr(activity: Activity, done: (String) -> Unit, failed: () -> Unit) {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(activity, options).startScan()
            .addOnSuccessListener { barcode -> barcode.rawValue?.let(done) }
            .addOnFailureListener { failed() }
    }
}
