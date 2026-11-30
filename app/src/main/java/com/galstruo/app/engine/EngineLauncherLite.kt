package com.galstruo.app.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.Surface
import android.view.WindowManager
import com.core.engine.LaunchContract
import java.io.File
import java.util.Locale

// ---- engine 模块（:engine）里的宿主 Activity ----
import com.akira.tyranoemu.remote.ArtemisActivityClean
import com.akira.tyranoemu.remote.ArtemisActivityV1
import com.akira.tyranoemu.remote.ArtemisActivityV2
import com.akira.tyranoemu.remote.ArtemisActivityV6
import com.akira.tyranoemu.remote.Kirikiroid134
import com.akira.tyranoemu.remote.Kirikiroid139
import com.core.cmvs.CmvsActivity
import com.core.fvp.FvpActivity
import com.core.games.FramebufferGameActivity
import com.core.krkrsdl3.Krkrsdl3Activity
import com.core.siglus.SiglusActivity
import com.core.tyrano.TyranoActivity
import com.core.rpgmaker.RpgMakerActivity
import com.core.xsys35.Xs35Activity
import com.core.xsys4.Xs4Activity
import com.yuri.onscripter.ONScripter

// ---- engine 模块里的两个「协议实现」类，无法用字面量替代 ----
// NativeRuntimePack：大体积 .so（41MB/28MB/26MB…）首启从 assets/engine-runtime/<pack>.zip.xz
//   解压到 filesDir/engine_runtime/<pack>/。宿主进程只按绝对路径 dlopen，不解压则必然启动失败。
// EthornellDispatchRegistry：propietary 二进制记录格式（MAGIC 0x45444731 + SecureRandom token），
//   EthornellActivity 必须 claim 成功才创建运行时，无法在外部伪造。
import com.core.ethornell.EthornellDispatchRegistry
import com.core.nativeplugin.NativeRuntimePack

/**
 * GalAether 启动层（精简版）：只做「把一条游戏目录变成一个能跑的引擎 Intent」。
 *
 * 依赖边界（刻意收紧）：
 *  - Android：`Context` / `Intent` / `Uri` / `File` / `ActivityInfo` / `Surface` / `WindowManager`
 *  - engine 模块：`LaunchContract`（唯一 extra 契约来源）+ 各引擎宿主 Activity
 *  - **不依赖** Room / DataStore / Hilt / 任何 `com.tyranor.next.*`
 *
 * 与上游 `EngineLauncher` 的差异：
 *  - 上游的 3000 行里约 70% 是存档同步 / 权限申请 / SAF 镜像 / 运行库管理 / 插件安装 /
 *    Artemis PFS 补丁 / CMVS launch.cfg 生成。这里只保留 **Intent 组装** 这一段。
 *  - 因此调用方（UI 层）需要自己承担：存储权限申请、Artemis PFS 解包与 system.ini 补丁、
 *    CMVS `launch.cfg` 写入、KRKR 单游戏设置的读取与下发。
 *
 * 所有 `Result.failure` 里的异常都保证是可读的 `IllegalStateException` / `IllegalArgumentException`，
 * 不做静默吞异常——启动失败必须能被上层显示出来。
 */
object EngineLauncherLite {

    // ================================================================
    // 1. KIRIKIRI  —— 最主流，两个内核 / 两个版本
    // ================================================================

    /**
     * KiriKiri 启动。
     *
     * @param gameDir       游戏根目录**绝对路径**（必须可读；SAF URI 请先映射成真实路径）
     * @param rootUri       游戏库条目身份（`content://...` 或绝对路径）。KRKR 用它做存档归属，
     *                      写 gameDir 同值也可，但**不能为空**——空值会让 native 把不同游戏混成一个存档域
     * @param launchTarget  扫描器给的 `Detection.launchTarget`；`"DIR"` 表示整目录
     * @param launchFile    用户在 UI 上手动指定的启动文件（相对 gameDir 的文件名），null = 自动探测
     * @param useSdl3Kernel true → `Krkrsdl3Activity`（SDL3 内核，走 GAME_ARGS）；false → Kirikiroid2
     * @param engineVersion134 true → `Kirikiroid134`（libgame134.so）；false → `Kirikiroid139`（libgame.so）
     * @param defaultFont   默认字体绝对路径。**必须传**，空串表示「跟随内核默认 / 清除旧值」
     * @param forceDefaultFont 强制默认字体。**必须传**，false 也要下发（见下方注释）
     */
    fun launchKirikiri(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        launchTarget: String? = null,
        launchFile: String? = null,
        useSdl3Kernel: Boolean = false,
        engineVersion134: Boolean = false,
        renderer: String = "opengl",
        skipStartupDialogs: Boolean = true,
        scopedSaveDir: Boolean = true,
        defaultFont: String = "",
        forceDefaultFont: Boolean = false,
        defaultFontGameScope: Boolean = false,
        forceFontGameScope: Boolean = false,
        globalDefaultFont: String = "",
        globalForceFont: Boolean = false,
        enginePrefsJson: String? = null,
        patchOverlayTarget: String? = null,
        patchOverlayPath: String? = null,
        patchOverlayMode: String = "auto",
        mirrorRoot: String? = null,
        mirrorIndex: String? = null,
        mirrorFileCount: Int = 0,
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        val root = File(gameDir)
        require(root.isDirectory) { "游戏目录不存在或不可读: $gameDir" }

        // krkrsdl3 内核需要额外解压 libkrkrsdl3.so（28MB）
        if (useSdl3Kernel) {
            check(ensureRuntimePack(context, NativeRuntimePack.PACK_KRKRSDL3)) {
                "krkrsdl3 运行库解压失败（assets/engine-runtime/krkrsdl3.zip.xz 缺失或空间不足）"
            }
        }

        val launchEntry = pickKrActivateEntry(gameDir, launchFile, launchTarget)
        val savedata = resolveKrSaveDir(context, gameDir, useSdl3Kernel, scopedSaveDir)
        // 存档目录必须提前可写：宿主在 scopedSaveDir=true 且目录建不出来时会把
        // nativeBridgeInitialized 置 false 并放弃启动，日志只有一行 error 很难查。
        savedata.mkdirs()

        val intent: Intent = if (useSdl3Kernel) {
            // ---------------- krkrsdl3 内核：走 GAME_ARGS ----------------
            // 首项必须是「启动条目绝对路径」，后续是 TVP 命令行参数。
            // 空数组会让 KRKRActivity.getArguments() 返回 [""]，引擎立刻退出。
            val args = arrayListOf(launchEntry)
            args.add("-render=${normalizeKrkrsdl3Renderer(renderer)}")
            if (savedata.exists() || savedata.mkdirs()) {
                args.add("-savedir=${savedata.absolutePath}")
            }

            Intent(context, Krkrsdl3Activity::class.java).apply {
                putExtra(LaunchContract.PATH, gameDir)              // 注意：目录
                putExtra(LaunchContract.GAME_PATH, launchEntry)     // 注意：条目
                putExtra(LaunchContract.PROJECT_ROOT, gameDir)
                putExtra(LaunchContract.GAME_DIR, gameDir)
                putExtra(LaunchContract.ROOT_URI, rootUri)
                putExtra(LaunchContract.LAUNCH_TARGET, launchTarget ?: LAUNCH_TARGET_GAME_DIR)
                putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_KRKRSDL3)
                putExtra(LaunchContract.FOCUS, "true")
                putStringArrayListExtra(LaunchContract.GAME_ARGS, args)
                // "krSkipStartupDialogs"：30 秒窗口内自动点掉单按钮的启动信息框。
                // 用字面量而不是 KrkrStartupDialogPolicy.EXTRA_ENABLED，避免多引一个类。
                putExtra(KR_SKIP_STARTUP_DIALOGS, skipStartupDialogs)
                // krkrsdl3 只认 scoped 开关；存档路径已由 -savedir 参数直接给定
                putExtra(LaunchContract.SCOPED_SAVE_DIR, scopedSaveDir)
                if (scopedSaveDir) putExtra(LaunchContract.SCOPED_SAVE_ROOT, savedata.absolutePath)
            }
        } else {
            // ---------------- Kirikiroid2 内核：走 PATH + 一堆 extra ----------------
            val target = if (engineVersion134) Kirikiroid134::class.java else Kirikiroid139::class.java
            val removable = isRemovableStoragePath(gameDir)
            val engineRoot = mirrorRoot ?: gameDir
            val actualSaveRoot = if (mirrorRoot != null) File(mirrorRoot, "savedata") else savedata
            val effectiveScoped = scopedSaveDir || mirrorRoot != null

            Intent(context, target).apply {
                // ★ KR2 引擎把 PATH 视为「启动条目」，gamedir = PATH 的父目录。
                //   给目录而不是文件 → 引擎在错误层级找 data.xp3 → 黑屏/秒退。
                putExtra(LaunchContract.PATH, launchEntry)
                putExtra(LaunchContract.GAME_PATH, launchEntry)
                putExtra(LaunchContract.PROJECT_ROOT, engineRoot)
                putExtra(LaunchContract.GAME_DIR, engineRoot)
                // 镜像前的原始路径，仅做诊断/参照
                putExtra(LaunchContract.ORIGINAL_PROJECT_ROOT, gameDir)
                // ★ 实际存档根。与 SCOPED_SAVE_ROOT 不一致会让宿主放弃启动。
                putExtra(LaunchContract.GAME_SAVE_ROOT, actualSaveRoot.absolutePath)

                putExtra(LaunchContract.ROOT_URI, rootUri)
                putExtra(LaunchContract.LAUNCH_TARGET, launchTarget ?: LAUNCH_TARGET_GAME_DIR)
                putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_KIRIKIROID2)

                putExtra(KR_SKIP_STARTUP_DIALOGS, skipStartupDialogs)
                // 可移动存储（/storage/XXXX，非 emulated/N）→ 打开 SAF 文件回退 hook
                putExtra(LaunchContract.SAF_FILE_FALLBACK, removable)

                // 存档重定向。false 时宿主会整体跳过 interceptor 装配。
                putExtra(LaunchContract.SCOPED_SAVE_DIR, effectiveScoped)
                if (effectiveScoped) putExtra(LaunchContract.SCOPED_SAVE_ROOT, actualSaveRoot.absolutePath)

                // 只读 patch.tjs / Steam 配置 overlay（不直接改用户游戏目录）
                if (!patchOverlayTarget.isNullOrBlank() && !patchOverlayPath.isNullOrBlank()) {
                    putExtra(LaunchContract.KR_PATCH_OVERLAY_TARGET, patchOverlayTarget)
                    putExtra(LaunchContract.KR_PATCH_OVERLAY_PATH, patchOverlayPath)
                    putExtra(LaunchContract.KR_PATCH_OVERLAY_MODE, patchOverlayMode)
                }

                // SAF 镜像：SAF_MIRROR_ROOT 同时是 native 路径改写 prefix，缺了内部路径会串到别的游戏
                if (mirrorRoot != null) {
                    putExtra(LaunchContract.BASE_DOC, rootUri)
                    putExtra(LaunchContract.SAF_MIRROR_ROOT, mirrorRoot)
                    mirrorIndex?.let { putExtra(LaunchContract.SAF_MIRROR_INDEX, it) }
                    putExtra(LaunchContract.SAF_MIRROR_FILES, mirrorFileCount)
                }

                putExtra(LaunchContract.FOCUS, "true")
                putExtra(
                    LaunchContract.KR_ENGINE_VERSION,
                    if (engineVersion134) "1.3.4" else "1.3.9",
                )

                // ==========================================================
                // ★★★ 字体四项：无条件注入，绝不是「有值才传」 ★★★
                //
                // 引擎侧 applyFontPreferences() 只在 intent.hasExtra(key) 时才执行
                // 写入 / 按所有权标记清理（KirikiroidLauncherBaseActivity:168,218）。
                // 因此：
                //   缺 DEFAULT_FONT        → 引擎 XML 的 default_font 永不被覆盖 → 换字体无效
                //   缺 FORCE_DEFAULT_FONT  → 旧值 force_default_font="1" 永久压住新设置
                //                              （这就是上游 issue #74 的根因）
                //   缺 FONT_GLOBAL_*       → 「陈旧全局注入项回收」失去参照 → 自愈机制失效
                //
                // 类型注意：FORCE_DEFAULT_FONT / FONT_GLOBAL_FORCE 必须是 Boolean。
                //   写成字符串 "0" 时 getBooleanExtra(..., false) 恒读 false，
                //   而引擎写进 XML 的是 "0" —— 那是引擎侧的行为，不是 Intent 的类型。
                // ==========================================================
                putExtra(LaunchContract.DEFAULT_FONT, defaultFont)
                putExtra(LaunchContract.FONT_GLOBAL_DEFAULT, globalDefaultFont)
                putExtra(LaunchContract.FORCE_DEFAULT_FONT, forceDefaultFont)
                putExtra(LaunchContract.FONT_GLOBAL_FORCE, globalForceFont)

                // scope extra 只在「单游戏覆盖」时出现；缺省 = 写全局 XML（兼容旧版 App）。
                // 旧版引擎会忽略这两个 extra 仍写全局 —— 新 App + 旧引擎会退化成旧的泄漏行为。
                if (defaultFontGameScope) {
                    putExtra(LaunchContract.FONT_SCOPE_DEFAULT, LaunchContract.SCOPE_GAME)
                }
                if (forceFontGameScope) {
                    putExtra(LaunchContract.FONT_SCOPE_FORCE, LaunchContract.SCOPE_GAME)
                }

                // 渲染/内存偏好 JSON：{"<engineKey>":{"v":"...","s":"game"|"global"}}
                // 不传 = 完全不动引擎 XML（保留用户在引擎自带 UI 里的设置）。
                // 传了就必须包含全部想管的键，缺键不会被清空。
                enginePrefsJson?.let { putExtra(LaunchContract.KR_ENGINE_PREFS, it) }
            }
        }

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 2. ONS  —— ONScripter，几乎全靠 GAME_ARGS
    // ================================================================

    fun launchOns(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        stretchFull: Boolean = false,
        disableVideo: Boolean = false,
        encoding: String = "gbk",
        scopedSaveDir: Boolean = true,
        sharpness: Boolean = false,
        sharpnessValue: String = "2",
        ignoreCutout: Boolean = true,
        extraArgs: List<String> = emptyList(),
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        val root = File(gameDir)
        require(root.isDirectory) { "游戏目录不存在或不可读: $gameDir" }

        // IJK 三件套只服务视频覆盖层；解压失败可以继续（宿主自带「视频失败不影响本体」降级）
        ensureRuntimePack(context, NativeRuntimePack.PACK_IJK)

        val saveDir = if (scopedSaveDir) {
            File(File(context.getExternalFilesDir(null) ?: context.filesDir, "save"), root.name)
        } else {
            File(root, "save")
        }
        saveDir.mkdirs()

        // ==========================================================
        // ★ GAME_ARGS 是 ONS 唯一的驱动源。宿主读不到它（null）时会回落
        //   OnsSettings.load(this).buildArgs(...) —— 那是全局 onsyuri prefs，
        //   会丢掉本次游戏的 root / save-dir / 编码，等于拿上一个游戏的配置乱跑。
        // ==========================================================
        val args = ArrayList<String>().apply {
            add("--root")
            add(gameDir)
            add("--font")
            add(if (gameDir.endsWith("/")) "${gameDir}default.ttf" else "$gameDir/default.ttf")
            // stretchFull: 铺满/裁切；否则保持比例留黑边
            add(if (stretchFull) "--fullscreen2" else "--fullscreen")
            if (disableVideo) add("--no-video")
            // 文本编码：汉化包必须 gbk；日文原版 sjis；utf8 少见
            add("--enc:" + normalizeOnsEncoding(encoding))
            add("--save-dir")
            add(saveDir.absolutePath)
            if (sharpness) {
                add("--sharpness")
                add(safeSharpnessValue(sharpnessValue))
            }
            addAll(extraArgs.filter { it.isNotBlank() })
        }

        val intent = Intent(context, ONScripter::class.java).apply {
            putStringArrayListExtra(LaunchContract.GAME_ARGS, args)
            // gameRoot 读取顺位：PATH → GAME_PATH → ROOT_URI → GAME_URI。
            // GAME_URI 是最后一道保险，四者全空时引擎没有根目录。
            putExtra(LaunchContract.GAME_URI, Uri.fromFile(root).toString())
            putExtra(LaunchContract.PATH, gameDir)
            putExtra(LaunchContract.GAME_PATH, gameDir)
            putExtra(LaunchContract.ROOT_URI, rootUri)
            putExtra(LaunchContract.LAUNCH_TARGET, LAUNCH_TARGET_GAME_DIR)
            putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_ONS)
            putExtra(LaunchContract.IGNORE_CUTOUT, ignoreCutout)
        }

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 3. ARTEMIS  —— 四个宿主，靠 ENGINE_LIB_NAME 区分
    // ================================================================

    /**
     * Artemis 启动。
     *
     * **注意**：上游在 `buildArtemisIntent` 里同步做了两件事，本函数**不做**（它们在 app 层）：
     *  1. `ArtemisPfsUnpacker.applyBasePatch(path, force)` —— 写 `system.ini` 基础补丁
     *  2. `ArtemisPfsUnpacker.applyAndroidSettings(path, settings)` —— 解 PFS、写 `[Android]` 段
     * 这两步失败时上游抛 `ArtemisSettingsUnavailableException` 并**不启动**。
     * 直接调本函数会得到一个「没打过补丁」的 Artemis → 大概率黑屏。
     *
     * @param version `"1"` (官方 V1) / `"2"` (兼容 V2) / `"6"` (Rev.3294 含 E-mote) / `"clean"` (自研内核)
     */
    fun launchArtemis(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        version: String = "1",
        autoFallback: Boolean = false,
        fallbackVersions: List<String> = listOf("1", "2", "6"),
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        require(File(gameDir).isDirectory) { "游戏目录不存在或不可读: $gameDir" }

        // IJK：Artemis 的视频播放（VideoViewActivity）依赖它
        ensureRuntimePack(context, NativeRuntimePack.PACK_IJK)

        val host = artemisHost(version)
        // 候选链先按「可用版本」过滤再定位 index：宿主会丢弃不可用版本却沿用原 index，
        // 未过滤时过滤后的链首会被当成「已尝试」而跳过（旧记忆值/缺失版本即触发）。
        val chain = (listOf(host.id) + fallbackVersions.map { normalizeArtemisId(it) })
            .distinct()
            .filter { ARTEMIS_LIBS.containsKey(it) }
        val fallbackIndex = chain.indexOf(host.id).coerceAtLeast(0)

        val intent = Intent(context, host.activityClass).apply {
            putExtra(LaunchContract.PATH, gameDir)
            putExtra(LaunchContract.GAME_PATH, gameDir)
            putExtra(LaunchContract.ROOT_URI, rootUri)
            putExtra(LaunchContract.LAUNCH_TARGET, LAUNCH_TARGET_GAME_DIR)
            putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_ARTEMIS)

            // ★ Artemis 恒为 false：宿主把 PATH 直接作为 getExternalFilesDir() 的返回值，
            //   存档落在游戏目录内（引擎协议如此）。设 true 也不会改变落点，反而误导诊断。
            putExtra(LaunchContract.SCOPED_SAVE_DIR, false)

            // ★ artemis_loader 按 "lib" + ENGINE_LIB_NAME + ".so" 拼路径后 dlopen。
            //   值必须**不带 lib 前缀、不带 .so 后缀**，错一个字符就 UnsatisfiedLinkError。
            putExtra(LaunchContract.ENGINE_LIB_NAME, host.libName)

            if (host.id == ARTEMIS_CLEAN) {
                // 自研内核：不做 PFS/ini 补丁、不参与官方回退链，严格自研失败即退
                putExtra(LaunchContract.ARTEMIS_AUTO_FALLBACK, false)
                putExtra(LaunchContract.ARTEMIS_CURRENT_VERSION, ARTEMIS_CLEAN)
            } else {
                // ★ 回退四件：宿主在「早期退出」（<几秒且无 Java 异常）时据此换下一版本拉起。
                //   缺任意一项 → 该设备上这个版本跑不起来时不会自动换版本，用户只看到闪退。
                putExtra(LaunchContract.ARTEMIS_AUTO_FALLBACK, autoFallback && chain.size > 1)
                putExtra(LaunchContract.ARTEMIS_FALLBACK_STAGE, host.stage)
                putExtra(LaunchContract.ARTEMIS_CURRENT_VERSION, host.id)
                putExtra(LaunchContract.ARTEMIS_FALLBACK_VERSIONS, chain.joinToString(","))
                putExtra(LaunchContract.ARTEMIS_FALLBACK_INDEX, fallbackIndex)
                putExtra(LaunchContract.ARTEMIS_AUTO_PLAN_REASON, if (autoFallback) "auto" else "manual")
            }
        }

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 4. TYRANO / RPG MV / RPG MZ / VN / WebOther  —— 共用 WebView 壳
    // ================================================================

    /**
     * Web 壳引擎启动。
     *
     * @param type `"Tyrano"` / `"RPG"` / `"RMMZ"` / `"VN"` / `"WebOther"`。
     *   决定宿主注入哪套 JS hook（`__tyrano__.js` / `__rpg__.js` / `__hook_rmmz_core.js`）——
     *   传错 → 存档桥与输入重映射静默失效。
     * @param webShellPort 固定端口。WebView 的 localStorage/IndexedDB 按 origin 隔离，
     *   端口变化 = 换 origin = **存档直接消失**。Tyrano / VN / WebOther 必须固定。
     * @param useRpgMakerRuntime true → `RpgMakerActivity`（:rpgmaker 进程，v1/v2 运行时）；
     *   false → `TyranoActivity`（:tyrano 进程，v0 链路）
     */
    fun launchTyrano(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        type: String = "Tyrano",
        webShellPort: Int = LaunchContract.WEB_SHELL_PORT_DEFAULT,
        scopedSaveDir: Boolean = true,
        webExternalNetwork: Boolean = false,
        rpgMakerModEnabled: Boolean = true,
        rpgMakerVersion: String? = null,
        rpgLegacyRenderer: Boolean = false,
        rpgEffekseerMode: String = "auto",
        rpgAudioStreaming: Boolean = true,
        useRpgMakerRuntime: Boolean = false,
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        require(File(gameDir).isDirectory) { "游戏目录不存在或不可读: $gameDir" }

        val normalType = when (type.lowercase(Locale.ROOT)) {
            "rpg" -> "RPG"
            "rmmz" -> "RMMZ"
            "vn" -> "VN"
            "webother" -> "WebOther"
            else -> "Tyrano"
        }
        val scopedSaveRoot = if (scopedSaveDir) {
            context.getExternalFilesDir(null)?.let { external ->
                File(File(File(external, "save"), "tyrano"), safeSaveName(gameDir)).absolutePath
            }
        } else {
            null
        }

        val target = if (useRpgMakerRuntime) RpgMakerActivity::class.java else TyranoActivity::class.java
        val intent = Intent(context, target).apply {
            putExtra(LaunchContract.PATH, gameDir)
            putExtra(LaunchContract.GAME_PATH, gameDir)
            putExtra(LaunchContract.PROJECT_ROOT, gameDir)
            putExtra(LaunchContract.GAME_DIR, gameDir)
            putExtra(LaunchContract.ROOT_URI, rootUri)
            putExtra(LaunchContract.LAUNCH_TARGET, LAUNCH_TARGET_GAME_DIR)

            putExtra(LaunchContract.TYPE, normalType)
            putExtra(LaunchContract.LAUNCH_MODE, "internal.${normalType.lowercase(Locale.ROOT)}")

            // 固定端口只对这三个有意义；RPG 家族由 rpgmaker 运行时自己起服务
            if (normalType == "Tyrano" || normalType == "VN" || normalType == "WebOther") {
                putExtra(LaunchContract.WEB_SHELL_PORT, normalizeWebShellPort(webShellPort))
            }

            putExtra(LaunchContract.SCOPED_SAVE_DIR, scopedSaveDir)
            scopedSaveRoot?.let { putExtra(LaunchContract.SCOPED_SAVE_ROOT, it) }
            putExtra(LaunchContract.WEB_EXTERNAL_NETWORK, webExternalNetwork)

            // ★ 修改器逐游戏开关按 gameId 查；不传会让宿主回落「目录路径」，
            //   与 DB 键（uri）对不上 → 恒取全局值 → 单游戏开关看起来失效。
            putExtra(LaunchContract.RPG_MAKER_MOD_ENABLED, rpgMakerModEnabled)
            putExtra(LaunchContract.RPG_MAKER_MOD_GAME_ID, rootUri)

            if (useRpgMakerRuntime) {
                rpgMakerVersion?.let { putExtra(LaunchContract.RPG_MAKER_VERSION, it) } // v0|v1|v2
                putExtra(LaunchContract.RPG_LEGACY_RENDERER, rpgLegacyRenderer)
                if (normalType == "RMMZ") {
                    putExtra(LaunchContract.RPG_EFFEKSEER_MODE, rpgEffekseerMode) // auto|on|off
                    putExtra(LaunchContract.RPG_AUDIO_STREAMING, rpgAudioStreaming)
                }
            }
        }

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 5. SIGLUS
    // ================================================================

    fun launchSiglus(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        language: String? = null,           // JP|EN|ZH|ZHTW|DE|ES|FR|ID；null/"auto" 不传
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        require(File(gameDir).isDirectory) { "游戏目录不存在或不可读: $gameDir" }
        check(ensureRuntimePack(context, NativeRuntimePack.PACK_SIGLUS)) {
            "siglus 运行库解压失败（libsiglus.so 24MB）"
        }

        val intent = Intent(context, SiglusActivity::class.java).apply {
            putExtra(LaunchContract.PATH, gameDir)
            putExtra(LaunchContract.GAME_PATH, gameDir)
            putExtra(LaunchContract.PROJECT_ROOT, gameDir)
            putExtra(LaunchContract.GAME_DIR, gameDir)
            putExtra(LaunchContract.ROOT_URI, rootUri)
            putExtra(LaunchContract.LAUNCH_TARGET, LAUNCH_TARGET_GAME_DIR)
            putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_SIGLUS)

            // "auto" 不传 → 保持引擎默认 JP
            if (!language.isNullOrBlank() && !language.equals("auto", ignoreCase = true)) {
                putExtra(LaunchContract.SIGLUS_LANGUAGE, language)
            }

            // ★ 宿主启动成功后写 Gameexe 的 GAMENAME，App 侧靠这个 hash 反查回写。
            //   必须与 EnginePrefs.KEY_SIGLUS_URI_PREFIX 的登记用同一个 hash。
            putExtra(LaunchContract.SIGLUS_PATH_HASH, Integer.toHexString(gameDir.hashCode()))
        }

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 6. REALLIVE / AVG32 / UK2  —— framebuffer 软渲染
    // ================================================================

    /**
     * @param engineId `"reallive"` / `"avg32"` / `"uk2"`；null 由引擎自行探测（可能判错）
     * @param nls `"sjis"` / `"gbk"` / `"big5"` / `"utf8"` / `"korean"`；`"auto"`/null 不传
     */
    fun launchFramebuffer(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        engineId: String? = null,
        nls: String? = null,
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        require(File(gameDir).isDirectory) { "游戏目录不存在或不可读: $gameDir" }
        check(ensureRuntimePack(context, NativeRuntimePack.PACK_SIGLUS)) {
            "siglus 运行库解压失败（framebuffer 引擎与 Siglus 共用 libsiglus.so）"
        }

        val intent = Intent(context, FramebufferGameActivity::class.java).apply {
            putExtra(LaunchContract.PATH, gameDir)
            putExtra(LaunchContract.GAME_PATH, gameDir)
            putExtra(LaunchContract.PROJECT_ROOT, gameDir)
            putExtra(LaunchContract.GAME_DIR, gameDir)
            putExtra(LaunchContract.ROOT_URI, rootUri)
            putExtra(LaunchContract.LAUNCH_TARGET, LAUNCH_TARGET_GAME_DIR)
            putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_FRAMEBUFFER)

            // ★ 显式给 engine id：不传时引擎按内容探测，UK2 与 RealLive 的场景档极易互判
            engineId?.let { putExtra(LaunchContract.GAMES_ENGINE, it) }

            if (!nls.isNullOrBlank() && !nls.equals("auto", ignoreCase = true)) {
                putExtra(LaunchContract.GAMES_NLS, nls)
            }
        }

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 7. FVP（rfvp）
    // ================================================================

    fun launchFvp(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        nls: String = "sjis",                 // 创建引擎时固定，启动后改不了
        systemFont: Boolean = true,
        textHidpi: Boolean = true,
        fontPath: String? = null,
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        require(File(gameDir).isDirectory) { "游戏目录不存在或不可读: $gameDir" }
        check(ensureRuntimePack(context, NativeRuntimePack.PACK_FVP)) {
            "fvp 运行库解压失败（librfvp.so 41MB）"
        }

        val intent = Intent(context, FvpActivity::class.java).apply {
            putExtra(LaunchContract.PATH, gameDir)
            putExtra(LaunchContract.GAME_PATH, gameDir)
            putExtra(LaunchContract.PROJECT_ROOT, gameDir)
            putExtra(LaunchContract.GAME_DIR, gameDir)
            putExtra(LaunchContract.ROOT_URI, rootUri)
            putExtra(LaunchContract.LAUNCH_TARGET, LAUNCH_TARGET_GAME_DIR)
            putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_FVP)

            // ★ 编码在创建引擎时固定：汉化包没给 gbk 会得到满屏乱码，且运行中改不了
            putExtra(LaunchContract.FVP_NLS, nls)
            putExtra(LaunchContract.FVP_SYSTEM_FONT, systemFont)
            putExtra(LaunchContract.FVP_TEXT_HIDPI, textHidpi)
            fontPath?.takeIf { it.isNotBlank() }?.let {
                putExtra(LaunchContract.FVP_FONT_PATH, it)
            }
        }

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 8. ETHORNELL / BGI  —— 唯一强校验 LAUNCH_MODE 的宿主
    // ================================================================

    /**
     * **注意**：EthornellActivity 会：
     *  1. 强校验 `LAUNCH_MODE == "internal.ethornell"`，不匹配抛 `IllegalArgumentException("mode")`
     *  2. 必须 claim `ETHORNELL_DISPATCH_TOKEN` 成功，否则进程立即终结
     *  3. `PATH` 必须 canonical，`ETHORNELL_USER_DATA_DIR` 必须等于 canonical `<PATH>/savedata`
     *     （`EthornellPaths.validateGameUserDataDir` 做 canonical 相等比较，任何别名都过不了）
     *  4. `ETHORNELL_NLS` 只接受 `sjis` / `gbk`
     */
    fun launchEthornell(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        nls: String = "sjis",
        fontPath: String? = null,
        languageTag: String? = null,
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        check(ensureRuntimePack(context, NativeRuntimePack.PACK_ETHORNELL)) {
            "ethornell 运行库解压失败（libethornell.so 26MB）"
        }

        val root = File(gameDir).canonicalFile
        require(root.isDirectory) { "游戏目录不存在或不可读: $gameDir" }
        require(nls == "sjis" || nls == "gbk") { "ETHORNELL_NLS 只接受 sjis/gbk，收到 $nls" }

        // 存档根固定为 <canonical root>/savedata，且必须已存在且可写
        val userDir = File(root, "savedata")
        check(userDir.isDirectory || userDir.mkdirs()) { "Ethornell 存档目录创建失败: $userDir" }
        check(userDir.canWrite()) { "Ethornell 存档目录不可写: $userDir" }

        val intent = Intent().setClassName(context, ETHORNELL_ACTIVITY).apply {
            putExtra(LaunchContract.PATH, root.absolutePath)
            putExtra(LaunchContract.GAME_PATH, root.absolutePath)
            putExtra(LaunchContract.ROOT_URI, rootUri)   // identitySha256 由它算，参与 token 绑定
            putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_ETHORNELL)  // ★ 强校验
            putExtra(LaunchContract.ETHORNELL_NLS, nls)
            putExtra(LaunchContract.ETHORNELL_USER_DATA_DIR, userDir.absolutePath)      // ★ 必需
            fontPath?.takeIf { it.isNotBlank() && it.length <= 8192 }?.let {
                putExtra(LaunchContract.ETHORNELL_FONT_PATH, it)
            }
            languageTag?.takeIf { it.isNotBlank() }?.let {
                putExtra(LaunchContract.UI_LANGUAGE_TAG, it)
            }
        }

        // ★ 一次性派发租约：必须在 startActivity **之前** JIT 签发。
        //   issue() 返回的 token 会被宿主的 EthornellDispatchRegistry.claim() 消费一次；
        //   提前签发会因 Recents 恢复/取消启动而泄漏一个未 claim 记录（4096 条上限）。
        intent.putExtra(
            LaunchContract.ETHORNELL_DISPATCH_TOKEN,
            EthornellDispatchRegistry.issue(context.filesDir, rootUri),
        )

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 9. XSYS35（System 3.x）
    // ================================================================

    fun launchXs35(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        scopedSaveDir: Boolean = true,
        renderer: String = "auto",            // auto|opengl|software
        integerScale: Boolean = false,
        muteOnUnfocus: Boolean = false,
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        require(File(gameDir).isDirectory) { "游戏目录不存在或不可读: $gameDir" }
        check(ensureRuntimePack(context, NativeRuntimePack.PACK_XSYSTEM)) {
            "xsystem 运行库解压失败（libxsystem35.so / libSDL2x.so）"
        }

        // CD 镜像解出形态：实际游戏目录是 <根>/GAMEDATA（宿主把它作为 -gamedir）
        val effectiveDir = xs35EffectiveGameDir(File(gameDir))
        val saveDir = if (scopedSaveDir) {
            val external = context.getExternalFilesDir(null)
                ?: error("外部存储不可用，无法创建 System35 独立存档目录")
            File(File(external, "save"), safeSaveName(gameDir))
        } else {
            File(effectiveDir, "save")
        }
        // 不回退游戏根：拿不到落点就失败，静默回落会让存档写到只读目录
        check(saveDir.isDirectory || saveDir.mkdirs()) { "System35 存档目录创建失败: $saveDir" }

        val pathHash = Integer.toHexString(gameDir.hashCode())

        val intent = Intent(context, Xs35Activity::class.java).apply {
            putExtra(LaunchContract.PATH, effectiveDir.absolutePath)
            putExtra(LaunchContract.GAME_PATH, effectiveDir.absolutePath)
            putExtra(LaunchContract.PROJECT_ROOT, effectiveDir.absolutePath)
            putExtra(LaunchContract.GAME_DIR, effectiveDir.absolutePath)
            putExtra(LaunchContract.ROOT_URI, rootUri)
            putExtra(LaunchContract.LAUNCH_TARGET, LAUNCH_TARGET_GAME_DIR)
            putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_XSYS35)

            putExtra(LaunchContract.XS35_PATH_HASH, pathHash)

            // ★ 必需：生效存档目录**绝对路径**。App 解析，宿主禁止自行推导。
            //   缺失 → 引擎按 home 推导 → Android 下 home 不可用 → 存档静默失败。
            putExtra(LaunchContract.XS35_SAVE_DIR, saveDir.absolutePath)
            putExtra(LaunchContract.XS35_SCOPED_SAVE_DIR, scopedSaveDir)   // 仅日志/诊断

            if (!renderer.equals("auto", ignoreCase = true)) {
                putExtra(LaunchContract.XS35_RENDERER, renderer)
            }
            putExtra(LaunchContract.XS35_INTEGER_SCALE, integerScale)
            putExtra(LaunchContract.XS35_MUTE_UNFOCUS, muteOnUnfocus)
        }

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 10. XSYS4（System 4）
    // ================================================================

    /**
     * 启动前预检（上游 `Xs4Preflight.check`，本函数内联实现）：
     *  - 游戏根必须有 `System40.ini` 或 `AliceStart.ini`（大小写不敏感）
     *  - 设备必须支持 OpenGL ES 3.0
     */
    fun launchXs4(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        scopedSaveDir: Boolean = true,
        encoding: String = "sjis",            // sjis|gbk → --encoding
        fontGothicPath: String? = null,
        fontMinchoPath: String? = null,
        joypad: String = "auto",              // auto|on|off
        msgSkipDelayMs: Int = 0,
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        val root = File(gameDir)
        require(root.isDirectory) { "游戏目录不存在或不可读: $gameDir" }

        check(xs4ResolveIniFile(root) != null) {
            "System4 游戏根缺少入口 ini（System40.ini / AliceStart.ini，大小写不敏感）"
        }
        check(hasGles3(context)) { "设备不支持 OpenGL ES 3.0，System4 无法渲染" }
        check(ensureRuntimePack(context, NativeRuntimePack.PACK_XSYSTEM)) {
            "xsystem 运行库解压失败（libxsystem4.so / libSDL2x.so）"
        }

        val saveDir = if (scopedSaveDir) {
            val external = context.getExternalFilesDir(null)
                ?: error("外部存储不可用，无法创建 System4 独立存档目录")
            File(File(external, "save"), safeSaveName(gameDir))
        } else {
            File(root, xs4SaveFolder(root))
        }
        check(saveDir.isDirectory || saveDir.mkdirs()) { "System4 存档目录创建失败: $saveDir" }

        val intent = Intent(context, Xs4Activity::class.java).apply {
            putExtra(LaunchContract.PATH, gameDir)
            putExtra(LaunchContract.GAME_PATH, gameDir)
            putExtra(LaunchContract.PROJECT_ROOT, gameDir)
            putExtra(LaunchContract.GAME_DIR, gameDir)
            putExtra(LaunchContract.ROOT_URI, rootUri)
            putExtra(LaunchContract.LAUNCH_TARGET, LAUNCH_TARGET_GAME_DIR)
            putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_XSYS4)

            // ★ 必须绝对路径；非绝对路径宿主直接忽略并记 warn → 存档落到不可用位置
            putExtra(LaunchContract.XS4_SAVE_DIR, saveDir.absolutePath)
            putExtra(LaunchContract.XS4_SCOPED_SAVE_DIR, scopedSaveDir)

            putExtra(LaunchContract.XS4_ENCODING, if (encoding == "gbk") "gbk" else "sjis")

            // 只在文件确实存在时下发；否则宿主回落内置映射（内置映射缺字时才需要用户导入）
            File(fontGothicPath.orEmpty()).takeIf { it.isFile }?.let {
                putExtra(LaunchContract.XS4_FONT_GOTHIC_PATH, it.absolutePath)
            }
            File(fontMinchoPath.orEmpty()).takeIf { it.isFile }?.let {
                putExtra(LaunchContract.XS4_FONT_MINCHO_PATH, it.absolutePath)
            }

            if (!joypad.equals("auto", ignoreCase = true)) {
                putExtra(LaunchContract.XS4_JOYPAD, joypad)
            }
            if (msgSkipDelayMs > 0) {
                putExtra(LaunchContract.XS4_MSGSKIP_DELAY, msgSkipDelayMs)
            }
        }

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 11. CMVS
    // ================================================================

    /**
     * **注意**：CMVS 的 `PATH` 只有诊断意义。真正的游戏数据由调用方写进
     * `context.filesDir/launch.cfg`，宿主只读那个文件；`PATH` 不会参与启动。
     * 且 `CMVS_LAUNCH_TOKEN` 必须与 `launch.cfg` 里的 token 完全一致，
     * 否则宿主 `startupAllowed=false` → 直接 `finish()`，用户在界面上只看到闪一下。
     */
    fun launchCmvs(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        launchConfigToken: String? = null,
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        require(File(gameDir).isDirectory) { "游戏目录不存在或不可读: $gameDir" }
        check(ensureRuntimePack(context, NativeRuntimePack.PACK_CMVS)) {
            "cmvs 运行库解压失败（libcmvs_android.so 9.7MB）"
        }
        val cfg = File(context.filesDir, "launch.cfg")
        check(cfg.isFile) {
            "CMVS 缺少 launch.cfg（$cfg）：需先由调用方写入游戏布局与 token，否则宿主拒绝启动"
        }
        val token = launchConfigToken?.takeIf { it.isNotBlank() }
        check(token != null) {
            "CMVS_LAUNCH_TOKEN 为空：宿主会判定 startupAllowed=false 并直接 finish()"
        }

        val intent = Intent(context, CmvsActivity::class.java).apply {
            putExtra(LaunchContract.PATH, gameDir)
            putExtra(LaunchContract.GAME_PATH, gameDir)
            putExtra(LaunchContract.PROJECT_ROOT, gameDir)
            putExtra(LaunchContract.GAME_DIR, gameDir)
            putExtra(LaunchContract.ROOT_URI, rootUri)
            putExtra(LaunchContract.LAUNCH_TARGET, LAUNCH_TARGET_GAME_DIR)
            putExtra(LaunchContract.LAUNCH_MODE, LaunchContract.LAUNCH_MODE_CMVS)
            putExtra(LaunchContract.CMVS_LAUNCH_TOKEN, token)
        }

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    // ================================================================
    // 公共辅助
    // ================================================================

    /**
     * 所有引擎共用的一组 extra。缺失时引擎有回落值，但主题色会让引擎壳 UI
     * （确认弹窗 / 输入框按钮 / 菜单）与 App 观感割裂。
     *
     * ORIENTATION 只有两个合法值：`0`（LANDSCAPE）与 `8`（REVERSE_LANDSCAPE）。
     * 引擎侧 `EnginePlayerOrientation.normalizeLandscapeOrientation` 会把任何非 `8` 的值
     * 归一成 `0`，所以传其它值不会崩，但会静默失去反向横屏支持。
     */
    private fun putCommonExtras(
        context: Context,
        intent: Intent,
        rootUri: String,
        title: String?,
        darkMode: Boolean,
    ) {
        intent.putExtra(LaunchContract.ROOT_URI, rootUri)
        intent.putExtra(LaunchContract.ORIENTATION, resolveLandscapeOrientation(context))
        intent.putExtra(LaunchContract.DARK_MODE, darkMode)
        title?.takeIf { it.isNotBlank() }?.let { intent.putExtra(LaunchContract.GAMES_TITLE, it) }
        applyDisabledGraphicsIfMissing(intent)
    }

    /**
     * 滤镜请求的「关闭」默认值。宿主读不到 GRAPHICS_FILTER_CHAIN 时会自己走关闭分支，
     * 但显式下发 5 个键能保证：不会因为上一次同进程启动的残留 Intent 而误开滤镜。
     */
    private fun applyDisabledGraphicsIfMissing(intent: Intent) {
        if (intent.hasExtra(LaunchContract.GRAPHICS_FILTER_CHAIN)) return
        intent.putExtra(LaunchContract.GRAPHICS_FILTER_CHAIN, "v1:")
        intent.putExtra(LaunchContract.GRAPHICS_FILTER_ENABLED, false)
        intent.putExtra(LaunchContract.GRAPHICS_FILTER_ANALYZER, false)
        intent.putExtra(LaunchContract.GRAPHICS_FILTER_ANALYZER_POSITION, "top")
        intent.putExtra(
            LaunchContract.GRAPHICS_FILTER_REFRESH_INTERVAL_MS,
            GRAPHICS_REFRESH_DEFAULT_MS,
        )
    }

    /**
     * 统一发起。**必须有 FLAG_ACTIVITY_NEW_TASK**：
     * 所有引擎宿主都跑在独立进程（`:kirikiri2` / `:ons` / `:artemis` …）且
     * `launchMode=singleInstance`，从非 Activity Context 发起时必须带这个 flag。
     */
    private fun startEngine(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // 上一次启动留下的错误文件会干扰 CMVS 的 1800ms 兜底读取，先清掉
        runCatching { File(context.filesDir, "launch-error.txt").delete() }
        context.startActivity(intent)
    }

    private fun ensureRuntimePack(context: Context, packId: String): Boolean =
        try {
            NativeRuntimePack.ensure(context.applicationContext, packId)
        } catch (_: Throwable) {
            false
        }

    private fun resolveLandscapeOrientation(context: Context): Int {
        // 引擎侧只区分 0 / 8；这里按当前显示旋转判断是否反向横屏
        return try {
            @Suppress("DEPRECATION")
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            @Suppress("DEPRECATION")
            val rotation = wm?.defaultDisplay?.rotation ?: Surface.ROTATION_0
            if (rotation == Surface.ROTATION_270) {
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
        } catch (_: Throwable) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }

    // ---------------------------------------------------------------
    // KRKR 启动条目选择（对齐上游 pickKrActivateEntry）
    // ---------------------------------------------------------------

    private val KR_PREFERRED_NAMES = listOf(
        "data.xp3", "main.xp3", "scn.xp3", "patch.xp3", "scenario.xp3",
        "startup.tjs", "0.ebk",
    )

    private fun pickKrActivateEntry(dirPath: String, launchFile: String?, launchTarget: String?): String {
        val dir = File(dirPath)
        val files = dir.listFiles()?.filter { it.isFile }.orEmpty()

        // 1) 用户手动指定的入口优先（文件不存在时继续自动探测）
        launchFile?.takeIf { it.isNotBlank() }?.let { manual ->
            val exact = File(dir, manual)
            val f = if (exact.isFile) exact else File(dir, manual.lowercase(Locale.ROOT))
            if (f.isFile) return f.absolutePath
        }
        // 2) 脚本/主启动归档优先，避开 bgimage/bgm/video/voice 等纯素材档
        KR_PREFERRED_NAMES.forEach { name ->
            files.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it.absolutePath }
        }
        // 3) 扫描器给的 launchTarget（排除目录哨兵与 bg* 素材）
        launchTarget?.takeIf { isLaunchTargetCandidate(it) }?.let { target ->
            val exact = File(dir, target)
            val f = if (exact.isFile) exact else File(dir, target.lowercase(Locale.ROOT))
            if (f.isFile) return f.absolutePath
        }
        // 4) 兜底：第一个不以 bg 开头的 .xp3
        files.firstOrNull {
            val n = it.name.lowercase(Locale.ROOT)
            n.endsWith(".xp3") && !n.startsWith("bg")
        }?.let { return it.absolutePath }

        // 5) 全失败：返回目录。引擎会在错误层级找 data.xp3 → 黑屏/秒退。
        return dirPath
    }

    private fun isLaunchTargetCandidate(target: String?): Boolean {
        if (target.isNullOrBlank()) return false
        if (target == LEGACY_GAME_DIR_TARGET) return false
        if (target.equals(LAUNCH_TARGET_GAME_DIR, ignoreCase = true)) return false
        return !target.lowercase(Locale.ROOT).startsWith("bg")
    }

    /**
     * KRKR 存档目录（与上游 `resolveKrSaveDir` 逐字对齐）。
     *
     * 注意两个内核的落点**不同**：
     *  - krkrsdl3：`<externalFilesDir>/save/<游戏名>`（没有 `savedata` 后缀）
     *  - Kirikiroid2：`<filesDir>/krkr_mirror/<游戏名>/savedata`
     *
     * 写成一致的路径会让其中一个内核认不出自己的存档，表现为「换内核对局丢失」。
     */
    private fun resolveKrSaveDir(
        context: Context,
        gameDir: String,
        sdl3Kernel: Boolean,
        scoped: Boolean,
    ): File {
        if (!scoped) return File(gameDir, "savedata")
        return if (sdl3Kernel) {
            val baseDir = context.getExternalFilesDir(null) ?: context.filesDir
            File(File(baseDir, "save"), safeSaveName(gameDir))
        } else {
            File(File(File(context.filesDir, "krkr_mirror"), safeSaveName(gameDir)), "savedata")
        }
    }

    private fun normalizeKrkrsdl3Renderer(value: String): String =
        when (value.trim().lowercase(Locale.ROOT)) {
            "opengl", "gl", "gpu" -> "opengl"
            "software", "sw" -> "software"
            else -> "opengl"
        }

    // ---------------------------------------------------------------
    // ONS 参数归一
    // ---------------------------------------------------------------

    private fun normalizeOnsEncoding(value: String): String =
        when (value.trim().lowercase(Locale.ROOT)) {
            "utf8", "utf-8" -> "utf8"
            "sjis", "shift-jis", "shift_jis" -> "sjis"
            else -> "gbk"
        }

    /** 锐化强度 0.1..10.0；非法一律回落 "2"（与引擎侧 safeSharpness 同口径）。 */
    private fun safeSharpnessValue(value: String): String {
        val v = value.trim()
        if (v.isEmpty()) return "2"
        val parsed = v.toDoubleOrNull() ?: return "2"
        if (parsed.isNaN() || parsed.isInfinite()) return "2"
        if (parsed < 0.1 || parsed > 10.0) return "2"
        return v
    }

    private fun normalizeWebShellPort(port: Int): Int =
        if (port in 1..65535) port else LaunchContract.WEB_SHELL_PORT_DEFAULT

    // ---------------------------------------------------------------
    // Artemis 宿主表
    // ---------------------------------------------------------------

    private const val ARTEMIS_CLEAN = "clean"

    private class ArtemisHost(
        val id: String,
        val activityClass: Class<*>,
        val libName: String,
        val stage: Int,
    )

    /**
     * ARTEMIS_LIBS 是 libName 的单一来源：`artemisHost` 从这里取，避免两处各写一份库名
     * 而漂移（库名错一个字符 = UnsatisfiedLinkError，且没有任何编译期保护）。
     */
    private val ARTEMIS_LIBS = mapOf(
        "1" to "artemis",
        "2" to "artemis-compatible",
        "6" to "artemis-v6",
        ARTEMIS_CLEAN to "artemis-clean",
    )

    /**
     * 版本 id → 宿主 + 库名 + fallbackStage。
     *
     * `libName` 对应上游 `ArtemisVersion.engineLibraryName`：库文件 `"libartemis.so"` 经
     * `substring(3, length - 3)` → `"artemis"`。`artemis_loader` 再拼回 `"lib"+name+".so"`。
     * `stage` 对应 `fallbackStage()` = enum ordinal：V1=0 / V2=1 / V6=2；自研内核不参与回退，取 -1。
     */
    private fun artemisHost(version: String): ArtemisHost {
        val id = normalizeArtemisId(version)
        val lib = requireNotNull(ARTEMIS_LIBS[id]) { "未知 Artemis 版本: $version" }
        val (activityClass, stage) = when (id) {
            "2" -> ArtemisActivityV2::class.java to 1
            "6" -> ArtemisActivityV6::class.java to 2
            ARTEMIS_CLEAN -> ArtemisActivityClean::class.java to -1
            else -> ArtemisActivityV1::class.java to 0
        }
        return ArtemisHost(id, activityClass, lib, stage)
    }

    /** 旧版配置可能残留已删除的版本 id（3/4/5）或 legacy id，统一归一到当前可用版本。 */
    private fun normalizeArtemisId(value: String): String = when (value.trim().lowercase(Locale.ROOT)) {
        "2", "internal.artemis.compat" -> "2"
        "6", "internal.artemis.v6" -> "6"
        ARTEMIS_CLEAN -> ARTEMIS_CLEAN
        else -> "1"
    }

    // ---------------------------------------------------------------
    // XSYS35 / XSYS4 路径推导（内联自 Xs35Paths / Xs4Paths，避免依赖 app 层）
    // ---------------------------------------------------------------

    private const val XS35_GAMEDATA = "GAMEDATA"

    private fun xs35EffectiveGameDir(root: File): File {
        val gamedata = root.listFiles().orEmpty()
            .firstOrNull { it.isDirectory && it.name.equals(XS35_GAMEDATA, ignoreCase = true) }
        if (xs35HasScenarioAld(root)) return root
        if (gamedata != null && xs35HasScenarioAld(gamedata)) return gamedata
        if (xs35ListAld(root).isNotEmpty()) return root
        if (gamedata != null && xs35ListAld(gamedata).isNotEmpty()) return gamedata
        return root
    }

    /**
     * 场景档判定：`adisk.ald`，或 `s` + `a..z` + `.ald`（长度 ≥ 6）。
     * 与引擎侧 `Xs35Activity.containsScenarioScript` 同口径。
     */
    private fun xs35HasScenarioAld(dir: File): Boolean = xs35ListAld(dir).any { name ->
        name == "adisk.ald" || (
            name.length >= 6 &&
                name[name.length - 6] == 's' &&
                name[name.length - 5] in 'a'..'z'
            )
    }

    private fun xs35ListAld(dir: File): List<String> = dir.listFiles().orEmpty()
        .filter { !it.isDirectory }
        .map { it.name.lowercase(Locale.ROOT) }
        .filter { it.endsWith(".ald") }

    private val XS4_INI_CANDIDATES = listOf("System40.ini", "AliceStart.ini")
    private const val XS4_DEFAULT_SAVE_FOLDER = "SaveData"
    private const val XS4_INI_HEAD_BYTES = 64 * 1024

    /** 大小写不敏感地找入口 ini；`System40.ini` 优先，其次 `AliceStart.ini`。 */
    private fun xs4ResolveIniFile(root: File): File? {
        val files = root.listFiles()?.filter { it.isFile } ?: return null
        for (candidate in XS4_INI_CANDIDATES) {
            files.firstOrNull { it.name.equals(candidate, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    /** 读 ini 的 `SaveFolder`，不可信值一律回落 `SaveData`（拒绝绝对路径与 `..`）。 */
    private fun xs4SaveFolder(root: File): String {
        val ini = xs4ResolveIniFile(root) ?: return XS4_DEFAULT_SAVE_FOLDER
        val text = try {
            ini.inputStream().use { input ->
                val buf = ByteArray(XS4_INI_HEAD_BYTES)
                var total = 0
                while (total < buf.size) {
                    val n = input.read(buf, total, buf.size - total)
                    if (n < 0) break
                    total += n
                }
                String(buf, 0, total, Charsets.ISO_8859_1)
            }
        } catch (_: Throwable) {
            return XS4_DEFAULT_SAVE_FOLDER
        }
        val raw = text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("SaveFolder", ignoreCase = true) }
            ?.substringAfter('=', "")
        val value = raw?.trim()?.replace('\\', '/').orEmpty()
        if (value.isEmpty() || value.startsWith('/')) return XS4_DEFAULT_SAVE_FOLDER
        if (value.length >= 2 && value[1] == ':') return XS4_DEFAULT_SAVE_FOLDER   // Windows 盘符
        val segments = value.split('/')
        if (segments.any { it == ".." }) return XS4_DEFAULT_SAVE_FOLDER
        if (segments.none { it.isNotEmpty() && it != "." }) return XS4_DEFAULT_SAVE_FOLDER
        return value
    }

    private fun hasGles3(context: Context): Boolean = try {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        (am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= 0x30000
    } catch (_: Throwable) {
        false
    }

    // ---------------------------------------------------------------
    // 通用工具
    // ---------------------------------------------------------------

    /** 目录名 → 安全文件名（非法字符替换为下划线），与上游 GamePathUtils.safeSaveName 一致。 */
    private fun safeSaveName(rootPath: String): String {
        val name = runCatching { File(rootPath).name.takeIf { it.isNotBlank() } }.getOrNull()
            ?: kotlin.math.abs(rootPath.hashCode()).toString()
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "default" }
    }

    /**
     * 可移动存储判定：`/storage/<卷>/...` 且卷不是 `emulated/<userId>`。
     * 安全文件夹（`emulated/150`）是内置主存储的 per-user 挂载，不算可移动存储——
     * 误判会错误触发 SAF 镜像分支。
     */
    private fun isRemovableStoragePath(path: String): Boolean {
        val normalized = path.replace('\\', '/')
        return normalized.matches(Regex("""^/storage/(?!emulated/\d+(?:/|$))[^/]+(/.*)?$"""))
    }

    // ---------------------------------------------------------------
    // 常量
    // ---------------------------------------------------------------

    /** 扫描器的「整目录」哨兵（`EngineScanner.LAUNCH_TARGET_GAME_DIR`）。 */
    private const val LAUNCH_TARGET_GAME_DIR = "DIR"

    /** 旧版目录哨兵 `[游戏目录]`。 */
    private const val LEGACY_GAME_DIR_TARGET = "[\u6E38\u620F\u76EE\u5F55]"

    /** `KrkrStartupDialogPolicy.EXTRA_ENABLED` 的字面值。 */
    private const val KR_SKIP_STARTUP_DIALOGS = "krSkipStartupDialogs"

    /** `GraphicsMonitorOptions.DEFAULT_REFRESH_MS`。 */
    private const val GRAPHICS_REFRESH_DEFAULT_MS = 2000

    /** Ethornell 宿主类名（不在 app 模块，只能用 setClassName）。 */
    private const val ETHORNELL_ACTIVITY = "com.core.ethornell.EthornellActivity"
}
