package com.slatenote.app.pdf

enum class PdfPageSize(val widthPt: Int, val heightPt: Int) {
    A4(595, 842),
    LETTER(612, 792),
    FIT_TO_IMAGE(0, 0)
}

enum class PdfOrientation {
    AUTO,
    PORTRAIT,
    LANDSCAPE
}

enum class PdfFontSize(val bodyPt: Float, val titlePt: Float, val metaPt: Float) {
    SMALL(10f, 16f, 8.5f),
    MEDIUM(12f, 18f, 9.5f),
    LARGE(14f, 20f, 10.5f)
}

enum class PdfMargin(val marginPt: Float) {
    NONE(0f),
    SMALL(16f),
    STANDARD(36f)
}

enum class ImagePdfQuality(val maxEdgePx: Int, val jpegQuality: Int) {
    HIGH(1800, 88),
    BALANCED(1400, 75),
    COMPACT(1000, 60)
}

enum class ImageColorFilter {
    ORIGINAL,
    GRAYSCALE,
    DOCUMENT_SCAN
}
