package com.galstruo.app.engine

import android.content.Context
import android.net.Uri
import com.core.nativeplugin.NativePluginInstallState
import com.core.nativeplugin.NativePluginManager
import com.galstruo.app.engine.plugin.EnginePluginBootstrap
import java.io.File
import java.util.Locale

/**
 * 引擎调度器 —— 把「扫描结果」变成「真正启动」。
 *
 * ## 职责边界
 * ```
 * GameScanner.scan(dir)          判断这是什么引擎
 *         ↓
 * EngineDispatcher.launch(...)   ← 本文件：按引擎分发到对应启动函数
 *         ↓
 * EngineLauncherLite.launchXxx  组装 Intent + 启动 Activity
 *         ↓
 * engine 模块的 Activity        真正跑游戏
 * ```
 *
 * ## 为什么需要这一层
 * `EngineLauncherLite` 有 11 个 `launchXxx()`，参数各不相同
 * （ONS 要 encoding、Siglus 要 language、Xs4 要 joypad……）。
 * UI 不应该知道这些细节 —— 它只知道「用户点了这个游戏，启动了」。
 *
 * 这一层负责：
 * 1. 按 [EngineType] 分发
 * 2. 给每个引擎填**合理的默认参数**（用户第一次玩不需要调这些）
 * 3. **原生插件保障**（KRKR / ONS / ARTEMIS 的 .so 不在 APK lib/ 里）
 * 4. **把 `launchXxx` 的 `Result` 失败翻译成可展示的原因**
 * 5. 统一错误处理
 * 6. runtime pack 预检（缺 pack 会说清楚而不是闪退）
 */
object EngineDispatcher {

    /**
     * 启动结果。
     *
     * 用 sealed class 而不是 Result<Unit>，因为失败原因要分给 UI 看 ——
     * 「未识别引擎」和「缺运行时包」用户要做的事完全不同。
     */
    sealed interface LaunchOutcome {
        /** 成功拉起引擎 Activity */
        data object Started : LaunchOutcome

        /**
         * 引擎识别出来了，但这个引擎我们还没接。
         *
         * 比如 Ren'Py / Ruffle / EasyRPG —— 上游有对应处理，
         * 但我们这版只接了 11 个主力引擎。
         */
        data class Unsupported(val engine: EngineType) : LaunchOutcome

        /** 认不出引擎。UI 应该让用户手动选 */
        data object UnknownEngine : LaunchOutcome

        /** 目录不存在 / 没权限 */
        data class InvalidPath(val message: String) : LaunchOutcome

        /** 缺运行时包（assets 里没有 / 解压失败） */
        data class MissingRuntime(val packId: String, val detail: String) : LaunchOutcome

        /** 启动过程抛异常 */
        data class Failed(val message: String, val cause: Throwable? = null) : LaunchOutcome
    }

    /**
     * 扫描并启动一个游戏目录。
     *
     * @param context 任意 Context
     * @param gameDir 游戏根目录
     * @param rootUri 用户选择的 SAF 根 URI 字符串。用于存档隔离和
     *        「重新授权」提示。没有就传 `Uri.fromFile(gameDir).toString()`
     */
    fun scanAndLaunch(
        context: Context,
        gameDir: File,
        rootUri: String = Uri.fromFile(gameDir).toString(),
    ): LaunchOutcome {
        if (!gameDir.isDirectory) {
            return LaunchOutcome.InvalidPath("目录不存在或无法访问：${gameDir.absolutePath}")
        }
        // 共享存储上的游戏目录需要存储读权限（targetSdk 28，各安卓版本通用）。
        // 没有它时 File.isDirectory 会返回 true，但 listFiles()/读文件全是 null ——
        // 扫描器只能回 UNKNOWN，用户看到「认不出引擎」，真实原因是没授权。
        // 这里提前把原因说清楚，比让他去猜「为什么这个游戏识别不出来」有用得多。
        sharedStorageBlocked(context, gameDir)?.let { return it }
        val result = GameScanner.scan(gameDir)
        return launch(context, result, gameDir, rootUri)
    }

    /**
     * 用已知的扫描结果启动。
     *
     * [EngineType.UNKNOWN] 时返回 [LaunchOutcome.UnknownEngine] ——
     * 交给 UI 弹引擎选择列表。
     */
    fun launch(
        context: Context,
        result: GameScanner.ScanResult,
        gameDir: File,
        rootUri: String,
    ): LaunchOutcome {
        val dir = gameDir.absolutePath
        val title = result.titleHint ?: gameDir.name

        return try {
            when (result.engine) {
                // ============================================================
                // KiriKiri —— 最主流的 galgame 引擎
                // ============================================================
                //
                // 默认参数说明：
                // - `renderer = "opengl"`：绝大多数 KRKR 游戏在 GLES 上正常；
                //   如果黑屏可以改成 software
                // - `skipStartupDialogs = true`：跳过引擎自带的配置对话框
                //   （手机上那些对话框很难点）
                // - `defaultFont = ""` + `forceDefaultFont = false`：
                //   **必须显式传**。上游 issue #74：不传的话引擎会读上次
                //   残留的 XML 配置，导致字体永远是被强制过的那个。
                //   注意这两个是 Boolean / String，不是 "0" 字符串 ——
                //   Intent extra 的类型必须对，写 "0" 会让 getBooleanExtra
                //   恒读 false。
                EngineType.KIRIKIRI -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchKirikiri(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        launchTarget = result.launchTarget.takeIf { it != "DIR" },
                        renderer = "opengl",
                        skipStartupDialogs = true,
                        scopedSaveDir = true,
                        defaultFont = "",
                        forceDefaultFont = false,
                    )
                }

                // ============================================================
                // ONS（ONScripter）
                // ============================================================
                //
                // `encoding = "gbk"`：中文汉化的 ONS 游戏绝大多数是 GBK。
                // 日文原版是 sjis。选错会全是乱码 —— 如果用户报乱码，
                // 这里改成 sjis 或让用户在设置里选。
                EngineType.ONS -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchOns(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        encoding = "gbk",
                        scopedSaveDir = true,
                        ignoreCutout = true,
                    )
                }

                // ============================================================
                // Artemis
                // ============================================================
                EngineType.ARTEMIS -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchArtemis(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                    )
                }

                // ============================================================
                // RPG Maker XP / VX / VX Ace
                // ============================================================
                //
                // ## 这里补的是什么
                // `GameScanner` 早就能识别 `.rgssad` / `.rgss2a` / `.rgss3a`
                // 和 `data/*.rxdata`，但 `EngineDispatcher` 把它归在
                // `Unsupported` 里 —— 于是用户导入 RPG Maker 游戏，
                // 扫描成功、却被告知「引擎暂未接入」。
                //
                // 而 engine 的 `RpgMakerActivity` 是完整移植的，
                // `launchTyrano` 用 `useRpgMakerRuntime = true` 就走它。
                //
                // ## 两个必须传对的参数
                // - `type = "RPG"`：不能留默认的 "Tyrano"，否则 engine
                //   按 Tyrano 的目录结构找文件，找不到就黑屏
                // - `useRpgMakerRuntime = true`：切到 RpgMakerActivity
                //
                // 传错的后果是「能开但存不了档」—— 因为 RPG Maker 的
                // 存档路径与 Tyrano 不同，用错 runtime 会写到引擎读不到的位置。
                EngineType.RPGMAKER -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "RPG",
                        useRpgMakerRuntime = true,
                    )
                }

                // ============================================================
                // SystemNNN（spt/sys.spt）
                // ============================================================
                //
                // ## 这里补的是什么
                // 扫描器早就能识别 `spt/sys.spt`，manifest 里也一直挂着
                // `com.tyranor.runtime.systemnnn.PlayerActivity` ——
                // 但**没有任何代码调用它**。用户导入 SystemNNN 游戏，
                // 扫描成功、却落在 Unsupported 里被告知「引擎暂未接入」。
                //
                // 这是移植时漏掉的一整条链路：活动在、壳在、只差这一行分发。
                EngineType.SYSTEMNNN -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchSystemNnn(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                    )
                }

                // ============================================================
                // Tyrano / VN / WebOther（WebView 壳，TyranoActivity）
                // ============================================================
                EngineType.TYRANO -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "Tyrano",
                    )
                }

                EngineType.VN -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "VN",
                    )
                }

                EngineType.WEB_OTHER -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "WebOther",
                    )
                }

                // ============================================================
                // RPG Maker MV / MZ（同一套壳，走 RpgMakerActivity 运行时）
                // ============================================================
                //
                // 这两个类型要 `useRpgMakerRuntime = true`（:rpgmaker 进程，v1/v2 运行时），
                // 且 TYPE 必须是 `RPG` / `RMMZ` —— 传错会让宿主注入错误的 JS hook，
                // 存档桥与输入重映射静默失效（游戏能开，但存不了档）。
                EngineType.RPG_MV -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "RPG",
                        useRpgMakerRuntime = true,
                    )
                }

                EngineType.RPG_MZ -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "RMMZ",
                        useRpgMakerRuntime = true,
                    )
                }

                // ============================================================
                // Siglus（Key / VisualArt's 后期）
                // ============================================================
                EngineType.SIGLUS -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchSiglus(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        language = null, // auto
                    )
                }

                // ============================================================
                // RealLive / AVG32 / UK2 —— 都走 framebuffer 宿主
                // ============================================================
                //
                // 这三个是 VisualArt's 的老引擎，共用同一个
                // FramebufferGameActivity，靠 GAMES_ENGINE extra 区分。
                EngineType.REALLIVE,
                EngineType.AVG32,
                EngineType.UK2,
                -> {
                    val engineId = when (result.engine) {
                        EngineType.REALLIVE -> "reallive"
                        EngineType.AVG32 -> "avg32"
                        else -> "uk2"
                    }
                    dispatch(context, result.engine) {
                        EngineLauncherLite.launchFramebuffer(
                            context = context,
                            gameDir = dir,
                            rootUri = rootUri,
                            title = title,
                            engineId = engineId,
                            nls = "auto",
                        )
                    }
                }

                // ============================================================
                // FVP
                // ============================================================
                EngineType.FVP -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchFvp(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        nls = "sjis",
                    )
                }

                // ============================================================
                // Ethornell / BGI
                // ============================================================
                EngineType.ETHORNELL -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchEthornell(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        nls = "sjis",
                    )
                }

                // ============================================================
                // System35 / System4
                // ============================================================
                EngineType.XSYS35 -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchXs35(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        scopedSaveDir = true,
                        renderer = "auto",
                    )
                }

                EngineType.XSYS4 -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchXs4(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        scopedSaveDir = true,
                        encoding = "sjis",
                        joypad = "auto",
                    )
                }

                // ============================================================
                // CMVS
                // ============================================================
                //
                // CMVS 宿主不是靠 Intent 启动游戏，而是读 `filesDir/launch.cfg`；
                // 本层没有生成该文件的职责（游戏布局只有 CMVS 自己的解包流程知道），
                // 所以这里会稳定返回失败 —— 至少要让用户看见原因，
                // 而不是点了之后什么都没发生。
                EngineType.CMVS -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchCmvs(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                    )
                }

                // ============================================================
                // 以下引擎上游支持、但我们这版确实没接
                // ============================================================
                //
                // 返回 Unsupported 而不是崩溃 —— UI 可以告诉用户
                // 「这个引擎还不支持」并给出替代方案（比如用外部模拟器）。
                //
                // ## 已接但曾经躺在这一组里的
                // Tyrano / VN / WebOther / RPG_MV / RPG_MZ 全部改到上面去了：
                // engine 模块的 `TyranoActivity` 与 `RpgMakerActivity` 是**完整移植**过来的
                // （读全了 LaunchContract 的 SCOPED_SAVE_*/WEB_*/RPG_* 契约），
                // 它们之前被判 Unsupported 不是能力缺失，只是调度器没接。
                EngineType.RENPY,
                EngineType.RUFFLE,
                EngineType.EASYRPG,
                EngineType.YURIS,
                EngineType.CATSYSTEM2,
                EngineType.IMPACTO,
                EngineType.SHIINARIO,
                EngineType.RUNTIME_MODULE,
                EngineType.PC,
                EngineType.ANDROID_APP,
                EngineType.PSP,
                EngineType.NINTENDO_SWITCH,
                -> LaunchOutcome.Unsupported(result.engine)

                EngineType.UNKNOWN -> LaunchOutcome.UnknownEngine
            }
        } catch (e: Exception) {
            // ActivityNotFoundException（引擎 Activity 没注册到 Manifest）
            // 是最常见的失败原因之一，单独说明
            val msg = when {
                e is android.content.ActivityNotFoundException ->
                    "找不到引擎页面：${e.message}。可能是 engine 的 Activity 没有注册到 AndroidManifest"
                else -> e.message ?: e::class.java.simpleName
            }
            LaunchOutcome.Failed(msg, e)
        }
    }

    // ================================================================
    // 启动包装
    // ================================================================

    /**
     * 统一启动包装：插件保障 → 真正拉起 → 把失败翻译成 [LaunchOutcome]。
     *
     * ## 为什么必须检查 `Result`
     * `EngineLauncherLite.launchXxx()` 全部是 `runCatching { ... }`，前置校验
     * （游戏目录不存在、runtime pack 解压失败、存档目录建不出来、
     * Ethornell 的 `nls` 非法、CMVS 缺 `launch.cfg` ……）都以 **失败 Result**
     * 的形式返回，而不是抛异常。
     *
     * 旧实现直接 `LaunchOutcome.Started`，等于把这些失败全部吞掉：
     * 用户点「开始游戏」，界面提示「已启动」，然后什么都没发生 ——
     * 这是「引擎跑不起来」里最难排查的一类，因为日志里连异常都没有。
     */
    private inline fun dispatch(
        context: Context,
        engine: EngineType,
        launch: () -> Result<Unit>,
    ): LaunchOutcome {
        pluginBlocker(context, engine)?.let { return it }
        launch().exceptionOrNull()?.let { return classifyLaunchFailure(it) }
        return LaunchOutcome.Started
    }

    /**
     * KRKR / ONS / ARTEMIS 的 `.so` 不在 APK 的 `lib/` 里（见 `app/build.gradle.kts`
     * 的 jniLibs excludes），而是打成 `assets/nativeplugins/<engine>.zip.xz`，
     * 由 [EnginePluginBootstrap] 解压到 `filesDir/engine_plugins/<engine>/current/arm64-v8a/`。
     * 引擎宿主按**绝对路径** `System.load` 那里的 so，没解压就是启动即失败。
     *
     * ## 为什么这里不直接调 `ensureForLaunch()`
     * `ensureForLaunch()` 在未安装时会**同步**解压（kirikiroid2 13.5MB + artemis 5.4MB），
     * 而本函数的调用方在 UI 线程（`GalStoreApp` 的 `onLaunchGame` 里紧跟着弹 Toast）。
     * 首次点启动若正好撞上预装没跑完，同步解压会把主线程卡住 → ANR。
     *
     * 所以先只**读**状态（纯 prefs + 文件存在性，无 IO 放大）：
     * - 已安装且启用 → 放行
     * - 已安装但被用户关掉 → 调 `ensureForLaunch` 强制启用（只写 prefs，很快）
     * - 未安装 → 预装还在跑，让用户重试即可，不阻塞主线程
     * - 目录损坏 → 明确报错，让用户重装插件
     */
    private fun pluginBlocker(context: Context, engine: EngineType): LaunchOutcome? {
        val engineId = when (engine) {
            EngineType.KIRIKIRI -> "kirikiroid2"
            EngineType.ONS -> "ons"
            EngineType.ARTEMIS -> "artemis"
            else -> return null
        }
        val state = try {
            when (engine) {
                EngineType.KIRIKIRI -> NativePluginManager.kirikiroid2InstallState(context)
                EngineType.ONS -> NativePluginManager.onsInstallState(context)
                else -> NativePluginManager.artemisInstallState(context)
            }
        } catch (_: Throwable) {
            // 读状态本身失败不该阻断启动：交给宿主自己的 loadLibraries 报错。
            return null
        }
        return when (state) {
            NativePluginInstallState.INSTALLED_ENABLED -> null
            NativePluginInstallState.INSTALLED_DISABLED -> {
                val failure = EnginePluginBootstrap.ensureForLaunch(context, engine)
                if (failure == null) {
                    null
                } else {
                    LaunchOutcome.MissingRuntime(
                        packId = engineId,
                        detail = "引擎插件被关闭且无法自动启用，请在设置里重新启用 $engineId 插件",
                    )
                }
            }
            NativePluginInstallState.NOT_INSTALLED -> LaunchOutcome.MissingRuntime(
                packId = engineId,
                detail = "引擎插件正在首次解压（$engineId），请稍等几秒再点一次「开始游戏」",
            )
            NativePluginInstallState.INVALID -> LaunchOutcome.MissingRuntime(
                packId = engineId,
                detail = "引擎插件文件不完整（$engineId），请重新安装或清除应用数据后重试",
            )
        }
    }

    /**
     * `launchXxx` 失败 → [LaunchOutcome]。
     *
     * 这里只按**消息内容**粗分类，不做脆弱的结构判断：
     * `require`/`check` 抛出的 `IllegalArgumentException`/`IllegalStateException`
     * 都带中文说明，直接透传给 UI 比替换成「启动失败」有用得多。
     */
    private fun classifyLaunchFailure(cause: Throwable): LaunchOutcome {
        val message = cause.message?.takeIf { it.isNotBlank() }
        val text = message ?: cause::class.java.simpleName
        val lowered = text.lowercase(Locale.ROOT)
        val runtimeRelated = lowered.contains("运行库") ||
            lowered.contains("runtime pack") ||
            lowered.contains("assets/engine-runtime") ||
            lowered.contains("解压失败")
        return when {
            cause is android.content.ActivityNotFoundException -> LaunchOutcome.Failed(
                "找不到引擎页面：${cause.message}。可能是 engine 的 Activity 没有注册到 AndroidManifest",
                cause,
            )
            runtimeRelated -> LaunchOutcome.MissingRuntime(
                packId = guessPackId(lowered),
                detail = text,
            )
            cause is IllegalArgumentException -> LaunchOutcome.InvalidPath(text)
            else -> LaunchOutcome.Failed(text, cause)
        }
    }

    private fun guessPackId(loweredMessage: String): String = when {
        loweredMessage.contains("krkrsdl3") -> "krkrsdl3"
        loweredMessage.contains("siglus") -> "siglus"
        loweredMessage.contains("fvp") || loweredMessage.contains("librfvp") -> "fvp"
        loweredMessage.contains("ethornell") -> "ethornell"
        loweredMessage.contains("xsystem") -> "xsystem"
        loweredMessage.contains("cmvs") -> "cmvs"
        loweredMessage.contains("systemnnn") -> "systemnnn"
        loweredMessage.contains("ijk") -> "ijk"
        else -> "unknown"
    }

    /**
     * Android 11+ 共享存储可读性检查。
     *
     * `MANAGE_EXTERNAL_STORAGE` 已在清单里声明，但没有它时 `File.isDirectory`
     * 依然可能返回 true，而 `listFiles()` 直接给 null —— 扫描器只能回 `UNKNOWN`，
     * 用户看到「认不出引擎」。把真实原因提前说出来。
     *
     * 只对**共享存储**路径做提示：应用私有目录（`filesDir` / `getExternalFilesDir`）
     * 不需要该权限，误报会挡住正常启动。
     */
    private fun sharedStorageBlocked(context: Context, gameDir: File): LaunchOutcome? {
        val path = try {
            gameDir.canonicalPath
        } catch (_: Throwable) {
            gameDir.absolutePath
        }
        if (isUnderAppPrivateStorage(context, path)) return null
        if (!isSharedStoragePath(path)) return null
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            (
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
                    runCatching { android.os.Environment.isExternalStorageManager() }.getOrDefault(false)
            )
        if (granted) return null
        return LaunchOutcome.InvalidPath(
            "没有存储权限，读不到 ${gameDir.absolutePath}。" +
                "请在 系统设置 → 应用 → GalAether → 权限 中允许「存储」或「文件和媒体」后重试",
        )
    }

    /**
     * 应用私有目录（`filesDir` / `cacheDir` / `getExternalFilesDir`）不需要
     * `MANAGE_EXTERNAL_STORAGE`，误报会挡住正常启动。
     */
    private fun isUnderAppPrivateStorage(context: Context, canonicalPath: String): Boolean {
        val roots = buildList {
            // 显式标注 String? —— canonicalPath 是平台类型 String!，
            // runCatching 的泛型参数在 delegate 链里推断不出来。
            runCatching { context.applicationContext.filesDir.canonicalPath }
                .getOrNull()?.let { add(it) }
            runCatching { context.applicationContext.cacheDir.canonicalPath }
                .getOrNull()?.let { add(it) }
            runCatching {
                context.applicationContext.getExternalFilesDir(null)?.canonicalPath.orEmpty()
            }.getOrNull()?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        // 一个都拿不到时保守放行：宁可让宿主自己报错，也不要在能用的设备上误报。
        if (roots.isEmpty()) return true
        return roots.any { canonicalPath.startsWith(it) }
    }

    /**
     * `/storage/emulated/0/...`、`/storage/<卷>/...`、`/sdcard/...` 都算共享存储。
     * 应用私有外部目录（`/storage/emulated/0/Android/data/<pkg>/...`）不算。
     */
    private fun isSharedStoragePath(path: String): Boolean {
        val normalized = path.replace('\\', '/')
        if (normalized.contains("/Android/data/")) return false
        if (normalized.contains("/Android/obb/")) return false
        return normalized.startsWith("/storage/") || normalized.startsWith("/sdcard/")
    }

    /**
     * 预检所有 runtime pack 是否就绪。
     *
     * ## 为什么要预检
     * 引擎首次启动时会调 `NativeRuntimePack.ensure()` 从 assets 解压
     * 大体积 .so（siglus 24MB / krkrsdl3 27MB / rfvp 40MB…）。
     * 这个过程要几十秒，且如果 assets 里缺包会直接失败。
     *
     * 在用户点「开始游戏」时先跑一遍预检，可以在启动前就发现
     * 「这个安装包是坏的」，而不是让用户对着黑屏等一分钟。
     *
     * @return 缺的 pack id 列表。空列表表示全部就绪
     */
    /**
     * 当前**真正支持**的引擎显示名清单。
     *
     * ## 为什么要暴露这个
     * `Unsupported` 的错误提示要告诉用户「当前支持哪些」。如果那个列表
     * 是硬编码在 UI 里的字符串，那么每次接入新引擎都会忘记更新它 ——
     * 这次审计就发现 UI 的清单里漏了 RPG Maker 和 SystemNNN。
     *
     * 所以把它放在这里，与 `launch()` 的 when 分支**在同一文件**，
     * 改分支时更容易同时看到这个清单。
     *
     * 注意：`EASYRPG` / `RENPY` / `SHIINARIO` / `YURIS` 不在里面 ——
     * engine 模块没有这四个引擎的宿主 Activity，扫描器认得出但跑不了。
     * 它们的正确归宿是「告诉用户用外部模拟器」而不是假装支持。
     */
    fun supportedEngineNames(): List<String> = listOf(
        EngineType.KIRIKIRI,
        EngineType.ONS,
        EngineType.ARTEMIS,
        EngineType.TYRANO,
        EngineType.SIGLUS,
        EngineType.REALLIVE,
        EngineType.AVG32,
        EngineType.UK2,
        EngineType.FVP,
        EngineType.ETHORNELL,
        EngineType.XSYS35,
        EngineType.XSYS4,
        EngineType.CMVS,
        EngineType.SYSTEMNNN,
        EngineType.RPGMAKER,
        EngineType.RPG_MV,
        EngineType.RPG_MZ,
        EngineType.VN,
        EngineType.WEB_OTHER,
    ).map { it.displayName }
    fun preflightRuntimePacks(context: Context): List<String> {
        // ============================================================
        // 单一事实源：GalAetherApp.RUNTIME_PACKS
        // ============================================================
        //
        // ## 为什么改成引用而不是各写一份
        // 之前这里是一份硬编码的字符串列表，而
        // `GalAetherApp.RUNTIME_PACKS` 是另一份常量列表 ——
        // **同样的 8 个 pack 写了两遍**。
        //
        // 两份清单必然漂移：将来上游加一个 pack，改了 A 处忘了 B 处，
        // 结果就是「启动前预检说齐了，实际 bootJob 没解压」——
        // 症状是首次启动某个引擎必然失败，而且日志里看不出原因。
        //
        // 现在只有一处定义（GalAetherApp.RUNTIME_PACKS），
        // 这里直接引用。改任何一个引擎的 pack 清单只需动一个地方。
        //
        // 注意：GalAetherApp.RUNTIME_PACKS 是 private —— 需要改成 internal。
        val required = com.galstruo.app.GalAetherApp.RUNTIME_PACKS
        return required.filter { packId ->
            try {
                // 直接用 engine 模块的公开 API。
                // NativeRuntimePack.ensure 返回 true 表示
                // 「已解压且校验通过，可以 dlopen」。
                !com.core.nativeplugin.NativeRuntimePack.ensure(context, packId)
            } catch (_: Exception) {
                true
            }
        }
    }
}
