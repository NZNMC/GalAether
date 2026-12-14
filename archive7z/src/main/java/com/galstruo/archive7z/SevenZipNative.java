package com.galstruo.archive7z;

/**
 * Raw JNI entry points of lib7zjni.so. Use {@link SevenZip} instead.
 *
 * Method names map to the exported C symbols
 *   Java_com_galstruo_archive7z_SevenZipNative_nativeExtract
 *   Java_com_galstruo_archive7z_SevenZipNative_nativeVersion
 * so the class name and package must not change.
 */
final class SevenZipNative {
    static final String LIB_NAME = "7zjni";

    private static final Throwable LOAD_ERROR;

    static {
        Throwable error = null;
        try {
            System.loadLibrary(LIB_NAME);
        } catch (Throwable t) {
            // Plain JVM unit tests, or a device whose ABI we do not ship.
            error = t;
        }
        LOAD_ERROR = error;
    }

    private SevenZipNative() {
    }

    static boolean isLoaded() {
        return LOAD_ERROR == null;
    }

    static Throwable loadError() {
        return LOAD_ERROR;
    }

    /**
     * @param archive  absolute path of the archive (for split sets: the first volume)
     * @param outDir   absolute path of the destination folder
     * @param password null when the user has not given one
     * @param listener may be null
     * @return the result; null only on an internal JNI failure
     */
    static native NativeResult nativeExtract(String archive, String outDir, String password,
                                             ExtractListener listener);

    static native String nativeVersion();
}
