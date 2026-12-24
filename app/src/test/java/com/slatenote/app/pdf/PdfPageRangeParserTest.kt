package com.slatenote.app.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPageRangeParserTest {

    @Test
    fun parsesRangesSinglesDuplicatesAndBlankAsAll() {
        val parsed = PdfPageRangeParser.parse("1-3, 5, 8-10, 2, 5", totalPages = 12)
        assertEquals(
            PageRangeParseResult.Success(listOf(0, 1, 2, 4, 7, 8, 9)),
            parsed
        )

        val all = PdfPageRangeParser.parse("   ", totalPages = 4)
        assertEquals(
            PageRangeParseResult.Success(listOf(0, 1, 2, 3)),
            all
        )
    }

    @Test
    fun rejectsOutOfBoundsReversedAndMalformedInputs() {
        assertTrue(PdfPageRangeParser.parse("0-3", 5) is PageRangeParseResult.Error)
        assertTrue(PdfPageRangeParser.parse("1-6", 5) is PageRangeParseResult.Error)
        assertTrue(PdfPageRangeParser.parse("4-2", 5) is PageRangeParseResult.Error)
        assertTrue(PdfPageRangeParser.parse("1, , 3", 5) is PageRangeParseResult.Error)
        assertTrue(PdfPageRangeParser.parse("abc", 5) is PageRangeParseResult.Error)
        assertTrue(PdfPageRangeParser.parse("1-2-3", 5) is PageRangeParseResult.Error)
        assertTrue(PdfPageRangeParser.parse("1", 0) is PageRangeParseResult.Error)
    }
}
