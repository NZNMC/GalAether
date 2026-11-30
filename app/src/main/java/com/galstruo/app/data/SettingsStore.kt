package com.galstruo.app.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
 * - [GRID] 2 列海报网格(想看封面时用,一屏 4 条)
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
    val downloadUri: String = "",       // 自选下载目录(系统文件夹选择器返回的 uri 字符串)
    val onboardingDone: Boolean = false, // 新手引导是否已完成(首次启动展示一次)
    val fontSize: FontSize = FontSize.NORMAL,  // 字体大小
    val listStyle: ListStyle = ListStyle.ROW,  // 列表形态
    val animationsEnabled: Boolean = true,     // 界面动画开关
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
    /** 首页「继续游玩」卡片 */
    val showHomeResume: Boolean = true,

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

    /**
     * 液态玻璃的**分组开关**：只给导航栏用还是全都用。
     *
     * - `false`（默认）：只有导航栏是玻璃，按钮/开关/滑块保持 M3 原样
     * - `true`：设置页的开关和滑块也换成玻璃版
     *
     * 分成两档是因为导航栏是"主要视觉锚点"，换成玻璃收益最大；
     * 而设置页有几十个开关，全部玻璃化会明显增加 GPU 负载。
     */
    val glassEverywhere: Boolean = false,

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
)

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
            onboardingDone = p[KEY_ONBOARDING_DONE] ?: false,
            fontSize = enumOr(p[KEY_FONT_SIZE], FontSize.NORMAL),
            // 存量数据兼容:旧版本存的是 "CARD",映射成 ROW(见 ListStyle 注释)
            listStyle = enumOr<ListStyle>(p[KEY_LIST_STYLE], ListStyle.ROW)
                .let { if (it.name == "CARD") ListStyle.ROW else it },
            animationsEnabled = p[KEY_ANIMATIONS_ENABLED] ?: true,
            showHomeDaily = p[KEY_SHOW_HOME_DAILY] ?: true,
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
            showHomeResume = p[KEY_HOME_RESUME] ?: true,
            tabletMode = p[KEY_TABLET_MODE] ?: false,
            tabletTwoPane = p[KEY_TABLET_TWO_PANE] ?: false,
            glassEnabled = p[KEY_GLASS] ?: false,
            glassEverywhere = p[KEY_GLASS_EVERYWHERE] ?: false,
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

    suspend fun setOnboardingDone(done: Boolean) {
        context.dataStore.edit { it[KEY_ONBOARDING_DONE] = done }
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

    suspend fun setShowHomeDaily(on: Boolean) {
        context.dataStore.edit { it[KEY_SHOW_HOME_DAILY] = on }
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

    /** 液态玻璃是否也用于按钮/开关/滑块（默认只用于导航栏） */
    suspend fun setGlassEverywhere(on: Boolean) {
        context.dataStore.edit { it[KEY_GLASS_EVERYWHERE] = on }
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
            it[KEY_GLASS_EVERYWHERE] = s.glassEverywhere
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
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val KEY_FONT_SIZE = stringPreferencesKey("font_size")
        val KEY_LIST_STYLE = stringPreferencesKey("list_style")
        val KEY_ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        val KEY_SHOW_HOME_DAILY = booleanPreferencesKey("show_home_daily")
        val KEY_SHOW_HOME_HOT = booleanPreferencesKey("show_home_hot")
        val KEY_SHOW_HOME_FORYOU = booleanPreferencesKey("show_home_for_you")
        val KEY_SHOW_HOME_LATEST = booleanPreferencesKey("show_home_latest")
        val KEY_SHOW_HOME_RECENT = booleanPreferencesKey("show_home_recent")
        val KEY_SHOW_JP_NAMES = booleanPreferencesKey("show_japanese_names")
        val KEY_SKIPPED_VERSION = stringPreferencesKey("skipped_version")
    private val KEY_NETDISK_HOST = stringPreferencesKey("netdisk_host")
    private val KEY_NEXTMOE_KEY = stringPreferencesKey("nextmoe_key")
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
    val KEY_GLASS_EVERYWHERE = booleanPreferencesKey("glass_everywhere_v1")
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
    }
}
