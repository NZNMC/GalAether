package com.galstruo.app.data.download

import org.junit.Assert.*
import org.junit.Test

class ResumeRangeTest {
    @Test fun resumeRequiresMatchingOffsetLengthAndTotal() {
        assertEquals(100L, resumeTotal("bytes 20-99/100", 20, 80))
        assertNull(resumeTotal("bytes 0-99/100", 20, 100))
        assertNull(resumeTotal("bytes 20-99/100", 20, 79))
        assertNull(resumeTotal("bytes 20-101/100", 20, 82))
        assertNull(resumeTotal("bytes */100", 20, -1))
    }
}
