// Stand-in for com.google.mlkit:pose-detection-accurate's options (see README.md). Not part of the app.
package com.google.mlkit.vision.pose.accurate

import com.google.mlkit.vision.pose.PoseDetectorOptionsBase

class AccuratePoseDetectorOptions private constructor() : PoseDetectorOptionsBase() {
    class Builder {
        fun setDetectorMode(mode: Int): Builder = this
        fun build(): AccuratePoseDetectorOptions = AccuratePoseDetectorOptions()
    }

    companion object {
        const val STREAM_MODE = 1
        const val SINGLE_IMAGE_MODE = 2
    }
}
