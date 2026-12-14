package com.galstruo.archive7z;

/**
 * Progress callback for {@link SevenZip#extract}.
 *
 * IMPORTANT: the JNI code looks these methods up by name and signature:
 *   onStart    (JI)V
 *   onProgress (JJ)Z
 * Keep the names and parameter types exactly as they are.
 *
 * Both methods may be called from a native worker thread, not the thread
 * that called extract(). Do not touch UI from here directly.
 */
public interface ExtractListener {
    /** Called once after the archive is opened, before any file is written. */
    void onStart(long totalBytes, int fileCount);

    /**
     * Called at most about once per MB written, and once at the end.
     *
     * @return true to continue, false to cancel. Throwing also cancels.
     */
    boolean onProgress(long doneBytes, long totalBytes);
}
