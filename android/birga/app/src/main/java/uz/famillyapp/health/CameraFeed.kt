package uz.famillyapp.health

import uz.famillyapp.tr

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Range
import android.util.Size
import android.view.Surface
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * The phone's own camera, without libraries (camera2): the front camera when there is one, small
 * pictures (about 640 x 480), one at a time. Nothing is recorded or saved: each picture goes to
 * [onFrame] on the main thread and is closed there (PoseKit closes it when the model is done).
 * While one picture is being looked at, newer ones are dropped.
 */
class CameraFeed(
    private val context: Context,
    private val onFrame: (Image) -> Unit,
    private val onProblem: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    /** A picture is with the model. Its reader may not be closed under it: see [stop]. */
    private val busy = AtomicBoolean(false)
    /** A stopped reader whose last picture the model still reads; closed by [done]. */
    private var closeLater: ImageReader? = null
    private var running = false

    /** The camera points the same way as the screen: the picture is shown as in a mirror. */
    var front = true
        private set

    /** How far the sensor is turned from the phone's natural (portrait) position, in degrees. */
    var sensorDegrees = 270
        private set

    var size = Size(640, 480)
        private set

    /** A frame rate this camera itself offers (null: leave it to the camera). */
    private var fps: Range<Int>? = null

    /** Whether this phone has a camera the app can use. */
    fun available(): Boolean = pick() != null

    /** The degrees that turn a picture upright for the screen turned [displayRotation] (Surface.ROTATION_*). */
    fun rotation(displayRotation: Int): Int {
        val device = when (displayRotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (front) (sensorDegrees + device) % 360 else (sensorDegrees - device + 360) % 360
    }

    /** The model is done with the picture: the next one may come. Main thread. */
    fun done() {
        busy.set(false)
        closeLater?.close()
        closeLater = null
    }

    @SuppressLint("MissingPermission") // the counting screen opens only with the camera permission given
    fun start() {
        if (running) return
        val manager = context.getSystemService(CameraManager::class.java) ?: return problem(tr("Kamera topilmadi."))
        val chosen = pick() ?: return problem(tr("Bu telefonda kamera topilmadi."))
        running = true
        front = chosen.second
        val characteristics = manager.getCameraCharacteristics(chosen.first)
        sensorDegrees = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: if (front) 270 else 90
        size = bestSize(characteristics)
        fps = bestFps(characteristics)
        val worker = HandlerThread("camera").also { it.start() }
        thread = worker
        val workerHandler = Handler(worker.looper)
        handler = workerHandler
        val images = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 3)
        reader = images
        images.setOnImageAvailableListener({ source ->
            val image = try {
                source.acquireLatestImage()
            } catch (e: IllegalStateException) {
                null
            } ?: return@setOnImageAvailableListener
            if (!running || !busy.compareAndSet(false, true)) {
                image.close()
                return@setOnImageAvailableListener
            }
            main.post {
                if (running) onFrame(image) else {
                    image.close()
                    done()
                }
            }
        }, workerHandler)
        try {
            manager.openCamera(chosen.first, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (!running) {
                        camera.close()
                        return
                    }
                    device = camera
                    startSession(camera, images.surface, workerHandler)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    device = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    device = null
                    problem(if (error == ERROR_CAMERA_IN_USE || error == ERROR_MAX_CAMERAS_IN_USE) tr("Kamerani boshqa ilova ishlatyapti. Uni yoping va qayta urining.") else tr("Kamera ochilmadi (xato {0}).", error))
                }
            }, workerHandler)
        } catch (e: Exception) {
            problem(tr("Kamera ochilmadi: {0}.", e.javaClass.simpleName))
        }
    }

    fun stop() {
        running = false
        try {
            session?.close()
        } catch (e: Exception) {
            // Already closed with the camera.
        }
        session = null
        device?.close()
        device = null
        val worker = thread
        thread = null
        handler = null
        // The reader goes after its thread: no picture can arrive into a closed reader.
        worker?.quitSafely()
        try {
            worker?.join(500)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        // Closing a reader frees its pictures' memory. While the model still reads the last one
        // (or it waits on the main thread), the reader is closed by done() instead.
        val old = reader
        reader = null
        if (busy.get()) {
            closeLater?.close()
            closeLater = old
        } else {
            old?.close()
        }
    }

    private fun startSession(camera: CameraDevice, target: Surface, workerHandler: Handler) {
        val callback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(created: CameraCaptureSession) {
                if (!running) {
                    created.close()
                    return
                }
                session = created
                try {
                    val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(target)
                        fps?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                    }
                    created.setRepeatingRequest(request.build(), null, workerHandler)
                } catch (e: Exception) {
                    problem(tr("Kamera ishga tushmadi: {0}.", e.javaClass.simpleName))
                }
            }

            override fun onConfigureFailed(failed: CameraCaptureSession) {
                problem(tr("Kamera bu oʻlchamda ishlamadi."))
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                val executor = Executor { workerHandler.post(it) }
                camera.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, listOf(OutputConfiguration(target)), executor, callback))
            } else {
                @Suppress("DEPRECATION")
                camera.createCaptureSession(listOf(target), callback, workerHandler)
            }
        } catch (e: Exception) {
            problem(tr("Kamera ishga tushmadi: {0}.", e.javaClass.simpleName))
        }
    }

    /** The front camera if there is one, else the first back one: (id, front). */
    private fun pick(): Pair<String, Boolean>? {
        val manager = context.getSystemService(CameraManager::class.java) ?: return null
        val ids = try {
            manager.cameraIdList.toList()
        } catch (e: Exception) {
            return null
        }
        var back: String? = null
        for (id in ids) {
            val facing = try {
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
            } catch (e: Exception) {
                null
            }
            if (facing == CameraCharacteristics.LENS_FACING_FRONT) return id to true
            if (facing == CameraCharacteristics.LENS_FACING_BACK && back == null) back = id
        }
        return back?.let { it to false }
    }

    /** A 4:3 size near 640 x 480: enough for the model, light for the phone. */
    private fun bestSize(characteristics: CameraCharacteristics): Size {
        val sizes = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(ImageFormat.YUV_420_888)
            ?.filter { it.width <= 1280 && it.height <= 960 && it.width >= 320 }
            .orEmpty()
        if (sizes.isEmpty()) return Size(640, 480)
        return sizes.minByOrNull { size ->
            val ratio = abs(size.width.toFloat() / size.height - 4f / 3f)
            abs(size.width * size.height - 640 * 480) / 10_000f + ratio * 40f
        } ?: Size(640, 480)
    }

    /**
     * About 15 to 30 pictures a second, from the ranges this camera lists: a range it does not
     * list may stop the camera on some phones. The top nearest 30 (never above), then the bottom
     * nearest 15: low enough to keep the picture bright indoors, high enough to see a quick move.
     */
    private fun bestFps(characteristics: CameraCharacteristics): Range<Int>? {
        val ranges = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.filter { it.upper in 10..30 }
            .orEmpty()
        return ranges.minWithOrNull(compareBy<Range<Int>>({ 30 - it.upper }, { abs(it.lower - 15) }))
    }

    private fun problem(text: String) {
        main.post { onProblem(text) }
    }
}
