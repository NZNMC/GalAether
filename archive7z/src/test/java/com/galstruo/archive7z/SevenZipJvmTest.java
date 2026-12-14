package com.galstruo.archive7z;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import org.junit.Test;

/**
 * Plain JVM tests: lib7zjni.so is NOT loadable here (it is an Android arm64
 * library), so these check that the wrapper fails safely instead of crashing.
 * Real extraction is covered by on-device tests.
 */
public class SevenZipJvmTest {
    @Test
    public void libraryIsNotAvailableOnJvm() {
        assertFalse(SevenZip.isAvailable());
        assertNotNull(SevenZip.loadErrorMessage());
        assertNull(SevenZip.version());
    }

    @Test
    public void extractWithoutLibraryReturnsInternalInsteadOfThrowing() {
        NativeResult r = SevenZip.extract(new File("x.7z"), new File("out"), null, null);
        assertEquals(NativeResult.INTERNAL, r.code);
        assertFalse(r.isOk());
    }

    @Test
    public void nullArgumentsReturnInternal() {
        assertEquals(NativeResult.INTERNAL, SevenZip.extract(null, new File("o"), null, null).code);
        assertEquals(NativeResult.INTERNAL, SevenZip.extract(new File("a"), null, null, null).code);
    }

    @Test
    public void codeValuesMatchNativeSide() {
        // Must match kResult* in jni/SevenZipJni.cpp.
        assertEquals(0, NativeResult.OK);
        assertEquals(1, NativeResult.NEED_PASSWORD);
        assertEquals(2, NativeResult.WRONG_PASSWORD);
        assertEquals(3, NativeResult.MISSING_VOLUME);
        assertEquals(4, NativeResult.NOT_ARCHIVE);
        assertEquals(5, NativeResult.CORRUPT);
        assertEquals(6, NativeResult.UNSUPPORTED_METHOD);
        assertEquals(7, NativeResult.CANCELLED);
        assertEquals(8, NativeResult.IO_ERROR);
        assertEquals(9, NativeResult.DISK_FULL);
        assertEquals(10, NativeResult.OPEN_FAILED);
        assertEquals(11, NativeResult.OUT_OF_MEMORY);
        assertEquals(99, NativeResult.INTERNAL);
    }

    @Test
    public void passwordHelpers() {
        assertTrue(NativeResult.failure(NativeResult.NEED_PASSWORD, null).needsPassword());
        assertTrue(NativeResult.failure(NativeResult.WRONG_PASSWORD, null).needsPassword());
        assertFalse(NativeResult.failure(NativeResult.CORRUPT, null).needsPassword());
        assertEquals("UNKNOWN(42)", NativeResult.codeName(42));
    }
}
