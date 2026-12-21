package com.winlator.core;

/** Only stage codes cross the Activity boundary. A dark scene is not proof of a crash. */
public final class PcDiagnosis {
    public static final int WAITING = 0, FILE_MANAGER = 1, WINDOW = 2, DRAWING = 3,
            DARK = 4, VISIBLE = 5, EARLY_EXIT = 6, DRIVER = 7, SURFACE = 8, PROGRAM = 9;
    public static final int SAMPLES = 3;
    private PcDiagnosis() {}

    public static String programName(String wmClass) {
        if (wmClass == null) return "";
        int end = wmClass.indexOf('\0');
        String name = (end >= 0 ? wmClass.substring(0, end) : wmClass).trim();
        return name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    }

    public static boolean isGameWindow(String app) {
        switch (programName(app).toLowerCase(java.util.Locale.ROOT)) {
            case "": case "wine": case "wine.exe": case "wine64.exe": case "wineserver.exe":
            case "start.exe.so": case "plugplay.exe": case "winefile.exe": case "rpcss.exe":
            case "svchost.exe": case "winedevice.exe": case "winemenubuilder.exe":
            case "msiexec.exe": case "regedit.exe": case "control.exe": case "dllhost.exe":
            case "werfault.exe": case "crashpad_handler.exe": case "unitycrashhandler64.exe":
            case "unitycrashhandler32.exe": case "steamwebhelper.exe":
            case "wfm.exe": case "explorer.exe": case "services.exe": case "wineboot.exe":
            case "winhandler.exe": case "winedbg.exe": case "conhost.exe": case "rundll32.exe":
            case "winecfg.exe": case "taskmgr.exe": case "cmd.exe":
                return false;
            default: return true;
        }
    }

    // Allow a small number of highlights (e.g. the mouse pointer). A lone bright channel counts.
    public static boolean nearBlack(int[] pixels) {
        if (pixels.length == 0) return false;
        int lit = 0;
        for (int color : pixels) {
            if (((color >>> 16) & 255) > 16 || ((color >>> 8) & 255) > 16 || (color & 255) > 16) lit++;
        }
        return lit * 100 <= pixels.length;
    }

    public static int stage(boolean mapped, boolean drew, boolean retried, boolean terminated) {
        if (mapped) return drew ? DRAWING : WINDOW;
        if (retried) return FILE_MANAGER;
        return terminated ? EARLY_EXIT : WAITING;
    }

    public static String advice(int stage) {
        switch (stage) {
            case WAITING: return "还没检测到游戏窗口。首次启动可能较慢，长时间无响应请检查 EXE。";
            case FILE_MANAGER: return "打开了文件管理器，已请求重启主程序。若仍未进入游戏，请重新选择 EXE。";
            case WINDOW: return "窗口已打开，尚未收到画面更新。可先重绘画面。";
            case DRAWING: return "收到了窗口更新。画面仍黑时，可检测亮度或换一个图形方案。";
            case DARK: return "连续三次采样都接近全黑。可能是场景过渡，请先重绘或跳过片头，再尝试其他图形方案。";
            case VISIBLE: return "采样中有可见内容。若只有边框或鼠标，请尝试兼容窗口或其他渲染器。";
            case EARLY_EXIT: return "运行环境在出现游戏窗口前退出了。请检查主程序和游戏文件是否完整。";
            case DRIVER: return "图形驱动未能加载。请检查可用空间和 PC 运行包。";
            case SURFACE: return "游戏画面初始化超时。请在前台重试。";
            case PROGRAM: return "无法打开游戏主程序。请检查路径、读取权限和 EXE。";
            default: return "";
        }
    }
}
