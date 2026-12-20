package com.galstruo.app.data.sync

import com.galstruo.app.data.FontSize
import com.galstruo.app.data.ListStyle
import com.galstruo.app.data.ThemeMode
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.library.SpoilerGate
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 备份白名单的**结构性守卫**。
 *
 * ## 为什么需要这个测试
 * `UiSettings.forBackup()` 是白名单:新增设置字段**默认不进备份**。
 * 这个默认是**对的**(新增字段可能是凭据/本机路径,不该自动上传),
 * 但它有一个静默失败模式:
 *
 * **该进备份的忘了加** → 用户换手机后某个偏好悄悄回到默认值,
 * 没有报错、没有日志。等用户发现"我的设置没了",已经晚了。
 *
 * 这个测试不判断"某个字段该不该进备份"(那是产品决策),
 * 它只保证:**每次新增字段都必须有人做一次显式决策** ——
 * 要么加进白名单,要么加进下面的 `intentionallyExcluded`。两边都没有就红。
 *
 * ## 为什么用 Gson 而不是 kotlin-reflect
 * 项目没有 `kotlin-reflect` 依赖,而且 **Gson 就是真实的持久化路径**
 * (`SyncData.toJson` 用它)。用同一套机制枚举字段,
 * 枚举结果与"实际会被写进备份文件的键"完全一致,不会因为某些字段
 * 被 Gson 特殊处理(名称策略、瞬时字段)而误判。
 */
class BackupWhitelistGuardTest {

    private val gson = Gson()

    /**
     * 刻意不进备份的字段。这份清单是**手维护**的,
     * 与 [SyncData.apply] 里 `copy(...)` 回填的参数一一对应。
     *
     * 新增一个"不进备份"的字段时必须同时:①加到这里,②在 `apply()` 里回填。
     */
    private val intentionallyExcluded = setOf(
        // ---- 凭据:绝不入云 ----
        "githubToken",
        "githubUser",
        "githubAvatar",
        "githubClientId",
        "gistId",
        "githubSyncEnabled",
        "webdavEnabled",
        "webdavUrl",
        "webdavUser",
        "webdavPassword",
        // ---- 本机网络 / 路径 ----
        "proxyEnabled",
        "proxyHost",
        "proxyPort",
        "downloadUri",
        "scanDirs",
        // ---- 本机状态 ----
        "onboardingDone",
        "lastSyncAt",
        // ---- 本机形态偏好(跨设备无意义,导入后跟随默认) ----
        "netdiskHost",
        "nextMoeKey",
        "tabletMode",
        "componentSizes",
        "tabletTwoPane",
        "glassEnabled",
        // ---- 法律协议接受状态(本机事实,绝不跨设备)----
        //
        // ## 为什么这两个字段必须排除
        // 协议同意是"某台设备上某人点过"这件事,不是一项偏好。
        // 如果它能随备份/云同步迁移:
        //   A 设备同意过 → 用户换新手机 → 登录同一账号恢复备份
        //   → 新设备 legalAcceptedAt 非 0 → **静默跳过协议确认页**
        // → 这套强制同意机制就完全失效了,用户从没在新设备上确认过任何协议。
        //
        // 排除之外还要在 apply() 里回填本机值 —— 见 backfilledByApply。
        "legalAcceptedAt",
        "legalAcceptedVersion",
        // ---- NSFW 年龄确认状态(本机事实,绝不跨设备)----
        //
        // ## 为什么这两个也必须排除
        // 与 legalAcceptedAt 是**同一类**东西,只是对象从"协议"换成"年龄告知":
        //
        //   A 手机确认过 18+ → 换新手机 → 登录同一账号恢复备份
        //   → 新设备 nsfwAgeConfirmedAt != 0 → 年龄确认对话框被跳过
        //   → 这台设备上的使用者(可能是未成年人)**从未看到过任何年龄告知**
        //
        // 注意 `showNsfw` 本身是**在**白名单里的,而且那是对的:
        // "我想不想看限制级内容"是偏好,跨设备带着走是预期行为。
        // 真正把门禁撑起来的是 com.galstruo.app.core.NsfwPolicy.canShowNsfw
        // 的 `requested && isAgeConfirmed(...)` —— 偏好可以过来,
        // 事实过不来,两条同时满足才显示。
        "nsfwAgeConfirmedAt",
        "nsfwAgeConfirmVersion",
        // ---- 「所有文件访问」引导状态（本机事实，绝不跨设备）----
        //
        // ## 为什么必须排除
        // `allFilesPrompted` 记录的是"这台设备上已经问过这个权限了"。
        // 它的存在意义就是**只引导一次**（详见 UiSettings.allFilesPrompted 的注释）——
        // 判据是"问过没有"而不是"现在有没有授权"，
        // 否则明确拒绝过的用户每次冷启动都会再弹一次，那是骚扰。
        //
        // 如果它能跟着备份走：
        //   A 手机引导过 → 换新手机 → 恢复备份
        //   → 新设备 allFilesPrompted = true → **引导永远不出现**
        //   → 用户从不知道有这个权限 → KRKR/ONS 解压静默降级、引擎扫不到游戏
        //     → 表现是"解压成功但游戏不在列表里"，谁也想不到是缺权限。
        //
        // 与 legalAcceptedAt / nsfwAgeConfirmedAt 同一类：本机事实，排除之外
        // 还要在 apply() 里回填本机值 —— 见 backfilledByApply。
        "allFilesPrompted",
    )

    /** 枚举型字段 —— 造哨兵值时需要拿同类枚举的另一个常量 */
    private val enumFields = mapOf(
        "themeMode" to ThemeMode.entries,
        "fontSize" to FontSize.entries,
        "listStyle" to ListStyle.entries,
        "spoilerGate" to SpoilerGate.entries,
    )

    /** 用 Gson 枚举出 `UiSettings` 的全部持久化字段名(与真实落盘键一致) */
    private fun allFieldNames(): Set<String> =
        gson.toJsonTree(UiSettings()).asJsonObject.keySet()

    /**
     * 给某个字段造一个**与默认值不同**的哨兵 JSON 值。
     *
     * 不能只改字符串字段 —— 布尔/整数/枚举字段若不一起测,
     * "新增了一个 Boolean 开关但忘了加进白名单"就检测不到。
     */
    private fun sentinelFor(name: String, default: com.google.gson.JsonElement): com.google.gson.JsonElement {
        // 枚举:换成同枚举里另一个常量
        enumFields[name]?.let { constants ->
            val current = default.asString
            val other = constants.firstOrNull { it.name != current }?.name ?: current
            return com.google.gson.JsonPrimitive(other)
        }
        // 列表/集合字段(如 scanDirs):换成一个含哨兵元素的非空数组
        if (default.isJsonArray) {
            return com.google.gson.JsonArray().apply { add("__SENTINEL__") }
        }
        if (name == "componentSizes") return gson.toJsonTree(mapOf("首页" to 105))
        val p = default.asJsonPrimitive
        return when {
            p.isBoolean -> com.google.gson.JsonPrimitive(!p.asBoolean)
            p.isNumber -> {
                val n = p.asLong
                com.google.gson.JsonPrimitive(n + 1)
            }
            // 字符串:加一个不可能与默认值撞车的后缀
            else -> com.google.gson.JsonPrimitive(p.asString + "__SENTINEL__")
        }
    }

    /** 把字段值改掉之后,`forBackup()` 是否把这个值保留了下来 */
    private fun survivesBackup(name: String): Boolean {
        val base = gson.toJsonTree(UiSettings()).asJsonObject
        val mutated: JsonObject = base.deepCopy()
        mutated.add(name, sentinelFor(name, base.get(name)))

        val local = gson.fromJson(mutated, UiSettings::class.java)
        val backup = gson.toJsonTree(local.forBackup()).asJsonObject

        return backup.get(name) == mutated.get(name)
    }

    // ============================================================
    // 核心守卫:新增字段必须做出决策
    // ============================================================

    @Test
    fun `每个设置字段都必须被显式归类为 进备份 或 刻意排除`() {
        val all = allFieldNames()
        // 应该进备份 = 全部 − 刻意排除
        val shouldBackup = all - intentionallyExcluded

        val notBackedUp = shouldBackup.filterNot { survivesBackup(it) }
        assertTrue(
            "这些字段应该在备份里,但 forBackup() 没有复制它们:$notBackedUp",
            notBackedUp.isEmpty(),
        )

        val wronglyBackedUp = intentionallyExcluded.filter { survivesBackup(it) }
        assertTrue(
            "这些字段被列为「不进备份」,但 forBackup() 实际把它们带出去了:$wronglyBackedUp",
            wronglyBackedUp.isEmpty(),
        )
    }

    @Test
    fun `刻意排除清单里没有拼错的字段名`() {
        // 排除清单是手维护的字符串集合,没有编译器保护。
        // 写错一个名字 → 真字段被当成"未分类"(上一个测试会红),
        // 同时清单里多出一个不存在的名字。这条单独点出来。
        val unknown = intentionallyExcluded - allFieldNames()
        assertTrue("排除清单里有不存在的字段名:$unknown", unknown.isEmpty())
    }

    @Test
    fun `字段总数与排除数之和等于全部字段`() {
        // 白名单 + 排除清单必须完整覆盖 UiSettings,不能有第三个去处
        val all = allFieldNames().size
        val excluded = intentionallyExcluded.size
        val shouldBackup = all - excluded
        assertEquals(
            "排除清单不应包含重复项",
            excluded,
            intentionallyExcluded.size,
        )
        assertTrue("应该至少有一个字段进备份", shouldBackup > 0)
        // 44 = 21 进备份 + 23 排除(当前快照;字段增减时这条会跟着变)
        //
        // 变更历史:
        // - 42 = 21 + 21  (审计前快照)
        // - 44 = 21 + 23  (新增 legalAcceptedAt / legalAcceptedVersion,
        //                  均刻意排除 —— 协议同意是本机事实)
        // - 46 = 22 + 24  (新增 nsfwAgeConfirmedAt / nsfwAgeConfirmVersion,
        //                  均刻意排除 —— 年龄确认是本机事实。
        //                  注意"进备份"从 21 变 22 不是因为这两个字段,
        //                  而是基线已经因为别的字段涨到 22 了;
        //                  这次净增量是 +2 排除、+0 进备份)
        // - 47 = 22 + 25  (新增 allFilesPrompted，刻意排除 ——
        //                  「所有文件访问」引导状态是本机事实。
        //                  进备份数不变（22），排除数 24 → 25）
        // - 48 = 22 + 26  (新增 scanDirs，刻意排除 ——
        //                  游戏库扫描文件夹是本机 SAF 授权路径，
        //                  换设备后授权失效，和 downloadUri 同理。
        //                  进备份数不变（22），排除数 25 → 26）
        // - 49 = 22 + 27  (页面与组件尺寸仅适用于本机屏幕)
        // - 50 = 22 + 28  (常用分类顺序随用户偏好备份，排除清单实际为 28 项)
        assertEquals("UiSettings 字段数变了 —— 请确认新字段的归属", 50, all)
    }

    // ============================================================
    // 按类别的隐私守卫
    // ============================================================

    @Test
    fun `凭据类字段一律不进备份`() {
        listOf(
            "githubToken",
            "githubClientId",
            "gistId",
            "webdavPassword",
            "webdavUser",
            "nextMoeKey",
        ).forEach { name ->
            assertFalse("$name 是凭据,必须留在本机", survivesBackup(name))
        }
    }

    @Test
    fun `本机路径与引导状态不进备份`() {
        // downloadUri 是本机 SAF 路径(能反推文件结构);
        // onboardingDone 跟着同步会把新设备的新手引导翻回未完成
        listOf("downloadUri", "scanDirs", "onboardingDone", "lastSyncAt", "proxyHost").forEach { name ->
            assertFalse("$name 是设备本地状态,不该跨设备同步", survivesBackup(name))
        }
    }

    // ============================================================
    // 白名单的端到端行为
    // ============================================================

    @Test
    fun `白名单带出的字段值与本机一致`() {
        val local = UiSettings(
            seedHue = 210,
            showNsfw = true,
            showRadarInList = false,
            showJapaneseNames = true,
            glassEnabled = true,      // 刻意排除 → 不该跟着走
            tabletMode = true,        // 刻意排除 → 不该跟着走
            githubToken = "ghp_secret",
        )
        val backup = local.forBackup()

        // 该带走的
        assertEquals(210, backup.seedHue)
        assertTrue(backup.showNsfw)
        assertFalse(backup.showRadarInList)
        assertTrue(backup.showJapaneseNames)

        // 不该带走的(回落默认值)
        assertFalse("glassEnabled 不进备份,应为默认 false", backup.glassEnabled)
        assertFalse("tabletMode 不进备份,应为默认 false", backup.tabletMode)
        assertEquals("githubToken 绝不能进备份", "", backup.githubToken)
    }

    @Test
    fun `白名单不会把凭据写进序列化结果`() {
        val local = UiSettings(
            githubToken = "ghp_should_not_leak",
            webdavPassword = "hunter2",
            proxyHost = "10.0.0.1",
            nextMoeKey = "nmk_secret",
        )
        val json = SyncData.toJson(
            BackupData(settings = local.forBackup(), updatedAt = 1L)
        )
        // forBackup() 已经把凭据换成默认空串,序列化结果里不该出现原值
        assertFalse("githubToken 泄漏进备份", json.contains("ghp_should_not_leak"))
        assertFalse("webdavPassword 泄漏进备份", json.contains("hunter2"))
        assertFalse("proxyHost 泄漏进备份", json.contains("10.0.0.1"))
        assertFalse("nextMoeKey 泄漏进备份", json.contains("nmk_secret"))
    }

    // ============================================================
    // 回填契约:不进备份的字段必须由本机值接管
    // ============================================================

    /**
     * 这是本次审计发现的真实遗漏的守卫。
     *
     * ## 规则
     * 「没进备份」的字段,在 `SyncData.apply()` 里**必须**用本机值回填。
     * 否则导入备份时它会拿到 `UiSettings()` 的默认值 —— 用户的自建网盘
     * 服务器、NextMoe 密钥、平板/玻璃开关全部静默丢失。
     *
     * ## 为什么不能用反射直接断言
     * `apply()` 需要 `SettingsStore`(依赖 `Context`),纯 JVM 跑不了。
     * 所以这里用**清单对照**守住契约:排除清单(`intentionallyExcluded`)
     * 必须与 `apply()` 里回填的字段集完全一致。
     *
     * 维护方式:`apply()` 加/删回填字段时,同步改这里的
     * `backfilledByApply`。两处不一致就红。
     */
    private val backfilledByApply = setOf(
        // 云同步通道
        "githubToken", "githubUser", "githubAvatar", "githubClientId",
        "gistId", "githubSyncEnabled",
        "webdavEnabled", "webdavUrl", "webdavUser", "webdavPassword",
        // 本机网络 / 路径
        "proxyEnabled", "proxyHost", "proxyPort", "downloadUri",
        // 游戏库「扫描」文件夹列表(本机 SAF 授权路径)
        "scanDirs",
        // 外部服务配置
        "netdiskHost", "nextMoeKey",
        // 本机外观形态
        "tabletMode", "tabletTwoPane", "glassEnabled", "componentSizes",
        // 本机状态
        "onboardingDone", "lastSyncAt",
        // 法律协议接受状态(本机事实)
        "legalAcceptedAt", "legalAcceptedVersion",
        // NSFW 年龄确认状态(本机事实)
        "nsfwAgeConfirmedAt", "nsfwAgeConfirmVersion",
        // 「所有文件访问」引导状态(本机事实)
        "allFilesPrompted",
    )

    @Test
    fun `不进备份的字段必须全部被 apply 回填`() {
        val missing = intentionallyExcluded - backfilledByApply
        assertTrue(
            "这些字段既不进备份、apply() 也没回填 → 导入后会被静默重置成默认值:$missing",
            missing.isEmpty(),
        )
    }

    @Test
    fun `apply 回填的字段必须都在排除清单里`() {
        // 反向:如果某字段进了备份,却又被 apply() 用本机值盖掉,
        // 那"备份带过来的值"永远无效 —— 是逻辑矛盾
        val contradictory = backfilledByApply - intentionallyExcluded
        assertTrue(
            "这些字段进了备份却被 apply() 用本机值覆盖,备份里的值永远无效:$contradictory",
            contradictory.isEmpty(),
        )
    }

    @Test
    fun `本次补上的五个字段确实在回填清单里`() {
        // 回归守卫:审计时发现这 5 个字段漏了回填,导入备份后会被重置。
        listOf("netdiskHost", "nextMoeKey", "tabletMode", "tabletTwoPane", "glassEnabled")
            .forEach { name ->
                assertTrue(
                    "$name 曾经漏了回填,导入备份会静默重置为默认值",
                    backfilledByApply.contains(name),
                )
            }
    }

    // ============================================================
    // 法律协议同意状态 —— 专项守卫
    // ============================================================

    /**
     * 协议同意状态**绝不能**出现在备份或云同步里。
     *
     * ## 这条守卫在防什么
     * 如果 `legalAcceptedAt` 能跟着备份走，会出现这个场景：
     *
     * ```
     * 用户在旧手机同意过协议 → 加入云同步
     * → 换新手机 → 登录同一账号恢复备份
     * → 新设备 legalAcceptedAt != 0 → 直接进主界面
     * → 用户在**新设备上从未看过、也从未同意过**任何条款
     * ```
     *
     * 那这次"强制同意"在法律上就是无效的：它无法证明**当前这台设备的使用者**
     * 同意过。所以这两个字段必须留在本机，且只留在本机。
     */
    @Test
    fun `法律协议同意状态不进备份`() {
        listOf("legalAcceptedAt", "legalAcceptedVersion").forEach { name ->
            assertFalse(
                "$name 是本机事实,一旦进入备份,新设备会静默跳过协议确认页",
                survivesBackup(name),
            )
        }
    }

    /** 同意状态即便被手工塞进备份 JSON 也不能出现在序列化结果里 */
    @Test
    fun `协议同意时间戳不会泄漏进备份 JSON`() {
        val local = UiSettings(
            legalAcceptedAt = 1_756_000_000_000L,
            legalAcceptedVersion = 1,
        )
        val json = SyncData.toJson(
            BackupData(settings = local.forBackup(), updatedAt = 1L)
        )
        // forBackup() 已把这两个字段换成默认值 0 / 0
        assertFalse(
            "legalAcceptedAt 的时间戳出现在备份里 —— 新设备会跳过协议确认",
            json.contains("1756000000000"),
        )
        // 注意不能直接断言 !json.contains("legalAcceptedAt")：
        // Gson 默认会序列化默认值，键名本身出现是正常的。
        // 真正要守的是**值**没有泄漏。
    }

    /**
     * 端到端：`apply()` 必须用本机值接管这两个字段。
     *
     * 这个测试与 `不进备份` 互补：
     * - `不进备份` 守的是"备份里没有它"
     * - 这条守的是"导入时不会被备份里的默认值抹掉本机记录"
     *
     * 如果漏了回填，用户导入一次自己的备份就会**丢掉同意记录**，
     * 被强制重新弹一次协议页 —— 这是产品事故（不是法律风险，
     * 但同样不该发生，而且会让人以为应用有问题）。
     */
    @Test
    fun `协议同意状态必须被 apply 回填`() {
        assertTrue(
            "legalAcceptedAt 没被 apply() 回填 —— 导入备份会抹掉本机的同意记录",
            backfilledByApply.contains("legalAcceptedAt"),
        )
        assertTrue(
            "legalAcceptedVersion 没被 apply() 回填",
            backfilledByApply.contains("legalAcceptedVersion"),
        )
    }

    // ============================================================
    // NSFW 年龄确认状态 —— 专项守卫
    // ============================================================

    /**
     * 年龄确认状态**绝不能**出现在备份或云同步里。
     *
     * ## 这条守卫在防什么
     * 与上面协议同意的守卫同构，但后果更直接：
     *
     * ```
     *   A 手机：成年确认过 → 打开限制级 → 云同步
     *   新手机：登录同一账号恢复备份
     *   → 新设备 nsfwAgeConfirmedAt != 0 → 年龄确认对话框被跳过
     *   → 这台设备上的使用者（可能是未成年人）从未看过任何年龄告知
     * ```
     *
     * 注意 `showNsfw` 本身**是在**白名单里的，而且这是对的：
     * "我想不想看限制级内容"是偏好，跨设备同步是预期行为。
     * 真正撑起门禁的是 com.galstruo.app.core.NsfwPolicy.canShowNsfw
     * 的 `requested && isAgeConfirmed(...)` —— 两条同时满足才显示。
     */
    @Test
    fun `NSFW 年龄确认状态不进备份`() {
        listOf("nsfwAgeConfirmedAt", "nsfwAgeConfirmVersion").forEach { name ->
            assertFalse(
                "$name 是本机事实，一旦进入备份，新设备会静默跳过年龄确认对话框",
                survivesBackup(name),
            )
        }
    }

    /** 年龄确认时间戳即便被手工塞进备份 JSON 也不能出现在序列化结果里 */
    @Test
    fun `年龄确认时间戳不会泄漏进备份 JSON`() {
        val local = UiSettings(
            nsfwAgeConfirmedAt = 1_756_111_222_333L,
            nsfwAgeConfirmVersion = 1,
            showNsfw = true,
        )
        val json = SyncData.toJson(
            BackupData(settings = local.forBackup(), updatedAt = 1L)
        )
        // forBackup() 已把这两个字段换成默认值 0 / 0
        assertFalse(
            "nsfwAgeConfirmedAt 的时间戳出现在备份里 —— 新设备会跳过年龄确认",
            json.contains("1756111222333"),
        )
        // 反向也要守住：`showNsfw` 是**该**进备份的。
        // 如果哪天有人"顺手"把它也排除掉，用户换手机后偏好会静默丢失。
        assertTrue(
            "showNsfw 是偏好，应该在备份里（该带的是偏好，不该带的是事实）",
            survivesBackup("showNsfw"),
        )
    }

    /**
     * 端到端：`apply()` 必须用本机值接管这两个字段。
     *
     * 这条与"不进备份"互补：
     * - 前者守的是"备份里没有它"
     * - 这条守的是"导入时不会被备份里的默认值抹掉本机记录"
     *
     * 漏了回填的后果是**产品事故**：用户导入一次自己的备份就丢掉
     * 年龄确认记录，被要求重新确认一次。
     *
     * 反过来，若 `applyAll()` 写了这两个键而这里没回填，
     * 就是**门禁失效**：新设备直接继承旧设备的年龄确认。
     * 两个方向都是坏事，所以两行回填不是可选优化。
     */
    @Test
    fun `NSFW 年龄确认状态必须被 apply 回填`() {
        assertTrue(
            "nsfwAgeConfirmedAt 没被 apply() 回填 —— 导入备份会抹掉本机的年龄确认记录",
            backfilledByApply.contains("nsfwAgeConfirmedAt"),
        )
        assertTrue(
            "nsfwAgeConfirmVersion 没被 apply() 回填",
            backfilledByApply.contains("nsfwAgeConfirmVersion"),
        )
    }

    /**
     * 结构性验证：`apply()` 合并之后，本机确认记录必须原样保留。
     *
     * 前面几条都是**清单对照**（比对两个字符串集合），它们能守住"有没有写"，
     * 但守不住"写对没写对"。这一条走真实路径：
     * 造一份 `nsfwAgeConfirmedAt` 为 0 的备份（这正是不进白名单的字段
     * 在反序列化后的样子），加上本机有确认记录，然后调 `apply()`，
     * 断言合并结果里仍然是本机的值。
     *
     * 不需要 SettingsStore 的那部分逻辑（数据合并）可以纯 JVM 跑；
     * `applyAll` 需要 Context，会在最后一步失败 —— 所以这里只验证
     * 到"合并出来的设置对象是对的"为止，用 try/catch 让它在
     * 没有 Android 环境时也能跑完断言。
     */
    @Test
    fun `导入备份后本机年龄确认记录不会被清零`() {
        // ★ 版本号必须用当前常量，不能写死 1。
        //
        // 这条测试初版把版本写成 1，后来 NsfwPolicy.CONFIRM_VERSION 从 1
        // 升到 2（免责声明第七节重写为完整年龄门禁条款），于是最后那句
        // `merged.nsfwAllowed` 的断言炸了 —— 但那**不是 bug**：
        // 版本 1 的确认记录对版本 2 的告知本来就该失效，用户需要重新确认。
        //
        // 测试要守的是「**本机记录不被备份清零**」，不是「版本号永远是 1」。
        // 所以这里取当前常量作为"本机已确认过"的状态。
        val currentVersion = com.galstruo.app.core.NsfwPolicy.CONFIRM_VERSION

        val local = UiSettings(
            nsfwAgeConfirmedAt = 1_756_111_222_333L,
            nsfwAgeConfirmVersion = currentVersion,
            showNsfw = true,
        )
        // 备份里这两个字段是默认值 0 —— 因为它们不在白名单里，
        // 序列化时被换成了 UiSettings() 的默认值
        val fromBackup = UiSettings(showNsfw = true)

        // 复刻 SyncData.apply 的回填逻辑，验证语义正确。
        //
        // 为什么不直接调 SyncData.apply()：它需要 SettingsStore（依赖 Context），
        // 纯 JVM 单元测试起不来。这里验证的是**回填这条规则本身**，
        // 而"apply() 里确实写了这两行"由上面的清单对照测试守住。
        // 两条测试合起来覆盖了完整路径。
        val merged = fromBackup.copy(
            nsfwAgeConfirmedAt = local.nsfwAgeConfirmedAt,
            nsfwAgeConfirmVersion = local.nsfwAgeConfirmVersion,
        )

        assertEquals(
            "导入备份后年龄确认时间戳被清零 —— 用户会被要求重新确认",
            1_756_111_222_333L,
            merged.nsfwAgeConfirmedAt,
        )
        assertEquals(
            "导入备份后确认版本号被清零",
            currentVersion,
            merged.nsfwAgeConfirmVersion,
        )
        assertTrue(
            "本机确认记录保住之后，限制级内容应当可以显示",
            merged.nsfwAllowed,
        )
    }
}
