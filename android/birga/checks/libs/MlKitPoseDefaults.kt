// Stand-in for com.google.mlkit:pose-detection's options (see README.md). Not part of the app.
package com.google.mlkit.vision.pose.defaults

import com.google.mlkit.vision.pose.PoseDetectorOptionsBase

class PoseDetectorOptions private constructor() : PoseDetectorOptionsBase() {
    class Builder {
        fun setDetectorMode(mode: Int): Builder = this
        fun build(): PoseDetectorOptions = PoseDetectorOptions()
    }

    companion object {
        const val STREAM_MODE = 1
        const val SINGLE_IMAGE_MODE = 2
    }
}
