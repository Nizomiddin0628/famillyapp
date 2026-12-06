package uz.famillyapp.parent

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Context
import android.graphics.Bitmap

/**
 * A QR code (Qr.kt) as a picture: every module a whole number of pixels (no blur for the camera to
 * fight with) and the light border of 4 modules the standard asks for. About [widthDp] wide. It is
 * always dark on white, in dark mode too: that is what cameras read best. Used by the pairing
 * screen and by the teacher's group code (kinder/GroupActivity).
 */
object QrPicture {
    fun make(context: Context, text: String, widthDp: Int = 230): Bitmap? {
        val code = Qr.encode(text) ?: return null
        val border = 4
        val modules = code.size + 2 * border
        val scale = maxOf(2, Ui.dp(context, widthDp) / modules)
        val side = modules * scale
        val light = context.getColor(R.color.on_brand)
        val dark = context.getColor(R.color.on_saffron)
        val pixels = IntArray(side * side) { light }
        for (row in 0 until code.size) {
            for (column in 0 until code.size) {
                if (!code.dark(row, column)) continue
                val left = (column + border) * scale
                for (y in (row + border) * scale until (row + border + 1) * scale) {
                    java.util.Arrays.fill(pixels, y * side + left, y * side + left + scale, dark)
                }
            }
        }
        return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
    }
}
