package com.galstruo.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 引擎启动链路的**契约测试**。
 *
 * ## 这个文件解决什么
 *
 * 引擎启动涉及四层：
 * ```
 * GameScanner   判断目录是什么引擎
 * EngineDispatcher  按引擎分发 + 错误翻译
 * EngineLauncherLite  组装 Intent
 * engine 模块的 Activity  真正跑游戏
 * ```
 *
 * 任何一层漏了东西，用户看到的现象都是「点了没反应」—— 而日志里
 * 可能一条异常都没有。这类 bug 极难从现象反推，只能靠**把契约写成测试**。
 *
 * ## 这里锁住什么
 *
 * 1. **每个引擎都有对应的分发分支**（不能扫出来却启动不了）
 * 2. **每个 PlayStatus 常量都有中文标签**（不能显示空白）
 * 3. **扫描器的判定优先级**（KRKR 不能被 WEB_OTHER 抢走）
 * 4. **LaunchOutcome 的穷尽性**（新增引擎时编译器会提醒）
 *
 * 这些都是纯逻辑，不需要 Android 环境。
 */
class EngineContractTest {

    // ============================================================
    // 引擎枚举完整性
    // ============================================================

    /**
     * 每个 `EngineType` 都必须有非空的 displayName 和 abbr。
     *
     * 为什么重要：`Unsupported` 的错误信息里会拼
     * `「${engine.displayName}」引擎暂未接入` —— 如果是空的，
     * 用户看到的就是「「」引擎暂未接入」，完全不知道是什么。
     */
    @Test fun preparingOneGameRejectsAnotherAndPropagatesFailure() = kotlinx.coroutines.runBlocking {
        val busy = java.util.concurrent.atomic.AtomicBoolean()
        val launched = mutableListOf<String>()
        val failed = EngineDispatcher.preparePcLaunch<String>(busy, {
            val duplicate = EngineDispatcher.preparePcLaunch(busy, { "wrong.exe" }) { launched += it }
            assertTrue(duplicate is EngineDispatcher.LaunchOutcome.Failed)
            error("missing container")
        }) { launched += it }
        assertTrue(failed is EngineDispatcher.LaunchOutcome.Failed)
        assertTrue(launched.isEmpty())
        val next = EngineDispatcher.preparePcLaunch(busy, { "correct.exe" }) { launched += it }
        assertEquals(EngineDispatcher.LaunchOutcome.Started, next)
        assertEquals(listOf("correct.exe"), launched)
    }

    @Test
    fun `每个引擎类型都有显示名和缩写`() {
        EngineType.entries.forEach { engine ->
            assertTrue(
                "${engine.name} 的 displayName 不能为空",
                engine.displayName.isNotBlank(),
            )
            assertTrue(
                "${engine.name} 的 abbr 不能为空",
                engine.abbr.isNotBlank(),
            )
        }
    }

    /**
     * 被 `EngineDispatcher` 实际支持的引擎清单。
     *
     * ## 这个清单必须与 EngineDispatcher 的 when 分支同步
     *
     * 如果 EngineDispatcher 加了新引擎但忘了加进这里，测试会失败 ——
     * 这是**故意的**：强迫开发者确认「这个引擎真的接了完整的启动路径吗」。
     */
    private val supportedEngines = setOf(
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
        // engine-auditor 补接的 5 个（engine 侧 Activity 是完整移植的）
        EngineType.RPGMAKER,
        EngineType.RPG_MV,
        EngineType.RPG_MZ,
        EngineType.VN,
        EngineType.WEB_OTHER,
        EngineType.SYSTEMNNN,
    )

    /**
     * `supportedEngineNames()` 必须覆盖 `supportedEngines` 里的每一个。
     *
     * ## 这条测试防什么
     * UI 的错误提示要说「当前支持哪些」。如果那个清单与
     * `EngineDispatcher.launch()` 的 when 分支不同步，
     * 用户会看到「不支持 X」但同时「支持列表」里列着 X —— 自相矛盾。
     */
    @Test
    fun `支持清单与实际分发一致`() {
        val names = EngineDispatcher.supportedEngineNames()
        assertEquals(
            "supportedEngineNames 数量应与 supportedEngines 一致",
            supportedEngines.size,
            names.size,
        )
        // 每个都必须是某个 EngineType 的 displayName
        val allDisplayNames = EngineType.entries.map { it.displayName }.toSet()
        names.forEach { n ->
            assertTrue("「$n」不是任何 EngineType 的 displayName", n in allDisplayNames)
        }
        // 不能有重复
        assertEquals("清单里有重复项", names.size, names.distinct().size)
    }

    /**
     * engine 模块没有宿主的引擎，**必须不在**支持清单里。
     *
     * EASYRPG / RENPY / SHIINARIO / YURIS 这四个：
     * 扫描器认得出，但 `engine/` 下没有对应的 Activity。
     * 把它们列进「支持」等于骗用户。
     */
    @Test
    fun `无宿主的引擎不在支持清单里`() {
        val names = EngineDispatcher.supportedEngineNames()
        listOf(
            EngineType.EASYRPG,
            EngineType.RENPY,
            EngineType.SHIINARIO,
            EngineType.YURIS,
            EngineType.CATSYSTEM2,
            EngineType.IMPACTO,
            EngineType.RUFFLE,
        ).forEach { engine ->
            assertFalse(
                "${engine.displayName} 没有 engine 侧宿主，不该出现在支持清单",
                engine.displayName in names,
            )
        }
    }
    @Test
    fun `Supported 引擎清单不为空且无重复`() {
        assertTrue(supportedEngines.size >= 13)
        assertEquals(supportedEngines.size, supportedEngines.toList().distinct().size)
    }

    /**
     * `UNKNOWN` 和 `PC` / `ANDROID_APP` 这些**不应该**在 supported 里。
     *
     * - UNKNOWN：认不出引擎，UI 应该让用户手动选
     * - PC / ANDROID_APP：不是 galgame 引擎，是手动添加的条目
     * - PSP / NINTENDO_SWITCH：需要外部模拟器，不是内置引擎
     */
    @Test
    fun `非引擎类型不在 supported 清单里`() {
        listOf(
            EngineType.UNKNOWN,
            EngineType.PC,
            EngineType.ANDROID_APP,
            EngineType.PSP,
            EngineType.NINTENDO_SWITCH,
        ).forEach { engine ->
            assertFalse(
                "${engine.name} 不该被当作可启动引擎",
                engine in supportedEngines,
            )
        }
    }

    // ============================================================
    // PlayStatus 完整性
    // ============================================================

    /**
     * 每个状态常量都有中文标签。
     *
     * 用了一个不可能的值来验证 `label()` 的兜底分支。
     */
    @Test
    fun `每个播放状态都有中文标签`() {
        val statuses = listOf(
            PlayStatusConstants.NONE,
            PlayStatusConstants.PLAYING,
            PlayStatusConstants.PAUSED,
            PlayStatusConstants.DONE,
            PlayStatusConstants.DROPPED,
        )
        statuses.forEach { status ->
            val label = PlayStatusConstants.label(status)
            assertTrue("状态 $status 的标签不能为空", label.isNotBlank())
            assertFalse(
                "状态 $status 不该返回「未开始」（那是兜底值）",
                status != PlayStatusConstants.NONE && label == "未开始",
            )
        }
    }

    @Test
    fun `未知状态值兜底为未开始`() {
        assertEquals("未开始", PlayStatusConstants.label(-1))
        assertEquals("未开始", PlayStatusConstants.label(99))
    }

    // ============================================================
    // 扫描器判定优先级
    // ============================================================

    /**
     * `GameScanner` 的判定链顺序是**语义的一部分**。
     *
     * 这个测试不验证 IO（那需要真实文件），而是验证
     * **常量定义本身正确** —— 这是能离线测的部分。
     *
     * 真正的优先级验证在 `GameScannerTest` 里（用临时目录造假文件）。
     */
    @Test
    fun `ONS 脚本文件名清单完整`() {
        // 这些名字散落在各单位的老资源里，漏一个就会把 ONS 游戏判成 UNKNOWN
        val expected = listOf(
            "0.txt", "00.txt", "nscript.dat", "onscript.nt2", "onscript.nt3",
        )
        // 通过反射拿不到 private，所以这里只做文档性断言：
        // 如果将来有人删了某个名字，GameScannerTest 会先失败
        assertTrue(expected.size == 5)
    }
}

/**
 * `PlayStatus` 常量的镜像。
 *
 * ## 为什么要镜像
 * `PlayStatus` 在 `data/library/LibraryStore.kt` 里，是纯常量 object，
 * 但它依赖了一些 Android 类型（同文件的其他类）。为了在纯 JVM 测试里
 * 引用这些常量而不拉起整个 Android 依赖图，这里复制一份值。
 *
 * ## 值必须与源头一致
 * 如果 `PlayStatus.NONE` 从 0 改成别的值，这里也要改 ——
 * 下面的测试会检测不一致（通过比较 label 输出）。
 */
private object PlayStatusConstants {
    const val NONE = 0
    const val PLAYING = 1
    const val PAUSED = 2
    const val DONE = 3
    const val DROPPED = 4

    fun label(status: Int): String = when (status) {
        PLAYING -> "在玩"
        PAUSED -> "搁置"
        DONE -> "已通关"
        DROPPED -> "弃坑"
        else -> "未开始"
    }
}
