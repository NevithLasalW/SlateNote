package com.slatenote.app.pdf

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import java.io.IOException

/**
 * OOM-safe bitmap decoder using two-pass bounds inspection, power-of-two inSampleSize,
 * RGB_565 for JPEGs, EXIF orientation correction, and optional ColorMatrix filtering.
 */
object ImageDecoderUtil {

    private const val THUMBNAIL_MAX_EDGE_PX = 240

    fun decodeThumbnail(
        resolver: ContentResolver,
        uri: Uri,
        extraRotationDeg: Int = 0,
        flipHorizontal: Boolean = false,
        colorFilter: ImageColorFilter = ImageColorFilter.ORIGINAL
    ): Bitmap {
        val base = decodeSampledAndOriented(
            resolver = resolver,
            uri = uri,
            maxEdgePx = THUMBNAIL_MAX_EDGE_PX,
            extraRotationDeg = extraRotationDeg,
            flipHorizontal = flipHorizontal
        )
        return applyColorFilterIfNeeded(base, colorFilter)
    }

    fun decodeForPdf(
        resolver: ContentResolver,
        uri: Uri,
        extraRotationDeg: Int,
        flipHorizontal: Boolean,
        quality: ImagePdfQuality,
        colorFilter: ImageColorFilter
    ): Bitmap {
        val base = decodeSampledAndOriented(
            resolver = resolver,
            uri = uri,
            maxEdgePx = quality.maxEdgePx,
            extraRotationDeg = extraRotationDeg,
            flipHorizontal = flipHorizontal
        )
        return applyColorFilterIfNeeded(base, colorFilter)
    }

    private fun applyColorFilterIfNeeded(base: Bitmap, colorFilter: ImageColorFilter): Bitmap {
        if (colorFilter == ImageColorFilter.ORIGINAL) {
            return base
        }
        val filtered = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.RGB_565)
        try {
            val canvas = Canvas(filtered)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                this.colorFilter = buildColorFilter(colorFilter)
            }
            canvas.drawBitmap(base, 0f, 0f, paint)
        } finally {
            base.recycle()
        }
        return filtered
    }

    private fun decodeSampledAndOriented(
        resolver: ContentResolver,
        uri: Uri,
        maxEdgePx: Int,
        extraRotationDeg: Int,
        flipHorizontal: Boolean
    ): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri)
            ?: throw IOException("Unable to open image stream: $uri")
        boundsStream.use { stream ->
            // decodeStream returns null when inJustDecodeBounds = true; it populates `bounds`.
            BitmapFactory.decodeStream(stream, null, bounds)
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Invalid image dimensions: $uri")
        }

        val mimeType = resolver.getType(uri) ?: bounds.outMimeType ?: ""
        val isJpeg = mimeType.equals("image/jpeg", ignoreCase = true) ||
            mimeType.equals("image/jpg", ignoreCase = true)

        val exifOrientation = resolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        val options = BitmapFactory.Options().apply {
            inSampleSize = PdfLayoutMath.calculateInSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                maxEdgePx
            )
            inPreferredConfig = if (isJpeg) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }

        val decodeStream = resolver.openInputStream(uri)
            ?: throw IOException("Unable to open image stream for decode: $uri")
        val decoded = decodeStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        } ?: throw IOException("Failed to decode image: $uri")

        return applyTransform(decoded, exifOrientation, extraRotationDeg, flipHorizontal)
    }

    private fun applyTransform(
        bitmap: Bitmap,
        exifOrientation: Int,
        extraRotationDeg: Int,
        flipHorizontal: Boolean
    ): Bitmap {
        val matrix = Matrix()
        when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
        }
        if (flipHorizontal) {
            matrix.postScale(-1f, 1f)
        }
        val normalizedExtra = ((extraRotationDeg % 360) + 360) % 360
        if (normalizedExtra != 0) {
            matrix.postRotate(normalizedExtra.toFloat())
        }
        if (matrix.isIdentity) return bitmap

        val transformed = Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true
        )
        if (transformed !== bitmap) {
            bitmap.recycle()
        }
        return transformed
    }

    private fun buildColorFilter(filter: ImageColorFilter): ColorMatrixColorFilter {
        val matrix = ColorMatrix()
        when (filter) {
            ImageColorFilter.GRAYSCALE -> matrix.setSaturation(0f)
            ImageColorFilter.DOCUMENT_SCAN -> {
                matrix.setSaturation(0f)
                val contrast = 1.65f
                val translate = (-0.5f * contrast + 0.5f) * 255f
                val contrastMatrix = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                matrix.postConcat(contrastMatrix)
            }
            ImageColorFilter.ORIGINAL -> Unit
        }
        return ColorMatrixColorFilter(matrix)
    }
}
