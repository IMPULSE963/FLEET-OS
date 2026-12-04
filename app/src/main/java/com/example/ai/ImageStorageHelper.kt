package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class PreparedScheduleImage(
    val bitmap: Bitmap,
    val privateFilePath: String
)

class ImageStorageHelper(private val context: Context) {

    fun createCameraCaptureUri(): Pair<Uri, File> {
        val capturesDir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(capturesDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return uri to file
    }

    /**
     * Loads an image from a content/file Uri, downscales it so the longest side is at most
     * 1600 px, and saves a JPEG (quality 85) copy into app-private storage (filesDir/job_photos).
     */
    suspend fun prepareAndStorePrivateImage(sourceUri: Uri): Result<PreparedScheduleImage> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, bounds)
                } ?: error("Unable to open selected image.")

                require(bounds.outWidth > 0 && bounds.outHeight > 0) {
                    "Selected file is not a valid image."
                }

                val sampleSize = calculateInSampleSize(
                    width = bounds.outWidth,
                    height = bounds.outHeight,
                    maxSide = MAX_LONGEST_SIDE_PX
                )

                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, decodeOpts)
                } ?: error("Could not decode image.")

                val scaled = downscaleIfNeeded(decoded, MAX_LONGEST_SIDE_PX)
                if (scaled !== decoded) {
                    decoded.recycle()
                }

                val photosDir = File(context.filesDir, JOB_PHOTOS_DIR).apply { mkdirs() }
                val outFile = File(photosDir, "schedule_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)
                }

                PreparedScheduleImage(
                    bitmap = scaled,
                    privateFilePath = outFile.absolutePath
                )
            }
        }

    suspend fun loadDownscaledBitmapFromPath(filePath: String): Result<Bitmap> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                require(file.exists()) { "Saved image file no longer exists." }
                val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                    ?: error("Could not decode saved image.")
                val scaled = downscaleIfNeeded(bitmap, MAX_LONGEST_SIDE_PX)
                if (scaled !== bitmap) bitmap.recycle()
                scaled
            }
        }

    fun cleanupOrphanedPhotos(referencedPaths: Set<String>): Int {
        val photosDir = File(context.filesDir, JOB_PHOTOS_DIR)
        if (!photosDir.exists()) return 0
        var removed = 0
        photosDir.listFiles()?.forEach { file ->
            if (file.isFile && file.absolutePath !in referencedPaths) {
                val ageMillis = System.currentTimeMillis() - file.lastModified()
                if (ageMillis > 24 * 60 * 60_000L && file.delete()) {
                    removed++
                }
            }
        }
        return removed
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / longest.toFloat()
        val newW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val newH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxSide: Int): Int {
        var inSampleSize = 1
        val longest = max(width, height)
        while ((longest / (inSampleSize * 2)) >= maxSide) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    companion object {
        const val MAX_LONGEST_SIDE_PX = 1600
        const val JPEG_QUALITY = 85
        const val JOB_PHOTOS_DIR = "job_photos"
    }
}
