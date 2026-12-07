// Stand-in for com.google.android.gms:play-services-code-scanner (see README.md). Not part of the app.
package com.google.mlkit.vision.codescanner

import android.app.Activity
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.common.Barcode

class GmsBarcodeScannerOptions private constructor() {
    class Builder {
        fun setBarcodeFormats(format: Int, vararg more: Int): Builder = this
        fun build(): GmsBarcodeScannerOptions = GmsBarcodeScannerOptions()
    }
}

interface GmsBarcodeScanner {
    fun startScan(): Task<Barcode>
}

object GmsBarcodeScanning {
    @JvmStatic
    fun getClient(activity: Activity, options: GmsBarcodeScannerOptions): GmsBarcodeScanner = throw UnsupportedOperationException()
}
