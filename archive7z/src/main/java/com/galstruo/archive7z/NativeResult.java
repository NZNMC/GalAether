package com.galstruo.archive7z;

/**
 * Result of one native extraction.
 *
 * IMPORTANT: the JNI code (jni/SevenZipJni.cpp, makeResult) constructs this
 * class through the exact constructor signature
 *   (ILjava/lang/String;Ljava/lang/String;II)V
 * i.e. (int code, String message, String missingVolume, int fileCount,
 *       int skippedUnsafe).
 * Do not change the constructor parameters or their order without changing
 * the C++ side as well. consumer-rules.pro keeps this class from R8.
 *
 * The code constants below MUST match the kResult* values in SevenZipJni.cpp.
 */
public final class NativeResult {
    public static final int OK = 0;
    public static final int NEED_PASSWORD = 1;
    public static final int WRONG_PASSWORD = 2;
    public static final int MISSING_VOLUME = 3;
    public static final int NOT_ARCHIVE = 4;
    public static final int CORRUPT = 5;
    public static final int UNSUPPORTED_METHOD = 6;
    public static final int CANCELLED = 7;
    public static final int IO_ERROR = 8;
    public static final int DISK_FULL = 9;
    public static final int OPEN_FAILED = 10;
    public static final int OUT_OF_MEMORY = 11;
    public static final int INTERNAL = 99;

    /** One of the constants above. */
    public final int code;
    /** Technical detail for logs. Never shown to the user as-is. May be null. */
    public final String message;
    /** File name of the first missing volume, when code == MISSING_VOLUME. May be null. */
    public final String missingVolume;
    /** Number of files written to disk. */
    public final int fileCount;
    /** Number of entries skipped because their path was unsafe (e.g. "../"). */
    public final int skippedUnsafe;

    public NativeResult(int code, String message, String missingVolume, int fileCount, int skippedUnsafe) {
        this.code = code;
        this.message = message;
        this.missingVolume = missingVolume;
        this.fileCount = fileCount;
        this.skippedUnsafe = skippedUnsafe;
    }

    /** Convenience for failures created on the Java side. */
    public static NativeResult failure(int code, String message) {
        return new NativeResult(code, message, null, 0, 0);
    }

    public boolean isOk() {
        return code == OK;
    }

    /** True when asking the user for a (new) password makes sense. */
    public boolean needsPassword() {
        return code == NEED_PASSWORD || code == WRONG_PASSWORD;
    }

    public static String codeName(int code) {
        switch (code) {
            case OK: return "OK";
            case NEED_PASSWORD: return "NEED_PASSWORD";
            case WRONG_PASSWORD: return "WRONG_PASSWORD";
            case MISSING_VOLUME: return "MISSING_VOLUME";
            case NOT_ARCHIVE: return "NOT_ARCHIVE";
            case CORRUPT: return "CORRUPT";
            case UNSUPPORTED_METHOD: return "UNSUPPORTED_METHOD";
            case CANCELLED: return "CANCELLED";
            case IO_ERROR: return "IO_ERROR";
            case DISK_FULL: return "DISK_FULL";
            case OPEN_FAILED: return "OPEN_FAILED";
            case OUT_OF_MEMORY: return "OUT_OF_MEMORY";
            case INTERNAL: return "INTERNAL";
            default: return "UNKNOWN(" + code + ")";
        }
    }

    @Override
    public String toString() {
        return "NativeResult{" + codeName(code)
                + ", files=" + fileCount
                + ", skippedUnsafe=" + skippedUnsafe
                + (missingVolume != null ? ", missingVolume=" + missingVolume : "")
                + (message != null ? ", message=" + message : "")
                + "}";
    }
}
