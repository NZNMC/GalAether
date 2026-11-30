package com.galstruo.app.engine

import android.content.Context
import android.net.Uri
import java.io.File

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
 * 3. 统一错误处理
 * 4. runtime pack 预检（缺 pack 会说清楚而不是闪退）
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
                EngineType.KIRIKIRI -> {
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
                    LaunchOutcome.Started
                }

                // ============================================================
                // ONS（ONScripter）
                // ============================================================
                //
                // `encoding = "gbk"`：中文汉化的 ONS 游戏绝大多数是 GBK。
                // 日文原版是 sjis。选错会全是乱码 —— 如果用户报乱码，
                // 这里改成 sjis 或让用户在设置里选。
                EngineType.ONS -> {
                    EngineLauncherLite.launchOns(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        encoding = "gbk",
                        scopedSaveDir = true,
                        ignoreCutout = true,
                    )
                    LaunchOutcome.Started
                }

                // ============================================================
                // Artemis
                // ============================================================
                EngineType.ARTEMIS -> {
                    EngineLauncherLite.launchArtemis(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                    )
                    LaunchOutcome.Started
                }

                // ============================================================
                // Tyrano（Web 系）
                // ============================================================
                EngineType.TYRANO -> {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                    )
                    LaunchOutcome.Started
                }

                // ============================================================
                // Siglus（Key / VisualArt's 后期）
                // ============================================================
                EngineType.SIGLUS -> {
                    EngineLauncherLite.launchSiglus(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        language = null, // auto
                    )
                    LaunchOutcome.Started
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
                    EngineLauncherLite.launchFramebuffer(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        engineId = engineId,
                        nls = "auto",
                    )
                    LaunchOutcome.Started
                }

                // ============================================================
                // FVP
                // ============================================================
                EngineType.FVP -> {
                    EngineLauncherLite.launchFvp(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        nls = "sjis",
                    )
                    LaunchOutcome.Started
                }

                // ============================================================
                // Ethornell / BGI
                // ============================================================
                EngineType.ETHORNELL -> {
                    EngineLauncherLite.launchEthornell(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        nls = "sjis",
                    )
                    LaunchOutcome.Started
                }

                // ============================================================
                // System35 / System4
                // ============================================================
                EngineType.XSYS35 -> {
                    EngineLauncherLite.launchXs35(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        scopedSaveDir = true,
                        renderer = "auto",
                    )
                    LaunchOutcome.Started
                }

                EngineType.XSYS4 -> {
                    EngineLauncherLite.launchXs4(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        scopedSaveDir = true,
                        encoding = "sjis",
                        joypad = "auto",
                    )
                    LaunchOutcome.Started
                }

                // ============================================================
                // CMVS
                // ============================================================
                EngineType.CMVS -> {
                    EngineLauncherLite.launchCmvs(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                    )
                    LaunchOutcome.Started
                }

                // ============================================================
                // 以下引擎上游支持、但我们这版没接
                // ============================================================
                //
                // 返回 Unsupported 而不是崩溃 —— UI 可以告诉用户
                // 「这个引擎还不支持」并给出替代方案（比如用外部模拟器）。
                //
                // 注意 RPG_MV / RPG_MZ / VN / WEB_OTHER 都需要
                // TyranoUpstream app 层的 WebView 壳，那块代码依赖
                // Room / WebView 池化，没搬。
                EngineType.RPGMAKER,
                EngineType.RPG_MV,
                EngineType.RPG_MZ,
                EngineType.VN,
                EngineType.WEB_OTHER,
                EngineType.RENPY,
                EngineType.RUFFLE,
                EngineType.EASYRPG,
                EngineType.YURIS,
                EngineType.CATSYSTEM2,
                EngineType.IMPACTO,
                EngineType.SHIINARIO,
                EngineType.SYSTEMNNN,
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
    fun preflightRuntimePacks(context: Context): List<String> {
        val required = listOf(
            "siglus", "fvp", "ethornell", "krkrsdl3",
            "ijk", "xsystem", "cmvs", "systemnnn",
        )
        return required.filter { packId ->
            try {
                // 直接用 engine 模块的公开 API。
                // EngineLauncherLite 里那个同名函数是 private 的辅助封装，
                // 这里走 NativeRuntimePack.ensure 才是正路 ——
                // 它返回 true 表示「已解压且校验通过，可以 dlopen」。
                !com.core.nativeplugin.NativeRuntimePack.ensure(context, packId)
            } catch (_: Exception) {
                true
            }
        }
    }
}
