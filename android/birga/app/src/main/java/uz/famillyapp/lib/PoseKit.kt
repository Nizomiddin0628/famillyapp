package uz.famillyapp.lib

import uz.famillyapp.health.Joint
import uz.famillyapp.health.Joints
import uz.famillyapp.health.PoseFrame

import android.media.Image
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseDetector
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions

/**
 * The only file that calls ML Kit: finding the body's joints in a camera picture. It runs on the
 * phone itself; no picture leaves it. Everything else sees only a [PoseFrame] (health/PoseRules.kt).
 * Checked without the library against checks/libs (the same names, nothing inside).
 */
class PoseKit {
    private val detector: PoseDetector = PoseDetection.getClient(
        PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.STREAM_MODE).build(),
    )

    /**
     * The joints in [image], turned upright by [rotation] degrees. [done] runs on the main thread
     * with the frame (no joints when nobody is seen), or null when the model failed. [image] is
     * closed when the model is done with it.
     */
    fun find(image: Image, rotation: Int, done: (PoseFrame?) -> Unit) {
        val upright = rotation % 180 == 0
        val width = if (upright) image.width else image.height
        val height = if (upright) image.height else image.width
        val input = try {
            InputImage.fromMediaImage(image, rotation)
        } catch (e: Exception) {
            image.close()
            done(null)
            return
        }
        detector.process(input)
            .addOnSuccessListener { pose ->
                val joints = HashMap<Int, Joint>()
                for ((theirs, ours) in LANDMARKS) {
                    val point = pose.getPoseLandmark(theirs) ?: continue
                    // z: the model's depth (negative is nearer the camera), to tell the near side
                    // from the far one when the body is seen from the side.
                    joints[ours] = Joint(point.position.x, point.position.y, point.inFrameLikelihood, point.position3D.z)
                }
                done(PoseFrame(width, height, joints))
            }
            .addOnFailureListener { done(null) }
            .addOnCompleteListener { image.close() }
    }

    fun close() {
        try {
            detector.close()
        } catch (e: Exception) {
            // Closing twice, or after a failure: nothing left to free.
        }
    }

    private companion object {
        val LANDMARKS = listOf(
            PoseLandmark.NOSE to Joints.NOSE,
            PoseLandmark.LEFT_SHOULDER to Joints.LEFT_SHOULDER,
            PoseLandmark.RIGHT_SHOULDER to Joints.RIGHT_SHOULDER,
            PoseLandmark.LEFT_ELBOW to Joints.LEFT_ELBOW,
            PoseLandmark.RIGHT_ELBOW to Joints.RIGHT_ELBOW,
            PoseLandmark.LEFT_WRIST to Joints.LEFT_WRIST,
            PoseLandmark.RIGHT_WRIST to Joints.RIGHT_WRIST,
            PoseLandmark.LEFT_HIP to Joints.LEFT_HIP,
            PoseLandmark.RIGHT_HIP to Joints.RIGHT_HIP,
            PoseLandmark.LEFT_KNEE to Joints.LEFT_KNEE,
            PoseLandmark.RIGHT_KNEE to Joints.RIGHT_KNEE,
            PoseLandmark.LEFT_ANKLE to Joints.LEFT_ANKLE,
            PoseLandmark.RIGHT_ANKLE to Joints.RIGHT_ANKLE,
        )
    }
}
