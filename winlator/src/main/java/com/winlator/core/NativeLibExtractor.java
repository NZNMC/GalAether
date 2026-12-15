package com.winlator.core;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.system.Os;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/*
 * GalAether change (see WINLATOR_CHANGES.md, entry 10):
 * Earlier builds kept native libraries uncompressed inside the APK
 * (extractNativeLibs=false), so nativeLibraryDir held no real files. Since
 * 1.7.7 the host app stores them deflated (useLegacyPackaging=true); this
 * helper still reads them straight from the APK, so it works either way.
 * PulseAudio is started as an executable and adrenotools loads its hook
 * libraries from a plain directory, so both need the libraries on disk.
 * This helper copies only the required libraries out of the APK into
 * filesDir/winlator_lib, once per installed build.
 */
public final class NativeLibExtractor {
    private static final String TAG = "NativeLibExtractor";
    private static final String DIR_NAME = "winlator_lib";
    private static final String STAMP_NAME = ".stamp";
    private static final String ABI = "arm64-v8a";
    private static final String[] LIBS = {
        "libc++_shared.so",
        "libhook_impl.so",
        "libmain_hook.so",
        "libfile_redirect_hook.so",
        "libgsl_alloc_hook.so",
        "libpulseaudio.so",
        "libpulse.so",
        "libpulsecore-13.0.so",
        "libpulsecommon-13.0.so",
        "libsndfile.so",
        "libltdl.so"
    };
    private static final Object lock = new Object();
    private static String cachedDir;

    private NativeLibExtractor() {}

    public static String getLibDir(Context context) {
        synchronized (lock) {
            if (cachedDir != null) return cachedDir;
            ApplicationInfo appInfo = context.getApplicationInfo();

            File nativeDir = new File(appInfo.nativeLibraryDir);
            if (allPresent(nativeDir)) {
                cachedDir = nativeDir.getAbsolutePath();
                return cachedDir;
            }

            File outDir = new File(context.getFilesDir(), DIR_NAME);
            File stampFile = new File(outDir, STAMP_NAME);
            String stamp = buildStamp(context, appInfo);
            if (allPresent(outDir) && stamp.equals(readText(stampFile))) {
                cachedDir = outDir.getAbsolutePath();
                return cachedDir;
            }

            if (extractAll(appInfo, outDir) && writeText(stampFile, stamp)) {
                cachedDir = outDir.getAbsolutePath();
                return cachedDir;
            }

            Log.e(TAG, "native library extraction failed, falling back to nativeLibraryDir");
            return appInfo.nativeLibraryDir;
        }
    }

    private static boolean allPresent(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        for (String name : LIBS) {
            File file = new File(dir, name);
            if (!file.isFile() || file.length() == 0) return false;
        }
        return true;
    }

    private static String buildStamp(Context context, ApplicationInfo appInfo) {
        long versionCode = 0;
        long lastUpdateTime = 0;
        try {
            PackageInfo packageInfo = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            lastUpdateTime = packageInfo.lastUpdateTime;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                versionCode = packageInfo.getLongVersionCode();
            }
            else versionCode = packageInfo.versionCode;
        }
        catch (Exception e) {
            Log.w(TAG, "getPackageInfo failed", e);
        }
        long apkLength = appInfo.sourceDir != null ? new File(appInfo.sourceDir).length() : 0;
        return versionCode + ":" + lastUpdateTime + ":" + apkLength;
    }

    private static ArrayList<String> apkPaths(ApplicationInfo appInfo) {
        ArrayList<String> paths = new ArrayList<>();
        if (appInfo.sourceDir != null) paths.add(appInfo.sourceDir);
        if (appInfo.splitSourceDirs != null) {
            for (String path : appInfo.splitSourceDirs) {
                if (path != null) paths.add(path);
            }
        }
        return paths;
    }

    private static boolean extractAll(ApplicationInfo appInfo, File outDir) {
        if (!outDir.isDirectory() && !outDir.mkdirs()) return false;
        chmod(outDir, 0771);
        boolean[] done = new boolean[LIBS.length];
        for (String apkPath : apkPaths(appInfo)) {
            try (ZipFile zipFile = new ZipFile(apkPath)) {
                for (int i = 0; i < LIBS.length; i++) {
                    if (done[i]) continue;
                    ZipEntry entry = zipFile.getEntry("lib/" + ABI + "/" + LIBS[i]);
                    if (entry == null) continue;
                    try (InputStream in = zipFile.getInputStream(entry)) {
                        done[i] = copyTo(in, new File(outDir, LIBS[i]));
                    }
                }
            }
            catch (Exception e) {
                Log.e(TAG, "unable to read " + apkPath, e);
            }
        }
        for (int i = 0; i < LIBS.length; i++) {
            if (!done[i]) {
                Log.e(TAG, "missing " + LIBS[i]);
                return false;
            }
        }
        return true;
    }

    private static boolean copyTo(InputStream in, File target) {
        File tmpFile = new File(target.getParentFile(), target.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmpFile)) {
            byte[] buffer = new byte[65536];
            int length;
            while ((length = in.read(buffer)) != -1) out.write(buffer, 0, length);
        }
        catch (Exception e) {
            Log.e(TAG, "copy failed: " + target.getName(), e);
            tmpFile.delete();
            return false;
        }
        if (target.exists() && !target.delete()) {
            tmpFile.delete();
            return false;
        }
        if (!tmpFile.renameTo(target)) {
            tmpFile.delete();
            return false;
        }
        chmod(target, 0755);
        return true;
    }

    private static void chmod(File file, int mode) {
        try {
            Os.chmod(file.getAbsolutePath(), mode);
        }
        catch (Exception e) {
            Log.w(TAG, "chmod failed: " + file, e);
        }
    }

    private static String readText(File file) {
        if (!file.isFile()) return null;
        try (InputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int)file.length()];
            int offset = 0;
            while (offset < data.length) {
                int n = in.read(data, offset, data.length - offset);
                if (n < 0) break;
                offset += n;
            }
            return new String(data, 0, offset, StandardCharsets.UTF_8);
        }
        catch (Exception e) {
            return null;
        }
    }

    private static boolean writeText(File file, String text) {
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            return true;
        }
        catch (Exception e) {
            Log.e(TAG, "unable to write stamp", e);
            return false;
        }
    }
}
