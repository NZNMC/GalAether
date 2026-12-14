package com.galstruo.archive7z;

import java.io.File;

/**
 * Public entry point of the archive7z module.
 *
 * extract() is blocking and can take minutes for large games: always call it
 * from a background thread (the extraction foreground service).
 * It never throws; every problem comes back as a {@link NativeResult} code.
 */
public final class SevenZip {
    private SevenZip() {
    }

    /** False on plain JVM tests or unsupported ABIs. */
    public static boolean isAvailable() {
        return SevenZipNative.isLoaded();
    }

    /** Why the native library could not be loaded, or null if it loaded fine. */
    public static String loadErrorMessage() {
        Throwable t = SevenZipNative.loadError();
        return t == null ? null : t.getClass().getSimpleName() + ": " + t.getMessage();
    }

    /** 7-Zip version string (e.g. "26.06"), or null if the library is unavailable. */
    public static String version() {
        if (!isAvailable()) return null;
        try {
            return SevenZipNative.nativeVersion();
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Extracts {@code archive} into {@code outDir}.
     *
     * @param archive  the archive, or the first volume of a split set
     *                 (.7z.001 / .part1.rar / .zip.001)
     * @param outDir   destination folder; created if missing
     * @param password null or empty when no password was given
     * @param listener progress / cancel callback, may be null
     */
    public static NativeResult extract(File archive, File outDir, String password,
                                       ExtractListener listener) {
        if (archive == null || outDir == null) {
            return NativeResult.failure(NativeResult.INTERNAL, "archive or outDir is null");
        }
        if (!isAvailable()) {
            return NativeResult.failure(NativeResult.INTERNAL,
                    "native library not loaded: " + loadErrorMessage());
        }
        if (!archive.isFile()) {
            return NativeResult.failure(NativeResult.OPEN_FAILED,
                    "archive not found: " + archive.getAbsolutePath());
        }
        String pwd = (password == null || password.isEmpty()) ? null : password;
        try {
            NativeResult r = SevenZipNative.nativeExtract(
                    archive.getAbsolutePath(), outDir.getAbsolutePath(), pwd, listener);
            if (r == null) {
                return NativeResult.failure(NativeResult.INTERNAL, "native returned null");
            }
            return r;
        } catch (OutOfMemoryError e) {
            return NativeResult.failure(NativeResult.OUT_OF_MEMORY, String.valueOf(e.getMessage()));
        } catch (Throwable t) {
            return NativeResult.failure(NativeResult.INTERNAL,
                    t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }
}
