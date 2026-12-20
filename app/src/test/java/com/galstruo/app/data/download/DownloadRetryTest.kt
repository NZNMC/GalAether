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

    @Test fun doNotSpliceTwoFilesWhenAValidatorDisappears() {
        assertEquals(false, canAppendRange(4096, null, null))
        assertEquals(false, canAppendRange(4096, "abc", null))
        assertEquals(false, canAppendRange(4096, "abc", "def"))
        assertEquals(false, canAppendRange(4096, "W/abc", "W/abc"))
        assertEquals(true, canAppendRange(4096, "abc", "abc"))
        assertEquals(true, canAppendRange(0, null, null))
    }

    @Test fun sameLengthDoesNotProveTheRemoteFileIsUnchanged() {
        assertEquals(false, confirmedComplete(800, 800, "old", "new"))
        assertEquals(false, confirmedComplete(800, 800, null, null))
        assertEquals(false, confirmedComplete(800, 800, "W/tag", "W/tag"))
        assertEquals(true, confirmedComplete(800, 800, "tag", "tag"))
    }

    @Test fun sameNamedDownloadDoesNotReplaceExistingFilesOrStagingFiles() {
        val root = java.nio.file.Files.createTempDirectory("download-test").toFile()
        try {
            val dir = root.resolve("saved").also { it.mkdir() }
            val src = root.resolve("game.zip").also { it.writeText("new") }
            dir.resolve(src.name).writeText("owned")
            dir.resolve("game.zip.part").writeText("partial")
            val saved = DownloadPlacement.copyVerified(src, dir)
            assertEquals("new", saved.readText())
            assertEquals("owned", dir.resolve(src.name).readText())
            assertEquals("partial", dir.resolve("game.zip.part").readText())
        } finally { root.deleteRecursively() }
    }
}
