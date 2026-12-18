package `in`.qorz.hero

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

enum class QorzImageKind(val targetBytes: Int, val maxDimension: Int, val minQuality: Int) {
    SELFIE(300 * 1024, 1600, 78),
    DOCUMENT(700 * 1024, 2200, 82)
}

data class QorzCompressedImage(
    val bytes: ByteArray,
    val mimeType: String = "image/jpeg",
    val width: Int,
    val height: Int,
    val originalBytes: Long,
    val compressedBytes: Int
)

object QorzImageCompressor {
    fun compressBytes(source: ByteArray, kind: QorzImageKind): QorzCompressedImage {
        require(source.isNotEmpty()) { "Selfie image is empty." }
        val bitmap = BitmapFactory.decodeByteArray(source, 0, source.size)
            ?: error("Could not process the camera selfie.")
        var working = bitmap
        if (max(working.width, working.height) > kind.maxDimension) {
            val scale = kind.maxDimension.toFloat() / max(working.width, working.height)
            val resized = Bitmap.createScaledBitmap(working,
                (working.width * scale).roundToInt().coerceAtLeast(1),
                (working.height * scale).roundToInt().coerceAtLeast(1), true)
            if (resized !== working) working.recycle()
            working = resized
        }
        var quality = 92
        var encoded: ByteArray
        do {
            val output = ByteArrayOutputStream()
            working.compress(Bitmap.CompressFormat.JPEG, quality, output)
            encoded = output.toByteArray()
            if (encoded.size <= kind.targetBytes || quality <= kind.minQuality) break
            quality -= 4
        } while (quality >= kind.minQuality)
        val result = QorzCompressedImage(encoded, width = working.width, height = working.height,
            originalBytes = source.size.toLong(), compressedBytes = encoded.size)
        working.recycle()
        return result
    }

    fun compress(resolver: ContentResolver, uri: Uri, kind: QorzImageKind): QorzCompressedImage {
        // Read the provider URI exactly once. Some Android Photo Picker and cloud
        // document providers return a one-shot stream or reject repeated opens.
        val source = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not open the selected photo. Choose it again from Gallery.")
        require(source.isNotEmpty()) { "The selected photo is empty. Choose another image." }
        require(source.size <= 40 * 1024 * 1024) { "Selected image is too large. Choose an image under 40 MB." }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(source, 0, source.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) {
            "This file is not a supported image. Choose a JPG, PNG or WebP photo."
        }

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > kind.maxDimension * 2) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bitmap = BitmapFactory.decodeByteArray(source, 0, source.size, options)
            ?: error("Could not decode the selected photo. Please choose it again.")

        val rotation = try {
            ExifInterface(ByteArrayInputStream(source)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) { ExifInterface.ORIENTATION_NORMAL }

        val degrees = when (rotation) {
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90f
            ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180f
            ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270f
            else -> 0f
        }
        if (degrees != 0f) {
            val matrix = Matrix().apply { postRotate(degrees) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            bitmap = rotated
        }

        if (max(bitmap.width, bitmap.height) > kind.maxDimension) {
            val scale = kind.maxDimension.toFloat() / max(bitmap.width, bitmap.height)
            val resized = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                true
            )
            if (resized !== bitmap) bitmap.recycle()
            bitmap = resized
        }

        var quality = 92
        var encoded: ByteArray
        do {
            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
            encoded = output.toByteArray()
            if (encoded.size <= kind.targetBytes || quality <= kind.minQuality) break
            quality -= 4
        } while (quality >= kind.minQuality)

        val result = QorzCompressedImage(
            bytes = encoded,
            width = bitmap.width,
            height = bitmap.height,
            originalBytes = source.size.toLong(),
            compressedBytes = encoded.size
        )
        bitmap.recycle()
        return result
    }
}
