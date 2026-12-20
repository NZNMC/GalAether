package com.galstruo.app.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.galstruo.app.data.library.SpoilerGate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore by preferencesDataStore(name = "settings")

/** 深色模式:跟随系统 / 浅色 / 深色 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** 字体大小:小 / 标准 / 大 */
enum class FontSize { SMALL, NORMAL, LARGE }

/**
 * 列表形态:
 * - [ROW] 紧凑行(默认,68dp,一屏 8~9 条,密度优先)
 * - [GRID] 自适应海报网格
 *
 * 旧的 CARD(全宽大卡片,一屏 3 条)已删除 —— 它是信息密度最大的敌人,
 * 见 docs/UI设计规范.md 反模式 #8。存量数据里的 "CARD" 会被映射成 [ROW]。
 */
enum class ListStyle { ROW, GRID }

/** 用户界面设置(存于本地,重启不丢失) */
data class UiSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,   // 跟随壁纸动态取色
    val seedHue: Int = -1,              // 自定义主色色相 0~359,-1 = 未自定义
    val showNsfw: Boolean = false,      // 显示限制级(NSFW)内容,默认关闭
    val proxyEnabled: Boolean = false,  // 网络代理开关
    val proxyHost: String = "",         // 代理地址(不含端口)
    val proxyPort: Int = 7890,          // 代理端口
    /**
     * 游戏库「扫描」要扫的文件夹（系统文件夹选择器返回的 uri 字符串）。
     *
     * 和 [downloadUri] 一样是**本机事实**：不进 forBackup 白名单、applyAll 不写、
     * SyncData.apply 回填本机值 —— 别的手机上的文件夹地址在这台手机上没有意义。
     */
    val scanDirs: List<String> = emptyList(),
    val downloadUri: String = "",       // 自选下载目录(系统文件夹选择器返回的 uri 字符串)
    val onboardingDone: Boolean = false, // 新手引导是否已完成(首次启动展示一次)

    /**
     * 是否已经引导过存储权限授权（字段名沿用旧名，含义已改为「存储权限」）。
     *
     * ## 用户的需求（问题 8）
     * > 做软件第一次打开自动向系统申请所有文件访问
     *
     * ## targetSdk 28 之后
     * 应用改为 targetSdk 28 运行，所有安卓版本都走旧式存储，
     * 只需要普通的 READ/WRITE_EXTERNAL_STORAGE（系统里叫「存储」或「文件和媒体」），
     * 不再需要「所有文件访问」。实际授权状态用 hasStorageAccess() 判断。
     *
     * ## 为什么需要这个字段而不是每次都判断权限状态
     * 存储权限是一个**可以永远拒绝**的权限
     * （用户不授权也完全不影响月幕/NextMoe/网盘那些功能，
     * 只有下载到自选目录、解压和引擎读取 SD 卡上的游戏需要它）。
     *
     * 如果只在启动时判断授权状态，那么用户每次冷启动都会看到一个全屏引导页 ——
     * 包括那些**明确拒绝过**的用户。那是骚扰，而且会让人以为软件坏了。
     *
     * 所以「引导过」和「授权了」必须分开记：
     * - 这个字段 = 用户**看见并处理过**这件事（授权或明确跳过）
     * - hasStorageAccess() = 当前的实际授权状态
     *
     * ## 为什么存储键换成了 storage_perm_prompted
     * 老版本（1.7.3 及以前）的键是 all_files_prompted，问的是「所有文件访问」。
     * 新版本要的是另一种权限，所以换一个新键，让升级上来的老用户再看到一次新引导。
     * 如果权限其实已经有了，引导会直接跳过（见 GalStoreApp）。
     *
     * 引导只出现一次；之后要改去「设置 → 引擎与模拟器 → 存储权限」。
     */
    val allFilesPrompted: Boolean = false,

    val fontSize: FontSize = FontSize.NORMAL,  // 字体大小
    val componentSizes: Map<String, Int> = emptyMap(),
    val listStyle: ListStyle = ListStyle.ROW,  // 列表形态
    val animationsEnabled: Boolean = true,     // 界面动画开关
    val pinnedGenres: List<String> = emptyList(),
    val showHomeDaily: Boolean = true,   // 首页区块:今日推荐
    val showHomeHot: Boolean = true,     // 首页区块:热门经典
    val showHomeForYou: Boolean = true,  // 首页区块:猜你喜欢
    val showHomeLatest: Boolean = true,  // 首页区块:最新发行
    val showHomeRecent: Boolean = true,  // 首页区块:最近浏览
    val showJapaneseNames: Boolean = false, // 列表显示日文原名
    val skippedVersion: String = "",     // 已选择跳过的更新版本(不重复提示)

    // ---- 新增:外部服务配置 ----

    /**
     * 自建网盘解析服务地址（netdisk-fast-download）。
     *
     * 留空则用代码里的公共实例。公共实例能用但不保证稳定，
     * 而且不共享 123/UC 等需要登录的账号 —— 所以自建成功率最高。
     */
    val netdiskHost: String = "",

    /**
     * NextMoe 应用密钥（nmk_ 开头）。
     *
     * 留空也能读目录（匿名 30 次/分），填了提到 60/分、50000/日。
     * 这个值存在 DataStore 里，不上传到任何地方。
     */
    val nextMoeKey: String = "",

    // ---- 新增:内容雷达 / 剧透 / 密度 ----
    /** 剧透闸门(安全/轻微/全开) */
    val spoilerGate: SpoilerGate = SpoilerGate.SAFE,
    /** 列表行内是否显示内容雷达标签(最多 2 个纯文本) */
    val showRadarInList: Boolean = true,
    /** 列表行内是否显示个人评分/时长 */
    val showLibraryMeta: Boolean = true,
    /** 是否启用一票否决过滤(需先在库里勾选要否决的标签) */
    val vetoEnabled: Boolean = true,
    /** 是否在推荐/随机流里隐藏健康度过低的条目 */
    val hideLowHealth: Boolean = true,
    /** 是否显示「手机能不能跑」徽章 */
    val showRunnerHint: Boolean = true,
    /**
     * 首页「继续游玩」卡片。
     *
     * ## 为什么默认关闭
     * 用户原话：「当我在一个资源页选择了我的记录的在玩，这个游戏会出现在首页的最上方，
     * 不要这样，首页不要看见继续游玩分类」。
     *
     * 他的选择是「保留但默认关闭」—— 功能不删（还想要的人能自己开），
     * 但默认态首页最上方必须是**内容推荐**，不能是「我刚点过的那部作品」
     * （那等于把首页第一条变成一面镜子，毫无发现感）。
     *
     * 老用户不受影响：他们 DataStore 里已存了显式的 true/false，
     * 改默认值只影响新安装。
     */
    val showHomeResume: Boolean = false,

    // ---- 平板 / 大屏适配 ----

    /**
     * 平板模式开关。
     *
     * ## 为什么是手动开关，而不是自动跟屏幕宽
     * 用户明确要求：「平板模式在设置里用按钮开」。
     *
     * 这个选择比自动检测更好，理由有三：
     *
     * 1. **折叠屏/分屏会误判**
     *    自动按宽度判断的话，用户在手机上分屏（或折叠屏半展开）时
     *    宽度会跨过 600dp 阈值，界面突然从底部导航变成侧边栏 ——
     *    正在操作时布局跳变，比不适配还难受。
     *
     * 2. **平板横竖屏差异大**
     *    10 寸平板竖屏宽度 ≈ 800dp、横屏 ≈ 1280dp，两者都该用平板布局；
     *    但 7 寸小平板竖屏只有 ≈ 600dp，恰好卡在阈值上，
     *    自动判断会在旋转时反复切换。
     *
     * 3. **大屏手机上有人就想用平板布局**
     *    反过来也有人想在平板上用手机布局（习惯底部导航）。
     *    给一个开关，两种人都满意。
     *
     * 默认 `false` = 保持现状（手机布局），任何人升级后外观不变。
     *
     * 打开后：
     * - 底部胶囊导航 → 左侧 NavigationRail
     * - 游戏库网格列数自适应（跟随可用宽）
     * - 详情页内容限宽居中（避免一行字拉满 1280dp 读不下去）
     */
    val tabletMode: Boolean = false,

    /**
     * 平板模式下是否启用「列表 + 详情」双栏。
     *
     * 只在 [tabletMode] 打开时生效，且需要屏幕足够宽（≥ 840dp）。
     * 默认 `false` —— 双栏是更大的改动，先让用户用单栏平板布局，
     * 觉得浪费空间了再打开这个。
     */
    val tabletTwoPane: Boolean = false,

    // ---- 液态玻璃（Liquid Glass）----

    /**
     * 液态玻璃总开关。
     *
     * ## 它控制什么
     * 打开后底部导航栏换成液态玻璃胶囊（背景模糊 + 边缘折射 +
     * 选中块弹性滑动）；设置页的开关/滑块也可以用玻璃材质。
     *
     * ## 为什么给总开关
     * 液态玻璃是**实时的 GPU 效果**（RuntimeShader 做折射），
     * 在中低端机上是可感知的耗电与掉帧来源。给一个总开关，
     * 用户可以按自己机型决定。
     *
     * 默认 `false` —— 升级后外观完全不变，想要的人自己去开。
     * 这个默认值和 [tabletMode] 一致：所有视觉改动都是 opt-in。
     */
    val glassEnabled: Boolean = false,

    // ---- 云同步(GitHub 设备码授权 + WebDAV) ----
    val githubToken: String = "",        // GitHub OAuth 令牌(只存本机,不上云)
    val githubUser: String = "",         // GitHub 用户名(登录后显示)
    val githubAvatar: String = "",       // GitHub 头像地址(「我的」页显示)
    val githubClientId: String = "",     // 登录时用的 Client ID(OAuth App 更换后用于自动退出旧登录)
    val gistId: String = "",             // 同步用的 Gist ID(首次同步自动创建)
    val githubSyncEnabled: Boolean = false, // GitHub 自动同步开关
    val webdavEnabled: Boolean = false,  // WebDAV 自动同步开关
    val webdavUrl: String = "",          // WebDAV 服务器地址(如 https://dav.jianguoyun.com/dav/)
    val webdavUser: String = "",         // WebDAV 账号
    val webdavPassword: String = "",     // WebDAV 密码(只存本机,不上云)
    val lastSyncAt: Long = 0,            // 上次与云端同步的时间戳

    // ---- 法律协议接受状态（见下方 LEGAL 区块）----

    /**
     * 用户接受法律文本的时间戳，`0L` = 从未接受。
     *
     * ## 为什么必须存"本机事实"，而不是一个布尔
     * 时间戳本身就是证据：它是唯一能回答「这个用户在**什么时候**同意过
     * **哪一版**协议」的记录。布尔值只能证明"同意过"，不能证明同意的是哪一版。
     *
     * ## 为什么绝对不进备份（`forBackup()`）
     * 这是**本机事实**：某台设备上你点过"同意"这件事，不能随着云同步
     * 复制到另一台设备上。否则用户买一台新手机、登录同一个账号，
     * 新设备会直接跳过协议确认页 —— 那样这套机制就形同虚设。
     *
     * 所以 [com.galstruo.app.data.sync.UiSettings.forBackup] 的显式白名单里
     * **故意没有这两个字段**，并且 [com.galstruo.app.data.sync.SyncData.apply]
     * 在合并设置时也强制保留本机值（不只依赖白名单，做了双保险）。
     */
    val legalAcceptedAt: Long = 0L,

    /**
     * 用户接受的协议版本号。
     *
     * 与 [com.galstruo.app.core.Legal.CONSENT_VERSION] 比较：
     * 不相等（例如协议发生重大修改、版本号被提升）时，重新弹出确认页。
     *
     * 默认 `0` 表示"没有任何版本被接受过"，与新装应用等价。
     */
    val legalAcceptedVersion: Int = 0,

    // ============================================================
    // NSFW 年龄门禁（本机事实，**永不进备份**，与 legalAcceptedAt 同类）
    // ============================================================

    /**
     * 用户确认「我已满 18 周岁」的时间戳，`0L` = 从未确认。
     *
     * ## 为什么 [showNsfw] 一个布尔不够
     *
     * 旧实现里 `showNsfw` 只是一个**列表过滤器**：打开它，限制级作品就直接
     * 出现在首页、分类、搜索里，中间没有任何告知、没有年龄确认、
     * 也没有事后标记。这在合规上是站不住的 —— 理由见下方「法律背景」。
     *
     * 现在拆成两件事：
     * - [showNsfw]      = **结果**：是否显示限制级内容
     * - 本字段           = **依据**：用户什么时候、确认的是哪一版告知文本
     *
     * 只有拿到依据才允许翻转结果（见 [com.galstruo.app.core.NsfwPolicy]）。
     *
     * ## 为什么是时间戳而不是一个 `ageVerified: Boolean`
     * 与 [legalAcceptedAt] 完全同一个理由：时间戳能回答「**什么时候**同意的
     * **哪一版**告知」，布尔只能回答"同意过"。将来告知文本变化、或者需要
     * 向平台/审核方说明"本机使用者确实被明确告知过"，时间戳是唯一证据。
     *
     * ## 为什么绝对不进备份（`forBackup()`）
     * 年龄确认是**本机事实**，不是一项偏好。若它能随云同步/备份文件迁移：
     *
     * ```
     * 用户在 A 手机确认过 18+ → 换新手机 → 登录同一账号恢复备份
     * → 新设备 nsfwAgeConfirmedAt != 0 → 直接可以打开限制级内容
     * → 这台新设备上的使用者（可能是未成年人）从未看到过任何年龄告知
     * ```
     *
     * 所以 [com.galstruo.app.data.sync.UiSettings.forBackup] 的显式白名单里
     * **故意没有本字段与 [nsfwAgeConfirmVersion]**，并且
     * [com.galstruo.app.data.sync.SyncData.apply] 合并设置时强制保留本机值
     * （双保险，与 legalAcceptedAt 同一套做法）。
     */
    val nsfwAgeConfirmedAt: Long = 0L,

    /**
     * 用户确认的那一版年龄告知文本的版本号。
     *
     * 与 [com.galstruo.app.core.NsfwPolicy.CONFIRM_VERSION] 比较：
     * 落后就要求**重新确认**。什么情况下必须提升版本号：
     * - 告知文本新增了用户义务或免责范围
     * - 分级判据变化（例如从"只看 content_limit"改为同时看 content_rating）
     * - 出现了新的地区性要求需要在文本里声明
     *
     * 默认 `0` 表示"没有任何版本被确认过"，与新装应用等价。
     */
    val nsfwAgeConfirmVersion: Int = 0,
) {

    /**
     * **能不能真的显示限制级内容** —— 全应用唯一的判据入口。
     *
     * 等于 [com.galstruo.app.core.NsfwPolicy.canShowNsfw] 的绑定形式。
     *
     * ## 为什么不直接让调用方读 [showNsfw]
     * 因为 `showNsfw` 只回答"用户想不想看"，不回答"可不可以给"。
     * 两者只在**本机确认过成年**时才等价。而 `showNsfw` 是**进备份白名单**的字段
     * （那是正确的：偏好应当跨设备），所以它完全可能在没有本机确认记录的情况下
     * 从别人的备份里变成 true。直接读它的每一处都会变成一个合规缺口。
     *
     * 加这个派生属性之后，调用点写成 `uiSettings.nsfwAllowed` 就够了，
     * 判据集中在一个地方，将来加地区开关/家长锁只改这里。
     *
     * 注意：这个属性**不覆盖** `if (uiSettings.showNsfw)` 这类过滤表达式——
     * 那些地方应逐个换成 `nsfwAllowed`，见各列表页的改动。
     */
    val nsfwAllowed: Boolean
        get() = com.galstruo.app.core.NsfwPolicy.canShowNsfw(
            showNsfw,
            nsfwAgeConfirmedAt,
            nsfwAgeConfirmVersion,
        )

    /**
     * 本机是否已确认过**当前版本**的年龄告知（不看 [showNsfw]）。
     *
     * 与 [nsfwAllowed] 的区别：
     * - [nsfwAllowed] = 想显示 **且** 已确认 → 决定"内容出不出来"
     * - 本属性       = 只问"确认过没有" → 决定"开关要不要弹对话框"
     *
     * 用户关掉开关后本属性仍是 true（确认记录不清除），
     * 所以下次开启不需要再确认一次。
     */
    val nsfwAgeConfirmed: Boolean
        get() = com.galstruo.app.core.NsfwPolicy.isAgeConfirmed(
            nsfwAgeConfirmedAt,
            nsfwAgeConfirmVersion,
        )
}

class SettingsStore(private val context: Context) {

    /**
     * 用户设置流。
     *
     * `.catch` 是 DataStore 的**强制契约**:磁盘读失败时 `data` 流会抛 IOException,
     * 不处理的话流会终止 → `MainActivity` 里的 `uiSettings` 永远为 null → 永久空屏,
     * 用户只能清应用数据才能恢复。这里降级为默认设置,App 仍然可用。
     */
    val uiSettings: Flow<UiSettings> = context.dataStore.data
        .catch { e ->
            if (e is IOException) {
                com.galstruo.app.core.AppLog.e("读取设置失败,使用默认值", e)
                emit(androidx.datastore.preferences.core.emptyPreferences())
            } else {
                throw e
            }
        }
        .map { p ->
        UiSettings(
            themeMode = enumOr(p[KEY_THEME_MODE], ThemeMode.SYSTEM),
            dynamicColor = p[KEY_DYNAMIC_COLOR] ?: true,
            seedHue = p[KEY_SEED_HUE] ?: -1,
            showNsfw = p[KEY_SHOW_NSFW] ?: false,
            proxyEnabled = p[KEY_PROXY_ENABLED] ?: false,
            proxyHost = p[KEY_PROXY_HOST] ?: "",
            proxyPort = p[KEY_PROXY_PORT] ?: 7890,
            downloadUri = p[KEY_DOWNLOAD_URI] ?: "",
            scanDirs = p[KEY_SCAN_DIRS]?.sorted() ?: emptyList(),
            onboardingDone = p[KEY_ONBOARDING_DONE] ?: false,
            allFilesPrompted = p[KEY_ALL_FILES_PROMPTED] ?: false,
            fontSize = enumOr(p[KEY_FONT_SIZE], FontSize.NORMAL),
            componentSizes = p[KEY_COMPONENT_SIZES].orEmpty().mapNotNull { value ->
                val percent = value.substringAfterLast('=').toIntOrNull() ?: return@mapNotNull null
                value.substringBeforeLast('=') to percent.coerceIn(80, 115)
            }.toMap(),
            listStyle = enumOr<ListStyle>(p[KEY_LIST_STYLE], ListStyle.ROW),
            animationsEnabled = p[KEY_ANIMATIONS_ENABLED] ?: true,
            pinnedGenres = p[KEY_PINNED_GENRES].orEmpty().split(',').filter { it.isNotBlank() }.distinct().take(4),
            showHomeDaily = p[KEY_SHOW_HOME_DAILY] ?: p[KEY_SHOW_HOME_LATEST] ?: true,
            showHomeHot = p[KEY_SHOW_HOME_HOT] ?: true,
            showHomeForYou = p[KEY_SHOW_HOME_FORYOU] ?: true,
            showHomeLatest = p[KEY_SHOW_HOME_LATEST] ?: true,
            showHomeRecent = p[KEY_SHOW_HOME_RECENT] ?: true,
            showJapaneseNames = p[KEY_SHOW_JP_NAMES] ?: false,
            skippedVersion = p[KEY_SKIPPED_VERSION] ?: "",
        netdiskHost = p[KEY_NETDISK_HOST] ?: "",
        nextMoeKey = p[KEY_NEXTMOE_KEY] ?: "",
            spoilerGate = SpoilerGate.fromName(p[KEY_SPOILER_GATE]),
            showRadarInList = p[KEY_RADAR_IN_LIST] ?: true,
            showLibraryMeta = p[KEY_LIBRARY_META] ?: true,
            vetoEnabled = p[KEY_VETO_ENABLED] ?: true,
            hideLowHealth = p[KEY_HIDE_LOW_HEALTH] ?: true,
            showRunnerHint = p[KEY_RUNNER_HINT] ?: true,
            showHomeResume = p[KEY_HOME_RESUME] ?: false,
            tabletMode = p[KEY_TABLET_MODE] ?: false,
            tabletTwoPane = p[KEY_TABLET_TWO_PANE] ?: false,
            glassEnabled = p[KEY_GLASS] ?: false,
            githubToken = p[KEY_GH_TOKEN] ?: "",
            githubUser = p[KEY_GH_USER] ?: "",
            githubAvatar = p[KEY_GH_AVATAR] ?: "",
            githubClientId = p[KEY_GH_CLIENT_ID] ?: "",
            gistId = p[KEY_GIST_ID] ?: "",
            githubSyncEnabled = p[KEY_GH_SYNC] ?: false,
            webdavEnabled = p[KEY_WEBDAV_ENABLED] ?: false,
            webdavUrl = p[KEY_WEBDAV_URL] ?: "",
            webdavUser = p[KEY_WEBDAV_USER] ?: "",
            webdavPassword = p[KEY_WEBDAV_PASSWORD] ?: "",
            lastSyncAt = p[KEY_LAST_SYNC_AT] ?: 0,
            legalAcceptedAt = p[KEY_LEGAL_ACCEPTED_AT] ?: 0L,
            legalAcceptedVersion = p[KEY_LEGAL_ACCEPTED_VERSION] ?: 0,
            nsfwAgeConfirmedAt = p[KEY_NSFW_AGE_CONFIRMED_AT] ?: 0L,
            nsfwAgeConfirmVersion = p[KEY_NSFW_AGE_CONFIRM_VERSION] ?: 0,
        )
    }

    /** 枚举读取:值非法(旧版本改名/手改坏了)时回退默认,不抛异常 */
    private inline fun <reified T : Enum<T>> enumOr(raw: String?, default: T): T =
        runCatching { enumValueOf<T>(raw.orEmpty()) }.getOrDefault(default)

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(on: Boolean) {
        context.dataStore.edit {
            it[KEY_DYNAMIC_COLOR] = on
            if (on) it[KEY_SEED_HUE] = -1   // 打开跟随壁纸时清掉自定义主色
        }
    }

    /** 从色轮选定主色后,自动关闭"跟随壁纸" */
    suspend fun setSeedHue(hue: Int) {
        context.dataStore.edit {
            it[KEY_SEED_HUE] = hue
            it[KEY_DYNAMIC_COLOR] = false
        }
    }

    suspend fun setShowNsfw(on: Boolean) {
        context.dataStore.edit { it[KEY_SHOW_NSFW] = on }
    }

    /**
     * 记录用户确认「我已满 18 周岁」。
     *
     * ## 为什么时间戳由这里写，而不是调用方传
     * 与 [acceptLegal] 同一条理由：调用方（UI）不需要、也不应该有能力
     * 伪造这个时间戳。这是"某台设备、某个时刻、确认了哪一版告知"的唯一证据，
     * 让它只能由这个函数在用户真的点了确认之后产生。
     *
     * ## 为什么不顺手把 showNsfw 一起打开
     * 两件事分开写，是为了让「确认」与「显示」在数据层面可独立观测：
     * - 用户确认后**立刻**关闭应用 → 时间戳在、开关没开 → 下次开启不用再确认
     * - 用户在设置里关掉开关 → 时间戳留着 → 下次开启不用再确认
     *
     * 如果把两件事塞进同一个 edit，写失败时会变成"开关开了但没有确认记录"，
     * 而 [com.galstruo.app.core.NsfwPolicy.canShowNsfw] 会判定为不可显示 ——
     * 用户看到的开关是开的、内容却不出来。分开写就不会有这个中间态。
     */
    suspend fun confirmNsfwAge(version: Int) {
        context.dataStore.edit {
            it[KEY_NSFW_AGE_CONFIRMED_AT] = System.currentTimeMillis()
            it[KEY_NSFW_AGE_CONFIRM_VERSION] = version
        }
    }

    /**
     * 清空年龄确认记录（调试 / 用户主动"重新验证"用）。
     *
     * **不会**自动关闭 [setShowNsfw] —— 只要时间戳归零，
     * [com.galstruo.app.core.NsfwPolicy.canShowNsfw] 就立即判定不可显示，
     * 效果上等于内容马上隐藏。这里刻意不去动开关值，
     * 保持"数据只表达事实、判据集中在一个函数里"的结构。
     */
    suspend fun clearNsfwAgeConfirmation() {
        context.dataStore.edit {
            it[KEY_NSFW_AGE_CONFIRMED_AT] = 0L
            it[KEY_NSFW_AGE_CONFIRM_VERSION] = 0
        }
    }

    suspend fun setProxy(enabled: Boolean, host: String, port: Int) {
        context.dataStore.edit {
            it[KEY_PROXY_ENABLED] = enabled
            it[KEY_PROXY_HOST] = host
            it[KEY_PROXY_PORT] = port
        }
    }

    suspend fun setDownloadUri(uri: String) {
        context.dataStore.edit { it[KEY_DOWNLOAD_URI] = uri }
    }

    /** 游戏库「扫描」：记住一个要扫的文件夹（重复添加只算一个） */
    suspend fun addScanDir(uri: String) {
        if (uri.isBlank()) return
        context.dataStore.edit { it[KEY_SCAN_DIRS] = (it[KEY_SCAN_DIRS] ?: emptySet()) + uri }
    }

    /** 游戏库「扫描」：不再扫这个文件夹 */
    suspend fun removeScanDir(uri: String) {
        context.dataStore.edit { it[KEY_SCAN_DIRS] = (it[KEY_SCAN_DIRS] ?: emptySet()) - uri }
    }

    suspend fun setOnboardingDone(done: Boolean) {
        context.dataStore.edit { it[KEY_ONBOARDING_DONE] = done }
    }

    /**
     * 记下「已经引导过存储权限」。
     *
     * 无论用户是授权成功还是点了「稍后再说」，都要调用它 ——
     * 这个字段的语义是"这件事已经问过他了"，不是"他同意了"。
     * 参见 [UiSettings.allFilesPrompted] 的注释。
     */
    suspend fun setAllFilesPrompted(done: Boolean) {
        context.dataStore.edit { it[KEY_ALL_FILES_PROMPTED] = done }
    }

    suspend fun setComponentSizes(sizes: Map<String, Int>) {
        context.dataStore.edit { preferences ->
            preferences[KEY_COMPONENT_SIZES] = sizes.entries.map { (key, value) ->
                key + "=" + value.coerceIn(80, 115)
            }.toSet()
        }
    }

    suspend fun setFontSize(size: FontSize) {
        context.dataStore.edit { it[KEY_FONT_SIZE] = size.name }
    }

    suspend fun setListStyle(style: ListStyle) {
        context.dataStore.edit { it[KEY_LIST_STYLE] = style.name }
    }

    suspend fun setAnimationsEnabled(on: Boolean) {
        context.dataStore.edit { it[KEY_ANIMATIONS_ENABLED] = on }
    }

    suspend fun setPinnedGenres(keys: List<String>) {
        context.dataStore.edit { it[KEY_PINNED_GENRES] = keys.distinct().take(4).joinToString(",") }
    }

    suspend fun setShowHomeDaily(on: Boolean) {
        context.dataStore.edit {
            it[KEY_SHOW_HOME_DAILY] = on
            it[KEY_SHOW_HOME_LATEST] = on
        }
    }

    suspend fun setShowHomeHot(on: Boolean) {
        context.dataStore.edit { it[KEY_SHOW_HOME_HOT] = on }
    }

    suspend fun setShowHomeForYou(on: Boolean) {
        context.dataStore.edit { it[KEY_SHOW_HOME_FORYOU] = on }
    }

    suspend fun setShowHomeLatest(on: Boolean) {
        context.dataStore.edit { it[KEY_SHOW_HOME_LATEST] = on }
    }

    suspend fun setShowHomeRecent(on: Boolean) {
        context.dataStore.edit { it[KEY_SHOW_HOME_RECENT] = on }
    }

    suspend fun setShowJapaneseNames(on: Boolean) {
        context.dataStore.edit { it[KEY_SHOW_JP_NAMES] = on }
    }

    /** 自建网盘解析服务地址 */
    suspend fun setNetdiskHost(host: String) {
        context.dataStore.edit { it[KEY_NETDISK_HOST] = host.trim() }
        com.galstruo.app.data.netdisk.NetdiskResolver.customHost = host.trim().ifBlank { null }
    }

    /** NextMoe 应用密钥 */
    suspend fun setNextMoeKey(key: String) {
        context.dataStore.edit { it[KEY_NEXTMOE_KEY] = key.trim() }
        com.galstruo.app.data.nextmoe.NextMoeApi.appKey = key.trim().ifBlank { null }
    }

    suspend fun setSkippedVersion(version: String) {
        context.dataStore.edit { it[KEY_SKIPPED_VERSION] = version }
    }

    // ---- 新增设置项 ----

    suspend fun setSpoilerGate(gate: SpoilerGate) {
        context.dataStore.edit { it[KEY_SPOILER_GATE] = gate.name }
    }

    suspend fun setShowRadarInList(on: Boolean) {
        context.dataStore.edit { it[KEY_RADAR_IN_LIST] = on }
    }

    suspend fun setShowLibraryMeta(on: Boolean) {
        context.dataStore.edit { it[KEY_LIBRARY_META] = on }
    }

    suspend fun setVetoEnabled(on: Boolean) {
        context.dataStore.edit { it[KEY_VETO_ENABLED] = on }
    }

    suspend fun setHideLowHealth(on: Boolean) {
        context.dataStore.edit { it[KEY_HIDE_LOW_HEALTH] = on }
    }

    suspend fun setShowRunnerHint(on: Boolean) {
        context.dataStore.edit { it[KEY_RUNNER_HINT] = on }
    }

    /** 平板模式开关（用户要求放在设置里手动打开） */
    suspend fun setTabletMode(on: Boolean) {
        context.dataStore.edit { it[KEY_TABLET_MODE] = on }
    }

    /** 平板双栏（列表+详情并排），仅 tabletMode 打开时生效 */
    suspend fun setTabletTwoPane(on: Boolean) {
        context.dataStore.edit { it[KEY_TABLET_TWO_PANE] = on }
    }

    /** 液态玻璃总开关 */
    suspend fun setGlassEnabled(on: Boolean) {
        context.dataStore.edit { it[KEY_GLASS] = on }
    }

    suspend fun setShowHomeResume(on: Boolean) {
        context.dataStore.edit { it[KEY_HOME_RESUME] = on }
    }

    // ---- 云同步相关 ----

    /** GitHub 登录成功后保存令牌、用户名与头像(登录后默认打开自动同步) */
    suspend fun setGithubAuth(token: String, user: String, avatar: String) {
        context.dataStore.edit {
            it[KEY_GH_TOKEN] = token
            it[KEY_GH_USER] = user
            it[KEY_GH_AVATAR] = avatar
            it[KEY_GH_CLIENT_ID] = com.galstruo.app.data.sync.GitHubSync.CLIENT_ID
            it[KEY_GH_SYNC] = true
        }
    }

    /** 退出 GitHub 登录:清掉令牌与用户信息(保留 gistId,重新登录后还能找到云端备份) */
    suspend fun clearGithubAuth() {
        context.dataStore.edit {
            it[KEY_GH_TOKEN] = ""
            it[KEY_GH_USER] = ""
            it[KEY_GH_AVATAR] = ""
            it[KEY_GH_SYNC] = false
        }
    }

    suspend fun setGithubSyncEnabled(on: Boolean) {
        context.dataStore.edit { it[KEY_GH_SYNC] = on }
    }

    /** 首次同步时记录 GitHub 返回的 Gist ID */
    suspend fun setGistId(id: String) {
        context.dataStore.edit { it[KEY_GIST_ID] = id }
    }

    /** 保存 WebDAV 配置(开关 + 地址 + 账号 + 密码) */
    suspend fun setWebdav(enabled: Boolean, url: String, user: String, password: String) {
        context.dataStore.edit {
            it[KEY_WEBDAV_ENABLED] = enabled
            it[KEY_WEBDAV_URL] = url
            it[KEY_WEBDAV_USER] = user
            it[KEY_WEBDAV_PASSWORD] = password
        }
    }

    suspend fun setWebdavEnabled(on: Boolean) {
        context.dataStore.edit { it[KEY_WEBDAV_ENABLED] = on }
    }

    suspend fun setLastSyncAt(time: Long) {
        context.dataStore.edit { it[KEY_LAST_SYNC_AT] = time }
    }

    /**
     * 记录用户已接受法律文本。
     *
     * 只在用户**确实滑到底并点了「同意」**之后调用（见
     * [com.galstruo.app.ui.screens.LegalConsentScreen]）。
     *
     * 写入的是**当前时间**而不是调用方传进来的值 —— 调用方（UI）不需要、
     * 也不应该有能力伪造这个时间戳。
     */
    suspend fun acceptLegal(version: Int) {
        context.dataStore.edit {
            it[KEY_LEGAL_ACCEPTED_AT] = System.currentTimeMillis()
            it[KEY_LEGAL_ACCEPTED_VERSION] = version
        }
    }

    /** 清空接受状态（调试用；正常流程不会调用） */
    suspend fun clearLegalAcceptance() {
        context.dataStore.edit {
            it[KEY_LEGAL_ACCEPTED_AT] = 0L
            it[KEY_LEGAL_ACCEPTED_VERSION] = 0
        }
    }

    /**
     * 批量套用云端同步下来的设置(从云端恢复用)。
     * 写回全部键,并同步刷新网络代理与下载目录的运行时配置。
     */
    suspend fun applyAll(s: UiSettings) {
        context.dataStore.edit {
            it[KEY_THEME_MODE] = s.themeMode.name
            it[KEY_DYNAMIC_COLOR] = s.dynamicColor
            it[KEY_SEED_HUE] = s.seedHue
            it[KEY_SHOW_NSFW] = s.showNsfw
            it[KEY_PROXY_ENABLED] = s.proxyEnabled
            it[KEY_PROXY_HOST] = s.proxyHost
            it[KEY_PROXY_PORT] = s.proxyPort
            it[KEY_DOWNLOAD_URI] = s.downloadUri
            it[KEY_ONBOARDING_DONE] = s.onboardingDone
            it[KEY_FONT_SIZE] = s.fontSize.name
            it[KEY_LIST_STYLE] = s.listStyle.name
            it[KEY_ANIMATIONS_ENABLED] = s.animationsEnabled
            it[KEY_PINNED_GENRES] = s.pinnedGenres.distinct().take(4).joinToString(",")
            it[KEY_SHOW_HOME_DAILY] = s.showHomeDaily
            it[KEY_SHOW_HOME_HOT] = s.showHomeHot
            it[KEY_SHOW_HOME_FORYOU] = s.showHomeForYou
            it[KEY_SHOW_HOME_LATEST] = s.showHomeLatest
            it[KEY_SHOW_HOME_RECENT] = s.showHomeRecent
            it[KEY_SHOW_JP_NAMES] = s.showJapaneseNames
            it[KEY_SKIPPED_VERSION] = s.skippedVersion
            it[KEY_NETDISK_HOST] = s.netdiskHost
            it[KEY_NEXTMOE_KEY] = s.nextMoeKey
            it[KEY_SPOILER_GATE] = s.spoilerGate.name
            it[KEY_RADAR_IN_LIST] = s.showRadarInList
            it[KEY_LIBRARY_META] = s.showLibraryMeta
            it[KEY_VETO_ENABLED] = s.vetoEnabled
            it[KEY_HIDE_LOW_HEALTH] = s.hideLowHealth
            it[KEY_RUNNER_HINT] = s.showRunnerHint
            it[KEY_HOME_RESUME] = s.showHomeResume
            it[KEY_TABLET_MODE] = s.tabletMode
            it[KEY_TABLET_TWO_PANE] = s.tabletTwoPane
            it[KEY_GLASS] = s.glassEnabled
            it[KEY_GH_TOKEN] = s.githubToken
            it[KEY_GH_USER] = s.githubUser
            it[KEY_GH_AVATAR] = s.githubAvatar
            it[KEY_GH_CLIENT_ID] = s.githubClientId
            it[KEY_GIST_ID] = s.gistId
            it[KEY_GH_SYNC] = s.githubSyncEnabled
            it[KEY_WEBDAV_ENABLED] = s.webdavEnabled
            it[KEY_WEBDAV_URL] = s.webdavUrl
            it[KEY_WEBDAV_USER] = s.webdavUser
            it[KEY_WEBDAV_PASSWORD] = s.webdavPassword
            it[KEY_LAST_SYNC_AT] = s.lastSyncAt
            // ============================================================
            // ★ 法律协议接受状态：**不从备份恢复，只保留本机值**
            // ============================================================
            //
            // 三重防护里的一重（另两重：forBackup() 白名单不列这两个键；
            // 本函数不写这两个键）。即便有人手工改备份 JSON 塞进
            // legalAcceptedAt，也不会让新设备跳过协议确认页。
            //
            // 这里**故意什么都不写** —— 不是遗漏。改成"写入 s.legalAcceptedAt"
            // 就等于把本机事实变成了可同步数据，机制立刻失效。
            //
            // ---- NSFW 年龄确认：完全同理，也**故意不写** ----
            //
            // 注意上面有一行 `it[KEY_SHOW_NSFW] = s.showNsfw`。
            // 那一行是**对的**："我想不想看限制级内容"是一个偏好，可以跟着备份走。
            // 但"这台设备的使用者确认过成年"不能跟着走，所以
            // nsfwAgeConfirmedAt / nsfwAgeConfirmVersion 在这里没有对应的写入行。
            //
            // 两者由 com.galstruo.app.core.NsfwPolicy.canShowNsfw 合并判定：
            // 只要本机确认记录是 0，即便 showNsfw 从备份里带过来是 true，
            // 限制级内容依然不显示。这就是"偏好可同步、事实不可同步"的落点。
        }
        // 运行时配置立即生效(代理 / 下载目录)
        com.galstruo.app.data.network.NetConfig.update(s.proxyEnabled, s.proxyHost, s.proxyPort)
        com.galstruo.app.data.download.DownloadDir.update(
            s.downloadUri.takeIf { it.isNotBlank() }?.let(Uri::parse),
        )
    }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val KEY_SEED_HUE = intPreferencesKey("seed_hue")
        val KEY_SHOW_NSFW = booleanPreferencesKey("show_nsfw")
        val KEY_PROXY_ENABLED = booleanPreferencesKey("proxy_enabled")
        val KEY_PROXY_HOST = stringPreferencesKey("proxy_host")
        val KEY_PROXY_PORT = intPreferencesKey("proxy_port")
        val KEY_DOWNLOAD_URI = stringPreferencesKey("download_uri")
        /** 扫描文件夹：本机事实，**不要**加进 applyAll() 或 forBackup() 白名单 */
        val KEY_COMPONENT_SIZES = stringSetPreferencesKey("component_sizes")
        val KEY_SCAN_DIRS = stringSetPreferencesKey("scan_dirs")
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")

    /**
     * 是否引导过存储权限。
     *
     * **故意不进 `applyAll` / `forBackup` 白名单**：这是本机状态，
     * 和 `legalAcceptedAt` / `nsfwAgeConfirmedAt` 同一类 ——
     * 从别人的备份里继承"已经问过了"会让新设备永远看不到引导。
     * 加进白名单是错的（那等于把本机授权状态跨设备复制）。
     */
    val KEY_ALL_FILES_PROMPTED = booleanPreferencesKey("storage_perm_prompted")
        val KEY_FONT_SIZE = stringPreferencesKey("font_size")
        // 旧 list_style 可能是以前留下的 GRID。升级后默认单行，只有重新指定布局才覆盖它。
        val KEY_LIST_STYLE = stringPreferencesKey("library_default_layout")
        val KEY_ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        val KEY_PINNED_GENRES = stringPreferencesKey("home_pinned_genres")
        val KEY_SHOW_HOME_DAILY = booleanPreferencesKey("show_home_daily")
        val KEY_SHOW_HOME_HOT = booleanPreferencesKey("show_home_hot")
        val KEY_SHOW_HOME_FORYOU = booleanPreferencesKey("show_home_for_you")
        val KEY_SHOW_HOME_LATEST = booleanPreferencesKey("show_home_latest")
        val KEY_SHOW_HOME_RECENT = booleanPreferencesKey("show_home_recent")
        val KEY_SHOW_JP_NAMES = booleanPreferencesKey("show_japanese_names")
        val KEY_SKIPPED_VERSION = stringPreferencesKey("skipped_version")
        val KEY_NETDISK_HOST = stringPreferencesKey("netdisk_host")
        val KEY_NEXTMOE_KEY = stringPreferencesKey("nextmoe_key")
        val KEY_SPOILER_GATE = stringPreferencesKey("spoiler_gate")
        val KEY_RADAR_IN_LIST = booleanPreferencesKey("radar_in_list")
        val KEY_LIBRARY_META = booleanPreferencesKey("library_meta")
        val KEY_VETO_ENABLED = booleanPreferencesKey("veto_enabled")
        val KEY_HIDE_LOW_HEALTH = booleanPreferencesKey("hide_low_health")
        val KEY_RUNNER_HINT = booleanPreferencesKey("runner_hint")
        val KEY_HOME_RESUME = booleanPreferencesKey("home_resume")

        // ---- 平板 / 大屏 ----
        val KEY_TABLET_MODE = booleanPreferencesKey("tablet_mode_v1")
        val KEY_TABLET_TWO_PANE = booleanPreferencesKey("tablet_two_pane_v1")

        // ---- 液态玻璃 ----
        val KEY_GLASS = booleanPreferencesKey("glass_enabled_v1")

        val KEY_GH_TOKEN = stringPreferencesKey("github_token")
        val KEY_GH_USER = stringPreferencesKey("github_user")
        val KEY_GH_AVATAR = stringPreferencesKey("github_avatar")
        val KEY_GH_CLIENT_ID = stringPreferencesKey("github_client_id")
        val KEY_GIST_ID = stringPreferencesKey("gist_id")
        val KEY_GH_SYNC = booleanPreferencesKey("github_sync_enabled")
        val KEY_WEBDAV_ENABLED = booleanPreferencesKey("webdav_enabled")
        val KEY_WEBDAV_URL = stringPreferencesKey("webdav_url")
        val KEY_WEBDAV_USER = stringPreferencesKey("webdav_user")
        val KEY_WEBDAV_PASSWORD = stringPreferencesKey("webdav_password")
        val KEY_LAST_SYNC_AT = longPreferencesKey("last_sync_at")

        // ---- 法律协议接受状态（本机事实，**永不进备份**）----
        // 见 UiSettings.legalAcceptedAt 的注释：这是唯一能证明
        // 「某台设备上、某个时间、同意了哪一版协议」的记录。
        val KEY_LEGAL_ACCEPTED_AT = longPreferencesKey("legal_accepted_at")
        val KEY_LEGAL_ACCEPTED_VERSION = intPreferencesKey("legal_accepted_version")

        // ---- NSFW 年龄确认状态（本机事实，**永不进备份**）----
        //
        // 与上面两个 key 完全同一类：年龄确认是"某台设备上某人确认过"
        // 这件事，不是偏好。它若随备份/云同步迁移，新设备就会静默跳过
        // 年龄确认 —— 见 UiSettings.nsfwAgeConfirmedAt 的注释。
        //
        // ★ 这两个 key **不要**加进 applyAll()，也**不要**加进 forBackup() 白名单。
        //   与 legalAcceptedAt 一样做三重防护：
        //   ① forBackup() 白名单不列 ② applyAll() 不写 ③ SyncData.apply() 回填本机值
        val KEY_NSFW_AGE_CONFIRMED_AT = longPreferencesKey("nsfw_age_confirmed_at")
        val KEY_NSFW_AGE_CONFIRM_VERSION = intPreferencesKey("nsfw_age_confirm_version")
    }
}
