package com.slatenote.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale

enum class PdfCompressPreset(
    val dpi: Int,
    val jpegQuality: Int,
    val grayscale: Boolean
) {
    BALANCED(130, 70, false),
    SMALL_LMS(96, 55, false),
    EXTREME_GRAYSCALE(96, 45, true)
}

enum class PdfImageExportFormat(val mimeType: String, val extension: String) {
    JPEG("image/jpeg", "jpg"),
    PNG("image/png", "png")
}

/**
 * Zero-dependency PDF manipulation utilities: Merge, Split, Compress, and PDF-to-Images.
 * Processes strictly one PdfRenderer / one Page / one Bitmap at a time on Dispatchers.IO.
 */
object PdfManipulationEngine {

    private const val PAGE_PT_MULTIPLIER = 72f

    suspend fun mergePdfs(
        context: Context,
        sourceUris: List<Uri>,
        destUri: Uri,
        dpi: Int,
        onProgress: suspend (fileIndex: Int, fileTotal: Int, pageNum: Int) -> Unit
    ): Unit = withContext(Dispatchers.IO) {
        if (sourceUris.isEmpty()) throw IllegalArgumentException("No PDFs selected")
        val document = PdfDocument()
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        var outPageNum = 1

        try {
            sourceUris.forEachIndexed { fileIdx, srcUri ->
                ensureActive()
                PdfDocumentHandle.open(context, srcUri).use { handle ->
                    for (p in 0 until handle.pageCount) {
                        ensureActive()
                        onProgress(fileIdx + 1, sourceUris.size, p + 1)

                        val bitmap = handle.renderPageAtDpi(p, dpi)
                        try {
                            val pageW = ((bitmap.width * PAGE_PT_MULTIPLIER) / dpi).toInt().coerceAtLeast(1)
                            val pageH = ((bitmap.height * PAGE_PT_MULTIPLIER) / dpi).toInt().coerceAtLeast(1)
                            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, outPageNum++).create()
                            val page = document.startPage(pageInfo)
                            page.canvas.drawColor(Color.WHITE)
                            page.canvas.drawBitmap(
                                bitmap,
                                null,
                                RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()),
                                bitmapPaint
                            )
                            document.finishPage(page)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }

            ensureActive()
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                document.writeTo(out)
            } ?: throw IOException("Unable to open output stream: $destUri")
        } finally {
            document.close()
        }
    }

    suspend fun splitPdf(
        context: Context,
        srcUri: Uri,
        zeroBasedPages: List<Int>,
        destUri: Uri,
        dpi: Int = 150,
        onProgress: suspend (current: Int, total: Int) -> Unit
    ): Unit = withContext(Dispatchers.IO) {
        if (zeroBasedPages.isEmpty()) throw IllegalArgumentException("No pages selected")
        val document = PdfDocument()
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

        try {
            PdfDocumentHandle.open(context, srcUri).use { handle ->
                zeroBasedPages.forEachIndexed { idx, pageIdx ->
                    ensureActive()
                    onProgress(idx + 1, zeroBasedPages.size)
                    val bitmap = handle.renderPageAtDpi(pageIdx, dpi)
                    try {
                        val pageW = ((bitmap.width * PAGE_PT_MULTIPLIER) / dpi).toInt().coerceAtLeast(1)
                        val pageH = ((bitmap.height * PAGE_PT_MULTIPLIER) / dpi).toInt().coerceAtLeast(1)
                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                        val page = document.startPage(pageInfo)
                        page.canvas.drawColor(Color.WHITE)
                        page.canvas.drawBitmap(
                            bitmap,
                            null,
                            RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()),
                            bitmapPaint
                        )
                        document.finishPage(page)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }

            ensureActive()
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                document.writeTo(out)
            } ?: throw IOException("Unable to open output stream: $destUri")
        } finally {
            document.close()
        }
    }

    suspend fun compressPdf(
        context: Context,
        srcUri: Uri,
        destUri: Uri,
        preset: PdfCompressPreset,
        onProgress: suspend (current: Int, total: Int) -> Unit
    ): Pair<Long, Long> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val (_, beforeBytes) = PdfDocumentHandle.queryFileNameAndSize(resolver, srcUri)
        val document = PdfDocument()
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

        try {
            PdfDocumentHandle.open(context, srcUri).use { handle ->
                val total = handle.pageCount
                for (i in 0 until total) {
                    ensureActive()
                    onProgress(i + 1, total)

                    val jpegBytes = renderAndCompressPage(handle, i, preset)
                    val decodeOpts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    val pageBitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, decodeOpts)
                        ?: throw IOException("Failed to decode compressed page ${i + 1}")

                    try {
                        val pageW = ((pageBitmap.width * PAGE_PT_MULTIPLIER) / preset.dpi).toInt().coerceAtLeast(1)
                        val pageH = ((pageBitmap.height * PAGE_PT_MULTIPLIER) / preset.dpi).toInt().coerceAtLeast(1)
                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create()
                        val page = document.startPage(pageInfo)
                        page.canvas.drawColor(Color.WHITE)
                        page.canvas.drawBitmap(
                            pageBitmap,
                            null,
                            RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()),
                            bitmapPaint
                        )
                        document.finishPage(page)
                    } finally {
                        pageBitmap.recycle()
                    }
                }
            }

            ensureActive()
            resolver.openOutputStream(destUri)?.use { out ->
                document.writeTo(out)
            } ?: throw IOException("Unable to open output stream: $destUri")
        } finally {
            document.close()
        }

        val (_, afterBytes) = PdfDocumentHandle.queryFileNameAndSize(resolver, destUri)
        beforeBytes to afterBytes
    }

    suspend fun exportPdfToImages(
        context: Context,
        srcUri: Uri,
        treeUri: Uri,
        zeroBasedPages: List<Int>,
        format: PdfImageExportFormat,
        dpi: Int = 150,
        onProgress: suspend (current: Int, total: Int) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        if (zeroBasedPages.isEmpty()) throw IllegalArgumentException("No pages selected")
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)

        var exported = 0
        PdfDocumentHandle.open(context, srcUri).use { handle ->
            zeroBasedPages.forEachIndexed { idx, pageIdx ->
                ensureActive()
                onProgress(idx + 1, zeroBasedPages.size)

                val bitmap = handle.renderPageAtDpi(pageIdx, dpi)
                try {
                    val fileName = String.format(
                        Locale.US,
                        "page_%03d.%s",
                        pageIdx + 1,
                        format.extension
                    )
                    val docUri = DocumentsContract.createDocument(
                        resolver,
                        parentDocUri,
                        format.mimeType,
                        fileName
                    ) ?: throw IOException("Unable to create $fileName in selected folder")

                    resolver.openOutputStream(docUri)?.use { out ->
                        val compressFormat = if (format == PdfImageExportFormat.PNG) {
                            Bitmap.CompressFormat.PNG
                        } else {
                            Bitmap.CompressFormat.JPEG
                        }
                        val quality = if (format == PdfImageExportFormat.PNG) 100 else 85
                        bitmap.compress(compressFormat, quality, out)
                    } ?: throw IOException("Unable to write $fileName")
                    exported++
                } finally {
                    bitmap.recycle()
                }
            }
        }
        exported
    }

    private suspend fun renderAndCompressPage(
        handle: PdfDocumentHandle,
        pageIndex: Int,
        preset: PdfCompressPreset
    ): ByteArray {
        val raw = handle.renderPageAtDpi(pageIndex, preset.dpi)
        val working = if (preset.grayscale) {
            val gray = Bitmap.createBitmap(raw.width, raw.height, Bitmap.Config.RGB_565)
            try {
                val canvas = Canvas(gray)
                val cm = ColorMatrix().apply { setSaturation(0f) }
                val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(cm)
                }
                canvas.drawBitmap(raw, 0f, 0f, paint)
            } finally {
                raw.recycle()
            }
            gray
        } else {
            raw
        }

        return try {
            val baos = ByteArrayOutputStream()
            working.compress(Bitmap.CompressFormat.JPEG, preset.jpegQuality, baos)
            baos.toByteArray()
        } finally {
            working.recycle()
        }
    }
}
