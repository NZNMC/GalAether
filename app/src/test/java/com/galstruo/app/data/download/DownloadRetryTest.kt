package com.galstruo.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadRetryTest {
    @Test fun disconnectsDoNotUseUpRetriesAndProgressResetsFailures() {
        var failures = 8
        repeat(60) { failures = nextDownloadRetry(failures, advanced = false, offline = true)!! }
        assertEquals(8, failures)
        assertEquals(1, nextDownloadRetry(failures, advanced = true, offline = false))
    }

    @Test fun stalledServerHasABoundedNumberOfRetries() {
        var failures = 0
        repeat(10) { failures = nextDownloadRetry(failures, advanced = false, offline = false)!! }
        assertNull(nextDownloadRetry(failures, advanced = false, offline = false))
        assertEquals(1, nextDownloadRetry(failures, advanced = true, offline = false))
    }
}
