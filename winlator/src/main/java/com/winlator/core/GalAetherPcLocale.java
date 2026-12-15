package com.winlator.core;

import android.content.Context;

import com.winlator.xenvironment.RootFS;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/**
 * GalAether: Windows locale (code page) and CJK font setup for PC mode.
 * Wrong code page -> garbled text; no CJK font in the prefix -> square boxes.
 * The GalAether container is shared by every PC game, so the locale part runs on every launch.
 */
public final class GalAetherPcLocale {
    /** Default locale for every PC game. Change it here only. */
    public static final String DEFAULT_LOCALE = "ja_JP";
    /** Intent extra carrying the per-game locale (ja_JP / zh_CN / zh_TW / en_US / ko_KR). */
    public static final String EXTRA_LOCALE = "galaether_locale";

    private static final String LOCALE_PACK_ASSET = "pc_locales.tzst";
    private static final String LOCALE_PACK_MARKER = "usr/lib/locale/.galaether_locales.v2";
    private static final String CJK_FONTS_MARKER = "galaether_cjkfonts.v1";
    private static final File ANDROID_FONTS_DIR = new File("/system/fonts");

    private static final String KEY_NLS = "System\\CurrentControlSet\\Control\\Nls";
    private static final String KEY_FONTS = "Software\\Microsoft\\Windows NT\\CurrentVersion\\Fonts";
    private static final String KEY_FONTS_9X = "Software\\Microsoft\\Windows\\CurrentVersion\\Fonts";
    private static final String KEY_FONT_SUBSTITUTES = "Software\\Microsoft\\Windows NT\\CurrentVersion\\FontSubstitutes";
    private static final String KEY_FONT_LINK = "Software\\Microsoft\\Windows NT\\CurrentVersion\\FontLink\\SystemLink";
    private static final String KEY_INTERNATIONAL = "Control Panel\\International";
    private static final String KEY_WINE_REPLACEMENTS = "Software\\Wine\\Fonts\\Replacements";

    /** Japanese / Chinese gothic (sans) faces that games ask for. */
    private static final String[] SANS_FACES = {
        "MS Gothic", "MS PGothic", "MS UI Gothic",
        "\uFF2D\uFF33 \u30B4\u30B7\u30C3\u30AF", "\uFF2D\uFF33 \uFF30\u30B4\u30B7\u30C3\u30AF",
        "Meiryo", "Meiryo UI", "\u30E1\u30A4\u30EA\u30AA", "Yu Gothic", "Yu Gothic UI",
        "Microsoft YaHei", "Microsoft YaHei UI", "\u5FAE\u8F6F\u96C5\u9ED1", "SimHei", "\u9ED1\u4F53",
        "Microsoft JhengHei", "\u5FAE\u8EDF\u6B63\u9ED1\u9AD4", "Arial Unicode MS"
    };
    /** Mincho / Song / Ming (serif) faces. */
    private static final String[] SERIF_FACES = {
        "MS Mincho", "MS PMincho",
        "\uFF2D\uFF33 \u660E\u671D", "\uFF2D\uFF33 \uFF30\u660E\u671D", "Yu Mincho",
        "SimSun", "NSimSun", "\u5B8B\u4F53", "\u65B0\u5B8B\u4F53",
        "MingLiU", "PMingLiU", "\u7D30\u660E\u9AD4", "\u65B0\u7D30\u660E\u9AD4"
    };
    /** Western UI faces that get a CJK fallback through FontLink. */
    private static final String[] LINKED_FACES = {
        "Tahoma", "MS Shell Dlg", "MS Shell Dlg 2", "Microsoft Sans Serif", "Segoe UI", "Arial", "Times New Roman"
    };

    private GalAetherPcLocale() {}

    /** Maps any input to one of ja_JP / zh_CN / zh_TW / en_US / ko_KR (unknown -> DEFAULT_LOCALE). */
    public static String normalize(String locale) {
        if (locale == null) return DEFAULT_LOCALE;
        String value = locale.trim().replace('-', '_');
        int dot = value.indexOf('.');
        if (dot >= 0) value = value.substring(0, dot);
        switch (value.toLowerCase(Locale.ENGLISH)) {
            case "ja_jp": return "ja_JP";
            case "zh_cn": return "zh_CN";
            case "zh_tw": return "zh_TW";
            case "en_us": return "en_US";
            case "ko_kr": return "ko_KR";
            default: return DEFAULT_LOCALE;
        }
    }

    public static int codePage(String locale) {
        switch (normalize(locale)) {
            case "zh_CN": return 936;
            case "zh_TW": return 950;
            case "ko_KR": return 949;
            case "en_US": return 1252;
            default: return 932;
        }
    }

    /** OEM code page: same as ANSI except English (437). */
    public static int oemCodePage(String locale) {
        return "en_US".equals(normalize(locale)) ? 437 : codePage(locale);
    }

    public static int macCodePage(String locale) {
        switch (normalize(locale)) {
            case "zh_CN": return 10008;
            case "zh_TW": return 10002;
            case "ko_KR": return 10003;
            case "en_US": return 10000;
            default: return 10001;
        }
    }

    /** Windows LANGID as 4 hex digits. */
    public static String localeId(String locale) {
        switch (normalize(locale)) {
            case "zh_CN": return "0804";
            case "zh_TW": return "0404";
            case "ko_KR": return "0412";
            case "en_US": return "0409";
            default: return "0411";
        }
    }

    public static String localeName(String locale) {
        return normalize(locale).replace('_', '-');
    }

    public static String unixLocale(String locale) {
        return normalize(locale) + ".UTF-8";
    }

    private static String cjkSuffix(String locale) {
        switch (normalize(locale)) {
            case "zh_CN": return "SC";
            case "zh_TW": return "TC";
            case "ko_KR": return "KR";
            default: return "JP";
        }
    }

    /** Extracts the glibc locales (ja_JP/zh_CN/zh_TW/ko_KR; en_US is in the rootfs) into the rootfs once. Returns true if it extracted now. */
    public static boolean ensureLocalePack(Context context, File rootDir) {
        File marker = new File(rootDir, LOCALE_PACK_MARKER);
        if (marker.isFile()) return false;
        boolean ok = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, LOCALE_PACK_ASSET, rootDir);
        if (ok) FileUtils.writeString(marker, String.valueOf(System.currentTimeMillis()));
        return ok;
    }

    /** LANG / LC_ALL decide the ANSI code page Wine uses. */
    public static void putEnvVars(EnvVars envVars, File rootDir, String locale) {
        String value = unixLocale(locale);
        envVars.put("LANG", value);
        envVars.put("LC_ALL", value);
        File localeDir = new File(rootDir, "usr/lib/locale");
        if (localeDir.isDirectory()) envVars.put("LOCPATH", localeDir.getAbsolutePath());
    }

    /** Copies the phone's CJK fonts into C:\\windows\\Fonts once per container. Returns true if it changed the prefix. */
    public static boolean ensureCjkFonts(File rootDir) {
        File marker = new File(rootDir, RootFS.USER_CONFIG_PATH + "/" + CJK_FONTS_MARKER);
        if (marker.isFile()) return false;
        File[] sources = ANDROID_FONTS_DIR.listFiles();
        if (sources == null) return false;
        File fontsDir = getFontsDir(rootDir);
        if (!fontsDir.isDirectory() && !fontsDir.mkdirs()) return false;

        ArrayList<String[]> registered = new ArrayList<>();
        for (File source : sources) {
            String name = source.getName();
            if (!isWantedFont(name)) continue;
            File target = new File(fontsDir, name);
            try {
                if (!target.isFile() || target.length() != source.length()) {
                    Files.copy(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                registered.add(new String[]{stripExtension(name) + " (TrueType)", name});
            }
            catch (Exception e) {
                target.delete();
            }
        }
        if (registered.isEmpty()) return false;

        File systemReg = getSystemRegFile(rootDir);
        if (systemReg.isFile()) {
            String[][] items = registered.toArray(new String[0][]);
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(systemReg)) {
                registryEditor.setCreateKeyIfNotExist(true);
                registryEditor.setStringValues(KEY_FONTS, items);
                registryEditor.setStringValues(KEY_FONTS_9X, items);
            }
            catch (Exception e) {
                return true;
            }
        }
        File configDir = marker.getParentFile();
        if (configDir != null && !configDir.isDirectory()) configDir.mkdirs();
        FileUtils.writeString(marker, String.valueOf(System.currentTimeMillis()));
        return true;
    }

    /** Writes code page, locale and font mapping for this game. Never throws. */
    public static void applyPerLaunch(File rootDir, String locale) {
        String loc = normalize(locale);
        String id = localeId(loc);
        String[] fonts = resolveFonts(rootDir, loc);

        File systemReg = getSystemRegFile(rootDir);
        if (systemReg.isFile()) {
            try (WineRegistryEditor r = new WineRegistryEditor(systemReg)) {
                r.setCreateKeyIfNotExist(true);
                r.setStringValue(KEY_NLS + "\\CodePage", "ACP", String.valueOf(codePage(loc)));
                r.setStringValue(KEY_NLS + "\\CodePage", "OEMCP", String.valueOf(oemCodePage(loc)));
                r.setStringValue(KEY_NLS + "\\CodePage", "MACCP", String.valueOf(macCodePage(loc)));
                r.setStringValue(KEY_NLS + "\\Language", "Default", id);
                r.setStringValue(KEY_NLS + "\\Language", "InstallLanguage", id);
                r.setStringValue(KEY_NLS + "\\Locale", null, "0000" + id);
                if (fonts != null) {
                    for (String face : SANS_FACES) r.setStringValue(KEY_FONT_SUBSTITUTES, face, fonts[1]);
                    for (String face : SERIF_FACES) r.setStringValue(KEY_FONT_SUBSTITUTES, face, fonts[2]);
                    String link = fonts[0] + "," + fonts[1];
                    for (String face : LINKED_FACES) r.setMultiStringValue(KEY_FONT_LINK, face, link);
                }
            }
            catch (Exception ignored) {}
        }

        File userReg = getUserRegFile(rootDir);
        if (userReg.isFile()) {
            try (WineRegistryEditor r = new WineRegistryEditor(userReg)) {
                r.setCreateKeyIfNotExist(true);
                r.setStringValue(KEY_INTERNATIONAL, "Locale", "0000" + id);
                r.setStringValue(KEY_INTERNATIONAL, "LocaleName", localeName(loc));
                if (fonts != null) {
                    for (String face : SANS_FACES) r.setStringValue(KEY_WINE_REPLACEMENTS, face, fonts[1]);
                    for (String face : SERIF_FACES) r.setStringValue(KEY_WINE_REPLACEMENTS, face, fonts[2]);
                }
            }
            catch (Exception ignored) {}
        }
    }

    /** {fontFile, sansFace, serifFace} available in the prefix, or null. */
    private static String[] resolveFonts(File rootDir, String locale) {
        File fontsDir = getFontsDir(rootDir);
        String suffix = cjkSuffix(locale);
        String sans = findFont(fontsDir, "NotoSansCJK");
        if (sans != null) {
            String sansFace = "Noto Sans CJK " + suffix;
            String serifFace = findFont(fontsDir, "NotoSerifCJK") != null ? "Noto Serif CJK " + suffix : sansFace;
            return new String[]{sans, sansFace, serifFace};
        }
        String fallback = findFont(fontsDir, "DroidSansFallback");
        if (fallback != null) return new String[]{fallback, "Droid Sans Fallback", "Droid Sans Fallback"};
        return null;
    }

    private static String findFont(File dir, String prefix) {
        String[] names = dir.list();
        if (names == null) return null;
        Arrays.sort(names);
        String found = null;
        for (String name : names) {
            if (!name.startsWith(prefix) || !isWantedFont(name)) continue;
            if (name.contains("Full")) return name;
            if (found == null) found = name;
        }
        return found;
    }

    private static boolean isWantedFont(String name) {
        String lower = name.toLowerCase(Locale.ENGLISH);
        if (!(lower.endsWith(".ttc") || lower.endsWith(".otf") || lower.endsWith(".ttf"))) return false;
        if (name.startsWith("NotoSansCJK") || name.startsWith("NotoSerifCJK")) return lower.contains("regular");
        return name.startsWith("DroidSansFallback");
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static File getFontsDir(File rootDir) {
        return new File(rootDir, RootFS.WINEPREFIX + "/drive_c/windows/Fonts");
    }

    private static File getSystemRegFile(File rootDir) {
        return new File(rootDir, RootFS.WINEPREFIX + "/system.reg");
    }

    private static File getUserRegFile(File rootDir) {
        return new File(rootDir, RootFS.WINEPREFIX + "/user.reg");
    }
}
