package com.slatenote.app.pdf

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports a single note to PDF using native PdfDocument + StaticLayout.Builder on Dispatchers.IO.
 */
object NotePdfExporter {

    private const val MARGIN_PT = 40f
    private const val FOOTER_RESERVED_PT = 28f

    suspend fun exportNoteToPdf(
        resolver: ContentResolver,
        destUri: Uri,
        title: String,
        body: String,
        tags: String,
        updatedAtMs: Long,
        pageSize: PdfPageSize,
        fontSize: PdfFontSize,
        sketchFile: File? = null,
        imageFiles: List<File> = emptyList()
    ): Unit = withContext(Dispatchers.IO) {
        val pageW = if (pageSize == PdfPageSize.LETTER) PdfPageSize.LETTER.widthPt else PdfPageSize.A4.widthPt
        val pageH = if (pageSize == PdfPageSize.LETTER) PdfPageSize.LETTER.heightPt else PdfPageSize.A4.heightPt
        val contentWidth = (pageW - MARGIN_PT * 2).toInt().coerceAtLeast(1)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = fontSize.titlePt
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = fontSize.metaPt
            typeface = Typeface.DEFAULT
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.LTGRAY
            strokeWidth = 0.75f
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = fontSize.bodyPt
            typeface = Typeface.DEFAULT
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 9f
            textAlign = Paint.Align.CENTER
        }

        val displayTitle = title.ifBlank { "Untitled Note" }
        val titleLayout = StaticLayout.Builder
            .obtain(displayTitle, 0, displayTitle.length, titlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.15f)
            .build()

        val metaText = buildMetadataLine(updatedAtMs, tags)
        val metaLayout = StaticLayout.Builder
            .obtain(metaText, 0, metaText.length, metaPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()

        val formattedBody = formatChecklistPrefixes(body)
        val bodyLayout = StaticLayout.Builder
            .obtain(formattedBody, 0, formattedBody.length, bodyPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.25f)
            .build()

        val headerHeight = titleLayout.height + 6f + metaLayout.height + 10f + 12f
        val maxContentBottom = pageH - MARGIN_PT - FOOTER_RESERVED_PT
        val firstPageUsable = (maxContentBottom - (MARGIN_PT + headerHeight)).coerceAtLeast(24f)
        val nextPageUsable = (maxContentBottom - MARGIN_PT).coerceAtLeast(24f)

        val lineHeights = List(bodyLayout.lineCount) { idx ->
            (bodyLayout.getLineBottom(idx) - bodyLayout.getLineTop(idx)).toFloat()
        }
        val pageRanges = PdfLayoutMath.paginateLineHeights(
            lineHeights = lineHeights,
            firstPageUsableHeight = firstPageUsable,
            nextPageUsableHeight = nextPageUsable
        )
        val sketchBitmap = loadSketchForPdf(sketchFile)
        val validImages = imageFiles.filter { it.exists() }
        val hasExtraSketchPage = sketchBitmap != null
        val totalPages = pageRanges.size + (if (hasExtraSketchPage) 1 else 0) + validImages.size

        val document = PdfDocument()
        try {
            pageRanges.forEachIndexed { pageIndex, range ->
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageIndex + 1).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                var cursorY = MARGIN_PT
                if (pageIndex == 0) {
                    canvas.save()
                    canvas.translate(MARGIN_PT, cursorY)
                    titleLayout.draw(canvas)
                    canvas.restore()
                    cursorY += titleLayout.height + 6f

                    canvas.save()
                    canvas.translate(MARGIN_PT, cursorY)
                    metaLayout.draw(canvas)
                    canvas.restore()
                    cursorY += metaLayout.height + 10f

                    canvas.drawLine(MARGIN_PT, cursorY, pageW - MARGIN_PT, cursorY, dividerPaint)
                    cursorY += 12f
                }

                for (lineIdx in range.startLine until range.endLineExclusive) {
                    val lineTop = bodyLayout.getLineTop(lineIdx)
                    val lineBottom = bodyLayout.getLineBottom(lineIdx)
                    val baseline = cursorY + (bodyLayout.getLineBaseline(lineIdx) - lineTop)
                    val start = bodyLayout.getLineStart(lineIdx)
                    val end = bodyLayout.getLineEnd(lineIdx)
                    canvas.drawText(formattedBody, start, end, MARGIN_PT, baseline, bodyPaint)
                    cursorY += (lineBottom - lineTop).toFloat()
                }

                canvas.drawText(
                    "${pageIndex + 1} / $totalPages",
                    pageW / 2f,
                    pageH - 18f,
                    footerPaint
                )

                document.finishPage(page)
            }

            if (sketchBitmap != null) {
                try {
                    val pageIndex = pageRanges.size
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageIndex + 1).create()
                    val page = document.startPage(pageInfo)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)

                    val fit = PdfLayoutMath.computeFitRect(
                        imageWidth = sketchBitmap.width,
                        imageHeight = sketchBitmap.height,
                        pageWidth = pageW,
                        pageHeight = (pageH - FOOTER_RESERVED_PT).toInt(),
                        marginPt = MARGIN_PT
                    )
                    canvas.drawBitmap(
                        sketchBitmap,
                        null,
                        RectF(fit.left, fit.top, fit.right, fit.bottom),
                        Paint(Paint.FILTER_BITMAP_FLAG)
                    )
                    canvas.drawText(
                        "${pageIndex + 1} / $totalPages",
                        pageW / 2f,
                        pageH - 18f,
                        footerPaint
                    )
                    document.finishPage(page)
                } finally {
                    sketchBitmap.recycle()
                }
            }

            var nextPageIdx = pageRanges.size + if (hasExtraSketchPage) 1 else 0
            for (imgFile in validImages) {
                val imgBmp = loadSketchForPdf(imgFile) ?: continue
                try {
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, nextPageIdx + 1).create()
                    val page = document.startPage(pageInfo)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)

                    val fit = PdfLayoutMath.computeFitRect(
                        imageWidth = imgBmp.width,
                        imageHeight = imgBmp.height,
                        pageWidth = pageW,
                        pageHeight = (pageH - FOOTER_RESERVED_PT).toInt(),
                        marginPt = MARGIN_PT
                    )
                    canvas.drawBitmap(
                        imgBmp,
                        null,
                        RectF(fit.left, fit.top, fit.right, fit.bottom),
                        Paint(Paint.FILTER_BITMAP_FLAG)
                    )
                    canvas.drawText(
                        "${nextPageIdx + 1} / $totalPages",
                        pageW / 2f,
                        pageH - 18f,
                        footerPaint
                    )
                    document.finishPage(page)
                    nextPageIdx++
                } finally {
                    imgBmp.recycle()
                }
            }

            resolver.openOutputStream(destUri)?.use { out ->
                document.writeTo(out)
            } ?: throw IOException("Unable to open PDF output stream: $destUri")
        } finally {
            sketchBitmap?.recycle()
            document.close()
        }
    }

    private fun loadSketchForPdf(sketchFile: File?): Bitmap? {
        if (sketchFile == null || !sketchFile.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sketchFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = PdfLayoutMath.calculateInSampleSize(bounds.outWidth, bounds.outHeight, 1200)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(sketchFile.absolutePath, opts)
    }

    internal fun formatChecklistPrefixes(rawBody: String): String {
        if (rawBody.isEmpty()) return ""
        return rawBody.lines().joinToString("\n") { line ->
            when {
                line.startsWith("[ ] ") -> "☐ " + line.substring(4)
                line.startsWith("[x] ", ignoreCase = true) -> "☑ " + line.substring(4)
                else -> line
            }
        }
    }

    private fun buildMetadataLine(updatedAtMs: Long, tags: String): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(updatedAtMs))
        val tagPart = tags.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ") { "#$it" }
        return if (tagPart.isEmpty()) dateStr else "$dateStr  ·  $tagPart"
    }
}
