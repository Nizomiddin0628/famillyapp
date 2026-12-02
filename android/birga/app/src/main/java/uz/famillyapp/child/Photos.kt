package uz.famillyapp.child

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Task photos: the camera app writes the picture into this app's own folder (through
 * [PhotoProvider]), then it is made small, about 200 KB, before it is sent. Pictures are never
 * put in the phone's gallery, and each one is deleted once the server has it.
 */
object Photos {
    /** The provider's address: the app's id and ".photos", as in the manifest (${applicationId}.photos). */
    fun authority(context: Context): String = context.packageName + ".photos"
    private const val FOLDER = "photos"
    private val NAME = Regex("task-[0-9a-f]{32}\\.jpg")

    fun folder(context: Context): File = File(context.applicationContext.filesDir, FOLDER).apply { mkdirs() }

    /** A new empty file for the camera, and the address the camera app writes it through. */
    fun newPhoto(context: Context): Pair<File, Uri> {
        val name = "task-" + UUID.randomUUID().toString().replace("-", "") + ".jpg"
        val file = File(folder(context), name)
        return file to Uri.parse("content://${authority(context)}/$name")
    }

    /** Only files this app made: the name comes from outside (the camera app asks by address). */
    fun fileFor(context: Context, name: String?): File? =
        if (name != null && NAME.matches(name)) File(folder(context), name) else null

    fun delete(context: Context, name: String) {
        fileFor(context, name)?.delete()
    }

    fun deleteAll(context: Context) {
        folder(context).listFiles()?.forEach { it.delete() }
    }

    /** Photos left behind (the camera was opened and nothing was handed in) are removed after two days. */
    fun deleteOld(context: Context, keep: Set<String>) {
        val cutoff = System.currentTimeMillis() - 2 * 24 * 3_600_000L
        folder(context).listFiles()?.forEach { if (it.name !in keep && it.lastModified() < cutoff) it.delete() }
    }

    /**
     * Turn the camera's picture into a JPEG of at most [Config.PHOTO_MAX_BYTES], upright, its longer
     * side at most [Config.PHOTO_MAX_SIDE] pixels. Writes the result over the file. false = not a picture.
     */
    fun shrink(file: File): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= Config.PHOTO_MAX_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return false
        var picture = upright(decoded, file)
        var side = Config.PHOTO_MAX_SIDE
        var bytes: ByteArray
        while (true) {
            picture = fit(picture, side)
            bytes = jpeg(picture)
            if (bytes.size <= Config.PHOTO_MAX_BYTES || side <= 480) break
            side = (side * 0.8).roundToInt()
        }
        picture.recycle()
        return try {
            file.writeBytes(bytes)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** The best quality that still fits the size limit. */
    private fun jpeg(picture: Bitmap): ByteArray {
        var quality = 85
        while (true) {
            val out = ByteArrayOutputStream()
            picture.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val bytes = out.toByteArray()
            if (bytes.size <= Config.PHOTO_MAX_BYTES || quality <= 50) return bytes
            quality -= 10
        }
    }

    private fun fit(picture: Bitmap, side: Int): Bitmap {
        val longer = max(picture.width, picture.height)
        if (longer <= side) return picture
        val scale = side.toFloat() / longer
        val smaller = Bitmap.createScaledBitmap(
            picture, (picture.width * scale).roundToInt().coerceAtLeast(1), (picture.height * scale).roundToInt().coerceAtLeast(1), true,
        )
        if (smaller !== picture) picture.recycle()
        return smaller
    }

    /** Cameras often save the picture sideways and note the turn in EXIF; turn it the right way up. */
    private fun upright(picture: Bitmap, file: File): Bitmap {
        val degrees = try {
            when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (e: Exception) {
            0f
        }
        if (degrees == 0f) return picture
        val turned = Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { postRotate(degrees) }, true)
        if (turned !== picture) picture.recycle()
        return turned
    }
}

/**
 * Lets the camera app write the picture straight into this app's private folder, without the
 * gallery and without a storage permission. Only files named by [Photos.newPhoto] are served.
 */
class PhotoProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val file = Photos.fileFor(context ?: return null, uri.lastPathSegment) ?: return null
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    }

    override fun getType(uri: Uri): String = "image/jpeg"

    /** Some camera apps ask for the name and size first. */
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val file = Photos.fileFor(context ?: return null, uri.lastPathSegment) ?: return null
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val row = columns.map<String, Any?> {
            when (it) {
                OpenableColumns.DISPLAY_NAME -> file.name
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        return MatrixCursor(columns, 1).apply { addRow(row.toTypedArray()) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
