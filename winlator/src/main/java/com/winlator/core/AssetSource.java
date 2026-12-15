package com.winlator.core;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.TreeSet;

/**
 * GalAether modification (WINLATOR_CHANGES.md entry 11).
 *
 * Winlator's large assets (rootfs, box64, graphics drivers, dxwrapper, ...) are not
 * bundled inside the GalAether APK. They are delivered as a separately downloaded
 * "runtime pack" that is unpacked into {@code filesDir/winlator_assets}.
 *
 * Every asset read goes through this class: the runtime pack directory is tried
 * first, and the APK's AssetManager is used as a fallback. Paths use the same
 * relative form as AssetManager (for example "graphics_driver/zink-22.2.5.tzst").
 *
 * filesDir is shared by all processes of the application, so the main process
 * (which downloads the pack) and the :winlator process (which reads it) see the
 * same directory.
 */
public final class AssetSource {
    private static final String TAG = "AssetSource";
    public static final String PACK_DIR_NAME = "winlator_assets";
    /** Written by the runtime-pack downloader once every file has been verified. */
    public static final String READY_MARKER = ".pack_ready";
    private static final String[] EMPTY = new String[0];

    private AssetSource() {}

    public static File getPackDir(Context context) {
        return new File(context.getFilesDir(), PACK_DIR_NAME);
    }

    /** True when the downloader has finished and verified the whole runtime pack. */
    public static boolean isPackReady(Context context) {
        return new File(getPackDir(context), READY_MARKER).isFile();
    }

    /**
     * Normalizes an asset path to AssetManager form. Returns null for paths that try
     * to leave the pack directory (".." segments).
     */
    static String normalize(String path) {
        if (path == null) return null;
        String p = path.replace('\\', '/');
        while (p.startsWith("/")) p = p.substring(1);
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        StringBuilder sb = new StringBuilder();
        for (String segment : p.split("/")) {
            if (segment.isEmpty() || segment.equals(".")) continue;
            if (segment.equals("..")) return null;
            if (sb.length() > 0) sb.append('/');
            sb.append(segment);
        }
        return sb.toString();
    }

    /** Location of the path inside the runtime pack, or null if the path is invalid. */
    public static File getPackFile(Context context, String path) {
        String p = normalize(path);
        if (p == null) return null;
        File packDir = getPackDir(context);
        return p.isEmpty() ? packDir : new File(packDir, p);
    }

    private static boolean isHiddenPackEntry(String name) {
        return name.equals(READY_MARKER) || name.endsWith(".part") || name.endsWith(".tmp");
    }

    /** Opens the asset, preferring the runtime pack. Throws if it exists in neither place. */
    public static InputStream open(Context context, String path) throws IOException {
        File file = getPackFile(context, path);
        if (file != null && file.isFile()) {
            return new BufferedInputStream(new FileInputStream(file), StreamUtils.BUFFER_SIZE);
        }
        String p = normalize(path);
        if (p == null || p.isEmpty()) throw new FileNotFoundException(String.valueOf(path));
        return context.getAssets().open(p);
    }

    /** Reads the whole asset into memory, or returns null if it cannot be read. */
    public static byte[] readBytes(Context context, String path) {
        try (InputStream inStream = open(context, path)) {
            return StreamUtils.copyToByteArray(inStream);
        }
        catch (IOException e) {
            return null;
        }
    }

    /** True if the path is a regular file in the runtime pack or in the APK assets. */
    public static boolean isFile(Context context, String path) {
        File file = getPackFile(context, path);
        if (file != null && file.isFile()) return true;
        String p = normalize(path);
        if (p == null || p.isEmpty()) return false;
        try (InputStream inStream = context.getAssets().open(p)) {
            return inStream != null;
        }
        catch (IOException e) {
            return false;
        }
    }

    /** Same contract as the original FileUtils.isDirectory: a non-empty directory. */
    public static boolean isDirectory(Context context, String path) {
        File file = getPackFile(context, path);
        if (file != null && file.isDirectory()) {
            String[] names = file.list();
            if (names != null) {
                for (String name : names) {
                    if (!isHiddenPackEntry(name)) return true;
                }
            }
        }
        String p = normalize(path);
        if (p == null) return false;
        try {
            String[] names = context.getAssets().list(p);
            return names != null && names.length > 0;
        }
        catch (IOException e) {
            return false;
        }
    }

    public static boolean exists(Context context, String path) {
        return isFile(context, path) || isDirectory(context, path);
    }

    /**
     * Lists the direct children of a directory: the union of the runtime pack and the
     * APK assets, sorted and without duplicates. Never returns null.
     */
    public static String[] list(Context context, String path) {
        TreeSet<String> result = new TreeSet<>();
        File file = getPackFile(context, path);
        if (file != null && file.isDirectory()) {
            String[] names = file.list();
            if (names != null) {
                for (String name : names) {
                    if (!isHiddenPackEntry(name)) result.add(name);
                }
            }
        }
        String p = normalize(path);
        if (p != null) {
            try {
                String[] names = context.getAssets().list(p);
                if (names != null) {
                    for (String name : names) result.add(name);
                }
            }
            catch (IOException e) {
                Log.w(TAG, "list failed for " + p, e);
            }
        }
        return result.isEmpty() ? EMPTY : result.toArray(EMPTY);
    }

    /** Size in bytes of the asset, or 0 if it cannot be found. */
    public static long length(Context context, String path) {
        File file = getPackFile(context, path);
        if (file != null && file.isFile()) return file.length();
        String p = normalize(path);
        if (p == null || p.isEmpty()) return 0;
        try (AssetFileDescriptor fd = context.getAssets().openFd(p)) {
            long length = fd.getLength();
            if (length >= 0) return length;
        }
        catch (IOException e) {
            // Compressed assets cannot be opened as a file descriptor; fall through.
        }
        try (InputStream inStream = context.getAssets().open(p)) {
            return inStream.available();
        }
        catch (IOException e) {
            return 0;
        }
    }
}
