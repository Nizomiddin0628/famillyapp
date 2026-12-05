// Stand-in for ML Kit's InputImage (com.google.mlkit:vision-common; see README.md). Not part of the app.
package com.google.mlkit.vision.common

import android.media.Image

class InputImage private constructor() {
    companion object {
        @JvmStatic
        fun fromMediaImage(image: Image, rotationDegrees: Int): InputImage = InputImage()
    }
}

/** ML Kit's PointF3D (getX, getY, getZ): a landmark's position with the model's depth. */
abstract class PointF3D {
    abstract val x: Float
    abstract val y: Float
    abstract val z: Float
}
