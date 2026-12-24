package com.slatenote.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FtsQuerySanitizerTest {

    @Test
    fun buildsPrefixTokensAndStripsSpecialChars() {
        assertEquals("slate* note*", FtsQuerySanitizer.buildPrefixQuery("  slate, note! "))
        assertEquals("android* 8*", FtsQuerySanitizer.buildPrefixQuery("android: \"8\" *"))
        assertEquals("", FtsQuerySanitizer.buildPrefixQuery("   ---   "))
    }
}
