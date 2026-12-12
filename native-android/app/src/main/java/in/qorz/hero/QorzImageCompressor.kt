package `in`.qorz.hero

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Compresses camera/gallery images before private QORZ document upload.
 *
 * Selfies: 150–300 KB target, max 1600 px.
 * Identity/vehicle documents: 300–700 KB target, max 2200 px.
 * JPEG quality is reduced gradually; if the target cannot be reached without
 * going below the readability floor, the larger, clearer image is returned.
 */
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
    fun compress(
        resolver: ContentResolver,
        uri: Uri,
        kind: QorzImageKind
    ): QorzCompressedImage {
        val originalBytes = resolver.openInputStream(uri)?.use { it.available().toLong() } ?: 0L

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: error("Unable to read selected image.")

        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Selected file is not a supported image." }

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > kind.maxDimension * 2) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Unable to decode selected image.")

        val rotation = try {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            ) } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) { ExifInterface.ORIENTATION_NORMAL }

        val degrees = when (rotation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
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

        val target = kind.targetBytes
        var quality = 92
        var encoded: ByteArray
        do {
            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
            encoded = output.toByteArray()
            if (encoded.size <= target || quality <= kind.minQuality) break
            quality -= 4
        } while (quality >= kind.minQuality)

        // Prioritise legibility: do not repeatedly downscale a document just to
        // satisfy a hard byte limit. Storage accepts larger clear images.
        val result = QorzCompressedImage(
            bytes = encoded,
            width = bitmap.width,
            height = bitmap.height,
            originalBytes = originalBytes,
            compressedBytes = encoded.size
        )
        bitmap.recycle()
        return result
    }
}
