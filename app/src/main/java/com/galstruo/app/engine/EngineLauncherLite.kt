package com.galstruo.app.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import com.core.engine.LaunchContract
import java.io.File
import java.util.Locale
import java.util.UUID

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
import com.core.nativeplugin.NativePluginManager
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
 *  - CMVS 的 `launch.cfg` 现在由本文件的 [writeCmvsLaunchConfig] 负责写入
 *    （上游把它留在调用方，但本项目的调用方从来不存在 —— 那等于 CMVS 永远起不来）。
 *  - 仍未搬过来的：存储权限申请、Artemis PFS 解包与 `system.ini` 补丁、
 *    KRKR 单游戏设置的读取与下发。
 *
 * 所有 `Result.failure` 里的异常都保证是可读的 `IllegalStateException` / `IllegalArgumentException`，
 * 不做静默吞异常——启动失败必须能被上层显示出来（`EngineDispatcher` 会把它翻译成
 * `LaunchOutcome`，UI 再弹 Toast）。
 */
object EngineLauncherLite {

    private const val TAG = "EngineLauncherLite"
    /**
     * SystemNNN 的宿主 Activity。
     *
     * 单独提出来是因为它的包名 `com.tyranor.runtime.systemnnn` 与
     * 其他引擎的 `com.core.*` 风格不一致 —— import 进来容易和
     * 其他 PlayerActivity 混淆，用全限定名更清楚。
     */
    private val COM_TYRANOR_RUNTIME_SYSTEMNNN_PLAYER: Class<*> =
        Class.forName("com.tyranor.runtime.systemnnn.PlayerActivity")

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
        } else {
            // Kirikiroid2 内核：libgame.so / libgame134.so **不在** APK 的 lib/ 里，
            // 只能来自 filesDir/engine_plugins/kirikiroid2/current/arm64-v8a/。
            //
            // 缺失时宿主会抛 UnsatisfiedLinkError（Kirikiroid139.java / Kirikiroid134.java）
            // 或在 KR2Activity:347 抛裸 UnsatisfiedLinkError —— 都是进程级崩溃。
            // 宿主的注释明确写了「插件缺失应在引擎页预检拦截」，而那个预检此前不存在。
            val requiredLib = if (engineVersion134) "libgame134.so" else "libgame.so"
            check(NativePluginManager.kirikiroid2LibPath(context, requiredLib) != null) {
                "Kirikiroid2 插件未就绪（缺 $requiredLib）：请等插件首次解压完成，" +
                    "或在设置里重新启用 Kirikiroid2 插件"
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

        // ONS 的 9 个 .so（libonsyuri / libSDL2* / liblua / libjpeg / libbz2 …）同样不在
        // APK 的 lib/ 里。OnsLibLoader 的缺失处理是**抛异常**：
        //   load()                → IllegalStateException("ONS plugin missing")
        //   getMainSharedObject() → IllegalStateException("ONS plugin missing libonsyuri.so")
        // 两者都发生在 ONScripter.onCreate → super 链上，是进程级崩溃，不是可恢复的失败。
        check(NativePluginManager.onsLibPath(context, "libonsyuri.so") != null) {
            "ONS 插件未就绪（缺 libonsyuri.so）：请等插件首次解压完成，或在设置里重新启用 ONS 插件"
        }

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

        // Artemis 的四个内核 .so 都在 nativeplugins/artemis 里，不在 APK lib/。
        // 宿主侧 `ArtemisLauncherBaseActivity:53` 是**无 null 守卫**的
        // `System.load(resolveArtemisEngineLibraryPath(engineLibName))`，
        // 路径为 null 时直接 UnsatisfiedLinkError（四个版本 V1/V2/V6/Clean 共用这条）。
        check(NativePluginManager.artemisLibPath(context, "lib${host.libName}.so") != null) {
            "Artemis 插件未就绪（缺 lib${host.libName}.so）：请等插件首次解压完成，" +
                "或在设置里重新启用 Artemis 插件"
        }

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
    // SystemNNN（spt/sys.spt）
    // ================================================================

    /**
     * 启动 SystemNNN 引擎的游戏。
     *
     * ## 为什么单独一个函数
     * SystemNNN 的宿主 `PlayerActivity` 用的是**完全不同的 intent 契约** ——
     * 不是 `LaunchContract.PATH` 那一套，而是 `RUNTIME_MODULE_*` 系列：
     *
     * ```
     * action = RUNTIME_MODULE_ACTION        （必须精确匹配，否则直接退回）
     * RUNTIME_MODULE_FOLDER_PATH            （游戏目录绝对路径）
     * RUNTIME_MODULE_PROTOCOL_VERSION       （整数，必须 == RUNTIME_MODULE_VERSION）
     * ROOT_URI                              （存档隔离用）
     * ```
     *
     * 这三条在 `PlayerActivity.onCreate` 里是**硬校验**：
     * - action 不对 → `returnToLibrary(open_failed, path_missing)`
     * - path 空 → 同上
     * - protocol 版本不匹配 → `returnToLibrary(protocol_unsupported)`
     * - path 不是绝对路径 → `path_not_absolute`
     *
     * 也就是说 intent 拼错任何一处，用户看到的是引擎界面闪一下就退回库，
     * 而不是崩溃 —— 极难从现象反推原因。
     *
     * ## 为什么不需要 ensureRuntimePack
     * SystemNNN 走的是 app 内的 Java/Kotlin 运行时 + `libsystemnnn.so`。
     * 那个 .so 属于 `systemnnn` runtime pack，但 `PlayerActivity`
     * 内部的 `SystemNnnHost` 会自己按需加载，不需要这里预解压。
     * （预解压在 `GalAetherApp.bootJob` 里已经统一做过了。）
     *
     * @param gameDir 含 `spt/sys.spt` 的游戏根目录
     */
    fun launchSystemNnn(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        val dir = File(gameDir)
        require(dir.isDirectory) { "游戏目录不存在或不可读: $gameDir" }

        // 宿主会再校验一次，但提前给出可诊断的错误比让它闪退好
        require(File(dir, "spt/sys.spt").exists()) {
            "这个目录里没有 spt/sys.spt，不是 SystemNNN 游戏"
        }

        val intent = Intent(context, COM_TYRANOR_RUNTIME_SYSTEMNNN_PLAYER).apply {
            // action 必须精确匹配 —— PlayerActivity 用它做第一道门禁
            action = LaunchContract.RUNTIME_MODULE_ACTION
            putExtra(LaunchContract.RUNTIME_MODULE_FOLDER_PATH, dir.absolutePath)
            putExtra(LaunchContract.RUNTIME_MODULE_PROTOCOL_VERSION, LaunchContract.RUNTIME_MODULE_VERSION)
            putExtra(LaunchContract.ROOT_URI, rootUri)
            // 旧版设置/存档迁移的身份键，不传时宿主回落到 game 目录
            putExtra(LaunchContract.RUNTIME_MODULE_SOURCE_IDENTITY_PATH, dir.absolutePath)
            title?.takeIf { it.isNotBlank() }?.let {
                putExtra(LaunchContract.RUNTIME_MODULE_GAME_TITLE, it)
            }
            if (darkMode) putExtra(LaunchContract.DARK_MODE, true)
        }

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

    /**
     * System 3.x 启动。
     *
     * ## 为什么这里必须预检场景档
     * `Xs35Activity.onCreate` 有两处 `finish(); return;` 发生在 `super.onCreate` **之前**
     * （缺游戏目录 `:74-75`、缺场景档 `:88-89`）。`onCreate` 未调用 super 就正常返回，
     * Android 会抛 **`SuperNotCalledException`** —— 那是崩溃，不是干净退出。
     *
     * 宿主自己在运行库那条路上明确避开了这个坑（`:92-95` 注释：保持 null 交给
     * `loadLibraries` 抛 `UnsatisfiedLinkError`），但前两条守卫仍然是「未 super 先 finish」。
     * 因此这两个条件必须在本函数里提前判定，让宿主那两条路径正常不可达。
     *
     * 判定口径与宿主 `containsScenarioScript` 逐字一致（`adisk.ald`，或 `s?*.ald` 且长度 ≥ 6），
     * 任何一侧改动都要同步另一侧。
     */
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
        // 宿主守卫一：目录必须绝对路径（这里必然成立，但仍显式要求，与宿主同口径）
        check(effectiveDir.isAbsolute) { "System35 游戏目录不是绝对路径: $effectiveDir" }
        // 宿主守卫二：必须有场景档，否则 native main() 打印 usage 退出 → 黑白屏 / 崩溃
        check(xs35HasScenarioAld(effectiveDir)) {
            "System35 游戏目录缺少场景档（adisk.ald 或 s?*.ald）：${effectiveDir.absolutePath}"
        }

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
     * CMVS 启动。
     *
     * ## 启动契约（三层，缺一层都不启动）
     * 1. `filesDir/launch.cfg` 必须存在，且里面有一行 `token=<值>`
     *    —— 由本函数写入，见 [writeCmvsLaunchConfig]。
     * 2. Intent extra `CMVS_LAUNCH_TOKEN` 必须**非空且等于**上面那个值
     *    —— `CmvsActivity.onCreate` 的三向判定（`startupAllowed`）。
     * 3. `NativeRuntimePack.libraryPath(PACK_CMVS, "libcmvs_android.so")` 必须非 null，
     *    且路径必须落在 `/engine_runtime/cmvs/` 下 —— `cmvs_loader.cpp:110-118` 的
     *    `is_expected_library` 硬校验，`.so` 在别处会被直接拒绝。
     *
     * 任一层失败宿主都走 `finish()`（静默退出，用户只看到闪一下），
     * 类型化原因写进 `launch-error.txt` 由 App 进程读取。
     *
     * ## 关于 `PATH`
     * 只有诊断意义。引擎真正读的是 `launch.cfg` 里的 `game=` / `user=`，
     * 它们必须是**绝对路径**（`libcmvs_android.so` 里有
     * "game and user paths must be absolute" 这条编译进去的错误串）。
     */
    fun launchCmvs(
        context: Context,
        gameDir: String,
        rootUri: String,
        title: String? = null,
        launchConfigToken: String? = null,
        profile: String? = null,
        scaleFilter: String? = null,
        darkMode: Boolean = false,
    ): Result<Unit> = runCatching {
        require(gameDir.isNotBlank()) { "gameDir 为空" }
        require(rootUri.isNotBlank()) { "rootUri 为空" }
        require(File(gameDir).isDirectory) { "游戏目录不存在或不可读: $gameDir" }
        check(ensureRuntimePack(context, NativeRuntimePack.PACK_CMVS)) {
            "cmvs 运行库解压失败（libcmvs_android.so 9.7MB）"
        }

        val gameRoot = File(gameDir).canonicalFile
        // 存档/用户目录：CMVS 的 user= 也是绝对路径，且必须存在（"no user directory"）。
        val userDir = File(File(context.filesDir, "cmvs_user"), safeSaveName(gameDir))
        check(userDir.isDirectory || userDir.mkdirs()) {
            "CMVS 用户目录创建失败: $userDir"
        }

        // token 每次启动重新生成：旧实现要求调用方传，而调用方从来不存在。
        val token = launchConfigToken?.takeIf { it.isNotBlank() } ?: newCmvsLaunchToken()
        val cfg = writeCmvsLaunchConfig(
            context = context,
            token = token,
            gameRoot = gameRoot,
            userDir = userDir,
            profile = profile,
            scaleFilter = scaleFilter,
        )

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
        Log.i(
            TAG,
            "cmvs launch cfg=${cfg.absolutePath} game=${gameRoot.absolutePath} user=${userDir.absolutePath}",
        )

        putCommonExtras(context, intent, rootUri, title, darkMode)
        startEngine(context, intent)
    }

    /**
     * 写 `filesDir/launch.cfg`。
     *
     * ## 宿主解析规则（唯一的权威来源，别改格式）
     * `CmvsActivity.readLaunchToken()`：
     * - 文件必须是普通文件且 `length() <= 65537`
     * - 按 UTF-8 读取，取**第一行** `startsWith("token=")` 的，`substringAfter("token=")` 后 trim
     * - 任何异常 → null（判失败）
     *
     * ## 键名来源
     * `game` / `user` / `profile` / `scale_filter` 来自 `libcmvs_android.so` 字符串池里
     * 连在一起的那组常量（`cmvs.profile` / `launch.cfg profile` / `profile` /
     * `game and user paths must be absolute` / `game path is not a directory` /
     * `scale_filter` / `no user directory`）。`token` 不在 .so 里 —— 它只服务 Kotlin 侧
     * 的三向判定，native 侧不读。
     *
     * 写入用临时文件 + 原子 rename，避免宿主读到半截配置。
     */
    private fun writeCmvsLaunchConfig(
        context: Context,
        token: String,
        gameRoot: File,
        userDir: File,
        profile: String?,
        scaleFilter: String?,
    ): File {
        val cfg = File(context.filesDir, "launch.cfg")
        val body = buildString {
            append("token=").append(token).append('\n')
            append("game=").append(gameRoot.absolutePath).append('\n')
            append("user=").append(userDir.absolutePath).append('\n')
            profile?.takeIf { it.isNotBlank() }?.let { append("profile=").append(it.trim()).append('\n') }
            scaleFilter?.takeIf { it.isNotBlank() }
                ?.let { append("scale_filter=").append(it.trim()).append('\n') }
        }
        // 宿主硬上限 65537；正常内容只有几百字节，超了说明参数里混进了脏东西。
        check(body.toByteArray(Charsets.UTF_8).size <= 65537) { "CMVS launch.cfg 超出宿主上限 65537 字节" }

        val tmp = File(context.filesDir, "launch.cfg.tmp")
        tmp.writeText(body, Charsets.UTF_8)
        if (cfg.exists() && !cfg.delete()) {
            tmp.delete()
            error("无法覆盖旧的 launch.cfg: $cfg")
        }
        if (!tmp.renameTo(cfg)) {
            tmp.delete()
            error("无法写入 launch.cfg: $cfg")
        }
        return cfg
    }

    /** 每次启动一个新 token；只用于「App 写的 cfg」和「Intent」之间的一次性配对。 */
    private fun newCmvsLaunchToken(): String =
        UUID.randomUUID().toString().replace("-", "")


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
        // 1.7.6：把游戏库里的原始文件夹也带给引擎。引擎启动失败时，失败页会用它判断
        // 「这个文件夹里有没有 .exe」，有就显示「用电脑模式运行」按钮（安卓引擎认错游戏时的退路）。
        if (!intent.hasExtra(LaunchContract.PC_FALLBACK_PATH)) {
            runCatching {
                intent.getStringExtra(LaunchContract.ROOT_URI)
                    ?.let { Uri.parse(it) }
                    ?.takeIf { it.scheme == "file" }
                    ?.path
                    ?.takeIf { it.isNotBlank() }
                    ?.let { intent.putExtra(LaunchContract.PC_FALLBACK_PATH, it) }
            }
        }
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
