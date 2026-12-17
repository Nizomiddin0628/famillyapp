package uz.famillyapp.lib

import uz.famillyapp.health.Joint
import uz.famillyapp.health.Joints
import uz.famillyapp.health.PoseFrame
import uz.famillyapp.health.PoseSmoother

import android.media.Image
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseDetector
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions

/**
 * The only file that calls ML Kit: finding the body's joints in a camera picture. It runs on the
 * phone itself; no picture leaves it. Everything else sees only a [PoseFrame] (health/PoseRules.kt).
 * Checked without the library against checks/libs (the same names, nothing inside).
 *
 * Two models: the accurate one, which finds the arms and legs much more surely (a raised hand, a
 * squat), and the fast one. The accurate one is tried first; a phone where it takes too long for
 * a game (more than [SLOW_MS] a picture) gets the fast one from then on. Each frame then goes
 * through [smoother], which steadies the joints from picture to picture.
 */
class PoseKit(private val smoother: PoseSmoother? = PoseSmoother()) {
    private var accurate = !slowPhone
    private var detector: PoseDetector = make(accurate)
    /** How long the accurate model took on the first pictures, in milliseconds. */
    private val timings = ArrayList<Long>()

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
        val started = SystemClock.elapsedRealtime()
        val model = detector
        model.process(input)
            .addOnSuccessListener { pose ->
                val now = SystemClock.elapsedRealtime()
                if (model === detector) measure(now - started)
                val joints = HashMap<Int, Joint>()
                for ((theirs, ours) in LANDMARKS) {
                    val point = pose.getPoseLandmark(theirs) ?: continue
                    // z: the model's depth (negative is nearer the camera), to tell the near side
                    // from the far one when the body is seen from the side.
                    joints[ours] = Joint(point.position.x, point.position.y, point.inFrameLikelihood, point.position3D.z)
                }
                val frame = PoseFrame(width, height, joints)
                done(smoother?.feed(frame, now) ?: frame)
            }
            .addOnFailureListener { done(null) }
            .addOnCompleteListener { image.close() }
    }

    /** After a few pictures: too slow for a game with the accurate model, so the fast one from now on. */
    private fun measure(ms: Long) {
        if (!accurate || timings.size >= SAMPLES) return
        timings.add(ms)
        if (timings.size < SAMPLES) return
        // The first pictures load the model: the middle of the later ones is what a game feels.
        val typical = timings.drop(WARM_UP).sorted().let { it[it.size / 2] }
        if (typical > SLOW_MS) {
            slowPhone = true
            accurate = false
            val old = detector
            detector = make(false)
            try {
                old.close()
            } catch (e: Exception) {
                // Already closed.
            }
        }
    }

    fun close() {
        try {
            detector.close()
        } catch (e: Exception) {
            // Closing twice, or after a failure: nothing left to free.
        }
    }

    companion object {
        /** A picture should take no longer than this, or the game feels behind the body. */
        private const val SLOW_MS = 120L
        private const val SAMPLES = 14
        private const val WARM_UP = 4

        /** This phone was too slow for the accurate model: every camera screen uses the fast one. */
        @Volatile
        private var slowPhone = false

        private fun make(accurate: Boolean): PoseDetector = if (accurate) {
            PoseDetection.getClient(AccuratePoseDetectorOptions.Builder().setDetectorMode(AccuratePoseDetectorOptions.STREAM_MODE).build())
        } else {
            PoseDetection.getClient(PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.STREAM_MODE).build())
        }

        private val LANDMARKS = listOf(
            PoseLandmark.NOSE to Joints.NOSE,
            PoseLandmark.LEFT_SHOULDER to Joints.LEFT_SHOULDER,
            PoseLandmark.RIGHT_SHOULDER to Joints.RIGHT_SHOULDER,
            PoseLandmark.LEFT_ELBOW to Joints.LEFT_ELBOW,
            PoseLandmark.RIGHT_ELBOW to Joints.RIGHT_ELBOW,
            PoseLandmark.LEFT_WRIST to Joints.LEFT_WRIST,
            PoseLandmark.RIGHT_WRIST to Joints.RIGHT_WRIST,
            PoseLandmark.LEFT_INDEX to Joints.LEFT_INDEX,
            PoseLandmark.RIGHT_INDEX to Joints.RIGHT_INDEX,
            PoseLandmark.LEFT_HIP to Joints.LEFT_HIP,
            PoseLandmark.RIGHT_HIP to Joints.RIGHT_HIP,
            PoseLandmark.LEFT_KNEE to Joints.LEFT_KNEE,
            PoseLandmark.RIGHT_KNEE to Joints.RIGHT_KNEE,
            PoseLandmark.LEFT_ANKLE to Joints.LEFT_ANKLE,
            PoseLandmark.RIGHT_ANKLE to Joints.RIGHT_ANKLE,
        )
    }
}
