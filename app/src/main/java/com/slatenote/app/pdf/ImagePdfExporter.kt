package com.slatenote.app.pdf

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

data class PdfImageItem(
    val uri: Uri,
    val rotationDeg: Int = 0,
    val flipHorizontal: Boolean = false
)

/**
 * OOM-safe Image-to-PDF exporter processing strictly one image at a time on Dispatchers.IO.
 */
object ImagePdfExporter {

    suspend fun exportImagesToPdf(
        resolver: ContentResolver,
        destUri: Uri,
        items: List<PdfImageItem>,
        pageSize: PdfPageSize,
        orientation: PdfOrientation,
        margin: PdfMargin,
        quality: ImagePdfQuality,
        colorFilter: ImageColorFilter,
        onProgress: suspend (current: Int, total: Int) -> Unit
    ): Unit = withContext(Dispatchers.IO) {
        if (items.isEmpty()) throw IllegalArgumentException("No images selected")

        val document = PdfDocument()
        try {
            val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
            val total = items.size

            items.forEachIndexed { index, item ->
                ensureActive()
                onProgress(index + 1, total)

                val jpegBytes = encodeSingleImageToJpegBytes(
                    resolver = resolver,
                    item = item,
                    quality = quality,
                    colorFilter = colorFilter
                )

                val decodeOpts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val pageBitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, decodeOpts)
                    ?: throw IOException("Failed to decode compressed image for page ${index + 1}")

                try {
                    val pageW: Int
                    val pageH: Int
                    if (pageSize == PdfPageSize.FIT_TO_IMAGE) {
                        val marginInt = (margin.marginPt * 2f).toInt()
                        pageW = pageBitmap.width + marginInt
                        pageH = pageBitmap.height + marginInt
                    } else {
                        val useLandscape = when (orientation) {
                            PdfOrientation.LANDSCAPE -> true
                            PdfOrientation.PORTRAIT -> false
                            PdfOrientation.AUTO -> pageBitmap.width > pageBitmap.height
                        }
                        pageW = if (useLandscape) pageSize.heightPt else pageSize.widthPt
                        pageH = if (useLandscape) pageSize.widthPt else pageSize.heightPt
                    }

                    val fit = PdfLayoutMath.computeFitRect(
                        imageWidth = pageBitmap.width,
                        imageHeight = pageBitmap.height,
                        pageWidth = pageW,
                        pageHeight = pageH,
                        marginPt = margin.marginPt
                    )

                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
                    val page = document.startPage(pageInfo)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    canvas.drawBitmap(
                        pageBitmap,
                        null,
                        RectF(fit.left, fit.top, fit.right, fit.bottom),
                        bitmapPaint
                    )
                    document.finishPage(page)
                } finally {
                    pageBitmap.recycle()
                }
            }

            ensureActive()
            resolver.openOutputStream(destUri)?.use { out ->
                document.writeTo(out)
            } ?: throw IOException("Unable to open PDF output stream: $destUri")
        } finally {
            document.close()
        }
    }

    private fun encodeSingleImageToJpegBytes(
        resolver: ContentResolver,
        item: PdfImageItem,
        quality: ImagePdfQuality,
        colorFilter: ImageColorFilter
    ): ByteArray {
        val bitmap = ImageDecoderUtil.decodeForPdf(
            resolver = resolver,
            uri = item.uri,
            extraRotationDeg = item.rotationDeg,
            flipHorizontal = item.flipHorizontal,
            quality = quality,
            colorFilter = colorFilter
        )
        return try {
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, baos)
            baos.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }
}
