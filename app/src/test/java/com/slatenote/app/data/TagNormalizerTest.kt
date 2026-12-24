package com.slatenote.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TagNormalizerTest {

    @Test
    fun normalizesLowercaseTrimsAndDeduplicates() {
        assertEquals("work,ideas,android", TagNormalizer.normalize(" Work , IDEAS, , work , android "))
        assertEquals("", TagNormalizer.normalize("  , , "))
    }
}
