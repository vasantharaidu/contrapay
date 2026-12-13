package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Manages app-private compressed JPEG copies of scanned/attached bill & receipt photos.
 * Uses zero broad storage permissions (works with Android Photo Picker & FileProvider camera capture).
 */
object ReceiptAttachmentStore {

    private const val TAG = "ReceiptAttachmentStore"
    private const val MAX_SAVED_DIMENSION = 1280
    private const val JPEG_QUALITY = 82

    private fun receiptsDir(context: Context): File =
        File(context.filesDir, "receipts").apply { if (!exists()) mkdirs() }

    private fun cameraTmpDir(context: Context): File =
        File(context.cacheDir, "camera_tmp").apply { if (!exists()) mkdirs() }

    /**
     * Creates a FileProvider content URI for ActivityResultContracts.TakePicture().
     */
    fun createTempCameraCapture(context: Context): Pair<Uri, File> {
        val file = File(cameraTmpDir(context), "cam_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return uri to file
    }

    /**
     * Copies & compresses an image from a content URI (Photo Picker / Camera capture) into app-private storage.
     * Returns the saved absolute file path (<= 240 chars) or null on failure.
     */
    fun saveFromUri(context: Context, uri: Uri): String? {
        return try {
            val bitmap = decodeSampledBitmapFromUri(context, uri, MAX_SAVED_DIMENSION) ?: return null
            saveBitmap(context, bitmap).also {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save receipt from URI", e)
            null
        }
    }

    /**
     * Copies & compresses an image from a temporary File (e.g. CameraX ImageCapture or TakePicture).
     */
    fun saveFromFile(context: Context, sourceFile: File): String? {
        if (!sourceFile.exists()) return null
        return try {
            val bitmap = decodeSampledBitmapFromPath(sourceFile.absolutePath, MAX_SAVED_DIMENSION) ?: return null
            saveBitmap(context, bitmap).also {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save receipt from file", e)
            null
        }
    }

    fun saveBitmap(context: Context, source: Bitmap): String? {
        return try {
            val scaled = scaleDown(source, MAX_SAVED_DIMENSION)
            val shortId = UUID.randomUUID().toString().replace("-", "").take(8)
            val target = File(receiptsDir(context), "bill_${System.currentTimeMillis()}_$shortId.jpg")
            FileOutputStream(target).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (scaled !== source && !scaled.isRecycled) {
                scaled.recycle()
            }
            target.absolutePath.take(240)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to compress and write receipt bitmap", e)
            null
        }
    }

    fun loadBitmap(path: String?, maxDimension: Int = 900): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return try {
            decodeSampledBitmapFromPath(path, maxDimension)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode receipt bitmap", e)
            null
        }
    }

    fun receiptExists(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return File(path).exists()
    }

    fun deleteReceipt(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists() && file.parentFile?.name == "receipts") {
                file.delete()
            }
        }
    }

    fun shareReceipt(context: Context, path: String?, title: String): Boolean {
        if (path.isNullOrBlank()) return false
        val file = File(path)
        if (!file.exists()) return false
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "ContraPay Bill Receipt — $title")
                putExtra(Intent.EXTRA_TEXT, "Attached bill receipt for $title (ContraPay)")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share Bill Receipt"))
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to share receipt", e)
            false
        }
    }

    private fun decodeSampledBitmapFromUri(context: Context, uri: Uri, reqMaxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, reqMaxDim)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun decodeSampledBitmapFromPath(path: String, reqMaxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, boundsOpts)
        val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, reqMaxDim)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeFile(path, decodeOpts)
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqMaxDim: Int): Int {
        var inSampleSize = 1
        if (width <= 0 || height <= 0) return 1
        val largest = maxOf(width, height)
        while ((largest / inSampleSize) > reqMaxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun scaleDown(bitmap: Bitmap, maxDim: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val largest = maxOf(width, height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val newW = (width * ratio).toInt().coerceAtLeast(1)
        val newH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }
}
