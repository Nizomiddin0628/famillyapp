// Stand-in for com.google.mlkit:pose-detection (see README.md). Not part of the app.
package com.google.mlkit.vision.pose

import android.graphics.PointF
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.common.PointF3D
import java.io.Closeable

class Pose private constructor() {
    fun getPoseLandmark(landmarkType: Int): PoseLandmark? = null
    val allPoseLandmarks: List<PoseLandmark> = emptyList()
}

class PoseLandmark private constructor(val landmarkType: Int, val position: PointF, val position3D: PointF3D, val inFrameLikelihood: Float) {
    companion object {
        const val NOSE = 0
        const val LEFT_SHOULDER = 11
        const val RIGHT_SHOULDER = 12
        const val LEFT_ELBOW = 13
        const val RIGHT_ELBOW = 14
        const val LEFT_WRIST = 15
        const val RIGHT_WRIST = 16
        const val LEFT_INDEX = 19
        const val RIGHT_INDEX = 20
        const val LEFT_HIP = 23
        const val RIGHT_HIP = 24
        const val LEFT_KNEE = 25
        const val RIGHT_KNEE = 26
        const val LEFT_ANKLE = 27
        const val RIGHT_ANKLE = 28
    }
}

interface PoseDetector : Closeable {
    fun process(image: InputImage): Task<Pose>
    override fun close()
}

abstract class PoseDetectorOptionsBase

object PoseDetection {
    @JvmStatic
    fun getClient(options: PoseDetectorOptionsBase): PoseDetector = throw UnsupportedOperationException("stand-in")
}
