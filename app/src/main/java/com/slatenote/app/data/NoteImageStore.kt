package com.slatenote.app.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.slatenote.app.pdf.ImageColorFilter
import com.slatenote.app.pdf.ImageDecoderUtil
import com.slatenote.app.pdf.ImagePdfQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class NoteImage(
    val id: Long,
    val noteId: Long,
    val filePath: String,
    val createdAt: Long
)

/**
 * Copies and downsamples (max 1400px) picked images into app-private filesDir/note_images/
 * on Dispatchers.IO, immediately recycling decoded bitmaps.
 */
class NoteImageStore(context: Context) {

    private val imagesDir = File(context.applicationContext.filesDir, "note_images")

    suspend fun importImage(
        resolver: ContentResolver,
        noteId: Long,
        sourceUri: Uri
    ): File = withContext(Dispatchers.IO) {
        if (!imagesDir.exists()) {
            imagesDir.mkdirs()
        }
        val destFile = File(imagesDir, "note_${noteId}_${System.nanoTime()}.jpg")
        val bitmap = ImageDecoderUtil.decodeForPdf(
            resolver = resolver,
            uri = sourceUri,
            extraRotationDeg = 0,
            flipHorizontal = false,
            quality = ImagePdfQuality.BALANCED,
            colorFilter = ImageColorFilter.ORIGINAL
        )
        try {
            FileOutputStream(destFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
        } finally {
            bitmap.recycle()
        }
        destFile
    }

    suspend fun deleteFile(filePath: String): Unit = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (file.exists()) {
            file.delete()
        }
    }
}
