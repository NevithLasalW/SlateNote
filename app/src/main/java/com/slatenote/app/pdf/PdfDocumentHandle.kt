package com.slatenote.app.pdf

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException

/**
 * OOM-safe wrapper around android.graphics.pdf.PdfRenderer.
 * - Falls back to copying non-seekable SAF streams to cacheDir and deletes temp file on close().
 * - Serializes page access with a Mutex so strictly one PdfRenderer.Page is open at a time.
 * - Allocates ARGB_8888 and fills Color.WHITE before page.render().
 */
class PdfDocumentHandle private constructor(
    private val renderer: PdfRenderer,
    private val tempFile: File?
) : Closeable {

    private val renderMutex = Mutex()
    val pageCount: Int get() = renderer.pageCount

    suspend fun renderPageAtDpi(pageIndex: Int, dpi: Int): Bitmap = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            renderer.openPage(pageIndex).use { page ->
                val widthPx = PdfRenderScale.pointsToPixels(page.width, dpi)
                val heightPx = PdfRenderScale.pointsToPixels(page.height, dpi)
                val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

    suspend fun renderThumbnail(pageIndex: Int, targetWidthPx: Int = 180): Bitmap =
        withContext(Dispatchers.IO) {
            renderMutex.withLock {
                renderer.openPage(pageIndex).use { page ->
                    val heightPx = PdfRenderScale.scaleHeightForWidth(
                        pageWidthPt = page.width,
                        pageHeightPt = page.height,
                        targetWidthPx = targetWidthPx
                    )
                    val bitmap = Bitmap.createBitmap(targetWidthPx, heightPx, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }

    override fun close() {
        try {
            renderer.close()
        } finally {
            tempFile?.delete()
        }
    }

    companion object {
        suspend fun open(context: Context, uri: Uri): PdfDocumentHandle = withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val directPfd = try {
                resolver.openFileDescriptor(uri, "r")
            } catch (_: Exception) {
                null
            }

            if (directPfd != null) {
                try {
                    val renderer = PdfRenderer(directPfd)
                    return@withContext PdfDocumentHandle(renderer, tempFile = null)
                } catch (_: Exception) {
                    try {
                        directPfd.close()
                    } catch (_: IOException) {
                    }
                }
            }

            val tempFile = File.createTempFile("pdf_tmp_", ".pdf", context.cacheDir)
            try {
                resolver.openInputStream(uri)?.use { input ->
                    tempFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IOException("Unable to open PDF stream: $uri")

                val seekablePfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = try {
                    PdfRenderer(seekablePfd)
                } catch (e: Exception) {
                    try {
                        seekablePfd.close()
                    } catch (_: IOException) {
                    }
                    throw e
                }
                PdfDocumentHandle(renderer, tempFile)
            } catch (e: Exception) {
                tempFile.delete()
                throw e
            }
        }

        fun queryFileNameAndSize(resolver: ContentResolver, uri: Uri): Pair<String, Long> {
            var name = "document.pdf"
            var size = -1L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            name = cursor.getString(nameIdx)
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            size = cursor.getLong(sizeIdx)
                        }
                    }
                }
            return name to size
        }
    }
}
