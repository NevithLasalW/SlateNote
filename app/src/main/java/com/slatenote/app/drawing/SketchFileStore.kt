package com.slatenote.app.drawing

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Manages downsampled (max 600px width) preview PNGs in filesDir/sketches/note_<id>.png.
 * Text-only notes create zero files.
 */
class SketchFileStore(context: Context) {

    private val sketchesDir = File(context.applicationContext.filesDir, "sketches")

    fun fileForNote(noteId: Long): File {
        return File(sketchesDir, "note_$noteId.png")
    }

    suspend fun savePreviewBitmap(noteId: Long, sourceBitmap: Bitmap): File =
        withContext(Dispatchers.IO) {
            if (!sketchesDir.exists()) {
                sketchesDir.mkdirs()
            }
            val destFile = fileForNote(noteId)
            val scaled = if (sourceBitmap.width > MAX_PREVIEW_WIDTH_PX) {
                val targetW = MAX_PREVIEW_WIDTH_PX
                val targetH = ((sourceBitmap.height.toFloat() / sourceBitmap.width.toFloat()) * targetW)
                    .toInt()
                    .coerceAtLeast(1)
                Bitmap.createScaledBitmap(sourceBitmap, targetW, targetH, true)
            } else {
                sourceBitmap
            }

            try {
                FileOutputStream(destFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.PNG, 90, out)
                }
            } finally {
                if (scaled !== sourceBitmap) {
                    scaled.recycle()
                }
            }
            destFile
        }

    suspend fun deletePreview(noteId: Long): Unit = withContext(Dispatchers.IO) {
        val file = fileForNote(noteId)
        if (file.exists()) {
            file.delete()
        }
    }

    companion object {
        const val MAX_PREVIEW_WIDTH_PX = 600
    }
}
