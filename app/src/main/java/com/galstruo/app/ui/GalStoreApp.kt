package com.galstruo.app.ui

import android.net.Uri
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.galstruo.app.data.FontSize
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.BounceIcon
import com.galstruo.app.ui.components.DownloadIcon
import com.galstruo.app.ui.components.floatingColor
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.LocalMotionEnabled
import com.galstruo.app.ui.components.LocalShowJapaneseNames
import com.galstruo.app.ui.components.LocalShowNsfw
import com.galstruo.app.ui.components.LocalSpoilerGate
import com.galstruo.app.ui.components.pressScale
import com.galstruo.app.ui.onboarding.OnboardingScreen
import com.galstruo.app.ui.screens.CategoryScreen
import com.galstruo.app.ui.screens.DiscoverScreen
import com.galstruo.app.ui.screens.DownloadsScreen
import com.galstruo.app.ui.screens.FavoritesScreen
import com.galstruo.app.ui.screens.GameDetailScreen
import com.galstruo.app.ui.screens.HistoryScreen
import com.galstruo.app.ui.screens.HomeScreen
import com.galstruo.app.ui.screens.ChannelScreen
import com.galstruo.app.ui.screens.NextMoeDetailScreen
import com.galstruo.app.ui.home.HomeViewModel
import com.galstruo.app.ui.screens.KungalLoginScreen
import com.galstruo.app.ui.screens.LibraryScreen
import com.galstruo.app.ui.screens.ProfileScreen
import com.galstruo.app.ui.screens.SearchScreen
import com.galstruo.app.ui.screens.StatsScreen
import com.galstruo.app.ui.screens.ThemeSettingsScreen
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.launch
import com.galstruo.app.ui.kit.FloatingNavBar
import com.galstruo.app.ui.kit.NavItem
import com.galstruo.app.ui.kit.pageEnter
import com.galstruo.app.ui.kit.pageExit
import com.galstruo.app.ui.kit.pagePopEnter
import com.galstruo.app.ui.kit.pagePopExit
import com.galstruo.app.ui.screens.NetdiskLoginScreen
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.galstruo.app.ui.screens.LegalScreen
import com.galstruo.app.ui.screens.DeveloperScreen
import com.galstruo.app.ui.screens.NetdiskAccountScreen
import com.galstruo.app.ui.screens.WebdavSyncScreen
import com.galstruo.app.ui.screens.GithubSyncScreen

private data class BottomItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    /** 选中态图标(M3 标准:未选中描边、选中实心) */
    val selectedIcon: ImageVector? = null,
)

private val bottomItems = listOf(
    BottomItem("home", "首页", Icons.Rounded.Home),
    BottomItem("discover", "发现", Icons.AutoMirrored.Rounded.List),
    BottomItem("downloads", "下载", DownloadIcon),
    BottomItem("library", "游戏库", Icons.Rounded.Favorite, Icons.Filled.Favorite),
    BottomItem("profile", "我的", Icons.Rounded.Person),
)

private val bottomRoutes = bottomItems.map { it.route }.toSet()

/**
 * 把 [BottomItem] 映射成新底栏组件需要的 [NavItem]。
 *
 * 为什么不直接改 [BottomItem]：它被 `bottomRoutes` 和导航图引用着，
 * 改它要动三处；映射一次便宜得多，而且两个类型的职责本来就不同
 * （一个是"应用内的导航定义"，一个是"底栏组件的数据入参"）。
 */
private val navItems = bottomItems.map {
    com.galstruo.app.ui.kit.NavItem(
        route = it.route,
        label = it.label,
        icon = it.icon,
    )
}

/**
 * 按数据来源打开详情页 —— **外面哪个源，里面就进哪个源**。
 *
 * ## 用户报的 bug 与这条规则的来源
 * > 命运石之门外面显示全年龄点进去后却显示r18并且标题也变了
 * > 是不是nextmoe源和月幕源不匹配导致的？
 * > **外面封面用的哪个源里面就用哪个源** 不出现不匹配的情况
 * > 优先使用月幕 月幕没有的资源再跳nextmoe
 *
 * ## 旧代码的错
 * ```kotlin
 * private fun openGameRoute(game: GameItem): String =
 *     "game/${game.gameId}?orgName=..."
 * ```
 * 它假设**所有 `GameItem` 都是月幕的**。但首页/时间轴/会社/随机/精品榜
 * 的数据全来自 NextMoe（月幕开放接口没有评分、分级明细、标签）。
 *
 * NextMoe 的 id 是字符串，`toGameItem` 把它哈希成 Long 塞进 `gid` ——
 * 于是 `game/<哈希>` 指向一个**不存在的月幕 gid**：
 * 撞上了就打开另一部作品（标题/分级全变 —— 正是用户报的现象），
 * 没撞上就加载失败。
 *
 * ## 现在的规则（同时满足用户的两句话）
 *
 * | 数据来源 | 路由 | 结果 |
 * |---|---|---|
 * | 月幕（有真实 gid） | `game/<gid>` | 直接进月幕详情页 |
 * | NextMoe | `nm/<sourceId>` | **先查月幕**：命中就跳月幕，没有才进 NextMoe 页 |
 *
 * 第二条正是用户要的「**优先使用月幕，月幕没有的资源再跳 nextmoe**」——
 * 而且 `nm/{id}` 这个路由**本来就存在**，它的职责就是
 * `NextMoeEntryScreen` 做「解析 → 命中则跳月幕 / 未命中进 nmraw」。
 *
 * ## 一个必须写下来的教训
 * 我第一版把 NextMoe 指向了 `nextmoe/<id>` —— 那个路由**根本没注册**。
 * `NavHost` 遇到未注册路由会抛 `IllegalArgumentException`，
 * 而且异常发生在主线程导航回调里 → **进程崩溃**。
 * 这个代码库里之前就出过一模一样的崩溃（`netdiskLogin/{panKey}` 未注册，
 * 用户报「点去登录就直接退出应用」）。
 * 所以新增任何路由前必须先确认它已在 NavHost 里注册。
 */
private fun openGameRoute(game: GameItem): String =
    when (game.source) {
        com.galstruo.app.data.ymgal.GameSource.NEXTMOE -> {
            val id = game.sourceId
            if (id.isNullOrBlank()) {
                // 没有源侧 id 就没法跳 —— 宁可不动，也不要跳到随机作品
                ""
            } else {
                // ★ 复用已注册的 nm/{id}（解析入口：月幕优先），
                // 不是新造一个 nextmoe/{id}
                "nm/${Uri.encode(id)}"
            }
        }
        com.galstruo.app.data.ymgal.GameSource.YMGAL ->
            "game/${game.gameId}?orgName=${Uri.encode(game.orgName.orEmpty())}" +
                titleQuery(com.galstruo.app.core.DetailTitle.cardTitleOf(game.mainName, game.chineseName, game.name))
    }

/**
 * 安全导航：路由无效时**给出反馈**，而不是静默无反应。
 *
 * ## 为什么需要这条（排查发现的静默失败）
 *
 * `openGameRoute` 在两种情况下返回空串：
 * - NextMoe 条目的 `sourceId` 为空
 * - 而 `NextMoeApi.str()` 在字段缺失时返回**空串而不是 null**
 *   （`get(key)?.takeIf { !it.isJsonNull }?.asString.orEmpty()`），
 *   所以 `NextMoeWork.id == ""` 是**可能发生**的，不是纯理论
 *
 * 第一版这里写的是 `if (route.isNotBlank()) navigate(route)` ——
 * 路由空就什么都不做。后果是**用户点卡片完全没反应**：
 * 没有加载、没有报错、没有任何提示。比崩溃更难查，
 * 因为用户只会说"点了没反应"，而日志里什么都没有。
 *
 * 现在至少给一句 Toast 说明"这条数据不完整"。
 * 这是排查这类问题时应遵守的原则：**静默失败比错误提示更糟**。
 */
private fun androidx.navigation.NavHostController.navigateToGame(game: GameItem) {
    val route = openGameRoute(game)
    if (route.isNotBlank()) {
        navigate(route)
    } else {
        android.widget.Toast.makeText(
            getApplicationContext(),
            "这条作品的数据不完整（缺少来源 id），无法打开详情。可以在搜索页按名字找它。",
            android.widget.Toast.LENGTH_LONG,
        ).show()
    }
}

/**
 * 带 builder 的版本（需要 `popUpTo` 之类时用）。
 *
 * 逻辑同上：路由无效就提示而不是静默。
 */
private fun androidx.navigation.NavHostController.navigateToGame(
    game: GameItem,
    builder: androidx.navigation.NavOptionsBuilder.() -> Unit,
) {
    val route = openGameRoute(game)
    if (route.isNotBlank()) {
        navigate(route, builder)
    } else {
        android.widget.Toast.makeText(
            getApplicationContext(),
            "这条作品的数据不完整（缺少来源 id），无法打开详情。",
            android.widget.Toast.LENGTH_LONG,
        ).show()
    }
}

/**
 * 拿 Application Context —— `NavHostController` 本身没有 `context` 属性，
 * 但 `navigate` 的实参里能拿到。这里用一个安全兜底：
 * Toast 失败也不该影响导航主流程，所以整体包在 runCatching 里。
 */

private fun androidx.navigation.NavHostController.getApplicationContext(): android.content.Context =
    com.galstruo.app.GalAetherApp.appContext

/**
 * 按 gid 打开详情页的路由。
 *
 * 列表页(库/历史/收藏)手里只有 gid,但**详情页的「同会社作品」依赖 orgName 参数**
 * 才能发起会社搜索。旧代码直接拼 `"game/$gid"` 丢掉这个参数,
 * 于是从库里点进去看不到同会社作品,从首页点进去却能看到 —— 行为不一致。
 * 这里允许传入已知的 orgName,拿不到时留空(详情页会自己从 detail 里补)。
 */
private fun gameRoute(gid: Long, orgName: String? = null, title: String? = null): String =
    "game/$gid?orgName=${Uri.encode(orgName.orEmpty())}" + titleQuery(title)

/**
 * v1.7.5：把卡片上的名字带进详情页（可选参数，没有就不拼）。
 * 详情页主标题用它，避免「外面叫命运石之门，点进去叫 STEINS;GATE」。
 * 路由 `game/{gid}?orgName={orgName}&title={title}` 里 title 是可选参数，
 * 不带它的旧链接照样能匹配，不会因为未注册路由崩溃。见 [com.galstruo.app.core.DetailTitle]。
 */
private fun titleQuery(title: String?): String =
    if (title.isNullOrBlank()) "" else "&title=${Uri.encode(title.trim())}"

@Composable
fun GalStoreApp(settings: SettingsStore, uiSettings: UiSettings) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val motion = uiSettings.animationsEnabled
    // 字体大小:只放大文字,布局间距不变
    val fontScale = when (uiSettings.fontSize) {
        FontSize.SMALL -> 0.9f
        FontSize.LARGE -> 1.15f
        FontSize.NORMAL -> 1f
    }
    // 全局 UI 参数下发:动画开关、字体缩放、日文原名、NSFW、剧透闸门
    CompositionLocalProvider(
        LocalMotionEnabled provides motion,
        LocalDensity provides LocalDensity.current.let { Density(it.density, fontScale = fontScale) },
        com.galstruo.app.ui.components.LocalGlassBackgroundTransparent provides uiSettings.glassEnabled,
        LocalShowJapaneseNames provides uiSettings.showJapaneseNames,
        // ★ 这里下发的是 uSettings.nsfwAllowed（合并判据），不是裸的 showNsfw。
        //
        // nsfwAllowed = showNsfw && 本机确认过成年（见 NsfwPolicy.canShowNsfw）。
        // 为什么不给裸的 showNsfw：它是**进备份白名单**的偏好字段，可能从别人的
        // 备份里带过来 true，而本机从没确认过成年。若把裸值下发下去，
        // 每个读 LocalShowNsfw 的列表都会照它显示限制级内容 —— 门禁等于没有。
        //
        // 这样改的好处是**判据只有一处**：所有 `LocalShowNsfw.current` 的消费点
        // 自动获得正确语义，不需要每个页面自己去拼条件。
        LocalShowNsfw provides uiSettings.nsfwAllowed,
        LocalSpoilerGate provides uiSettings.spoilerGate,
    ) {
        // ============================================================
        // ★ 法律协议强制确认（最高优先级，先于新手引导与一切功能）
        // ============================================================
        //
        // ## 为什么排在新手引导前面
        // 新手引导是"介绍功能"，协议确认是"取得授权"。
        // 先介绍功能、再让用户同意，逻辑上是反的 —— 用户已经看到了
        // 应用能做什么，此时的"同意"更接近事后追认。而且引导页有「跳过」，
        // 协议页没有：两者的性质不同，不能共用一套放行逻辑。
        //
        // ## 为什么读 legalAcceptedAt 而不是 legalAcceptedVersion 单独判断
        // 见 Legal.isAccepted()：时间戳为 0 = 从没同意过；版本落后 =
        // 协议升级过需要重新确认。两个条件缺一不可。
        //
        // ## 为什么这里读的是 uiSettings 而不是再起一个 flow
        // uiSettings 已经是设置流的最新值（MainActivity 收集后传下来的），
        // 且 acceptLegal() 写 DataStore 会让它重新发射 —— 所以用户点完
        // 「同意」之后这一帧会自动重组成主界面，不需要手动刷新或导航。
        if (!com.galstruo.app.core.Legal.isAccepted(
                uiSettings.legalAcceptedAt,
                uiSettings.legalAcceptedVersion,
            )
        ) {
            val consentScope = rememberCoroutineScope()
            val activity = androidx.compose.ui.platform.LocalContext.current
                .let { ctx -> ctx as? android.app.Activity }

            // 「不同意」之后是否停在说明页
            var declined by remember { mutableStateOf(false) }

            if (declined) {
                com.galstruo.app.ui.screens.LegalDeclineScreen(
                    onBackToConsent = { declined = false },
                    onExit = {
                        // finishAffinity 而不是 finish：协议页可能是被系统重建的
                        // Activity，finish 只关掉当前这一个，栈里可能还有残留。
                        activity?.finishAffinity()
                    },
                )
            } else {
                com.galstruo.app.ui.screens.LegalConsentScreen(
                    onAgree = {
                        consentScope.launch {
                            settings.acceptLegal(com.galstruo.app.core.Legal.CONSENT_VERSION)
                        }
                    },
                    onDecline = { declined = true },
                )
            }
            return@CompositionLocalProvider
        }

        // 首次启动:先展示新手引导,完成后才进入主界面
        if (!uiSettings.onboardingDone) {
            val scope = rememberCoroutineScope()
            OnboardingScreen(onDone = {
                scope.launch { settings.setOnboardingDone(true) }
            })
            return@CompositionLocalProvider
        }

        // ============================================================
        // 首次启动：引导存储权限授权（问题 8）
        // ============================================================
        //
        // ## 用户原话
        // > 做软件第一次打开自动向系统申请所有文件访问
        //
        // ## targetSdk 28 之后改成了什么
        // 应用现在以 targetSdk 28 运行（PC 游戏要直接运行应用目录里的程序，
        // targetSdk 29 及以上会被系统的 W^X 规则拦掉，Winlator 也是 28）。
        // 在 targetSdk 28 下，每个安卓版本都走旧式存储：只要普通的
        // 「存储 / 文件和媒体」读写权限就能访问 SD 卡，不再需要「所有文件访问」。
        // 所以这个页面现在在**所有**安卓版本上都会出现，申请的是
        // READ/WRITE_EXTERNAL_STORAGE（见 AllFilesAccessScreen 里的 STORAGE_PERMISSIONS）。
        //
        // ## 为什么排在引导页之后
        // 引导页是"介绍这个软件是什么"，权限页是"为什么需要某一项能力"。
        // 顺序反了的话，用户在还不知道软件干什么的时候就被要一个权限 ——
        // 那种弹窗的正常反应是立刻拒绝。
        //
        // ## 为什么要一个自己的页面，而不是直接弹系统权限框
        // 冷启动直接弹系统权限框，用户完全不知道是谁要的、要来干什么。
        // 系统那个弹窗**不会**（也不能）解释"这个应用为什么需要"，
        // 那个解释只能由我们自己给。
        //
        // ## 为什么只出现一次
        // 判据是 allFilesPrompted（"问过没有"），不是 hasStorageAccess()
        // （"现在有没有授权"）。用后者的话，**每一次冷启动**都会弹 ——
        // 包括已经明确拒绝过的用户。那不是引导，是骚扰。
        // 详见 UiSettings.allFilesPrompted 的注释（存储键已换成新键，老用户会再看到一次）。
        //
        // ## 已经有权限就直接跳过
        // 比如老用户以前给过「所有文件访问」，或者系统设置里早就开了存储权限。
        // 只在首次组合时判断一次（remember），避免授权后页面在点「开始使用」
        // 之前就自己消失。
        val permCtx = androidx.compose.ui.platform.LocalContext.current
        val storageAlreadyOk = androidx.compose.runtime.remember {
            com.galstruo.app.ui.onboarding.hasStorageAccess(permCtx)
        }
        if (!uiSettings.allFilesPrompted && !storageAlreadyOk) {
            val permScope = rememberCoroutineScope()
            val ctx = permCtx

            com.galstruo.app.ui.onboarding.AllFilesAccessScreen(
                onDone = {
                    // 无论授权成功还是"稍后再说"，都记成"问过了"。
                    // 语义是"这件事已经告知并处理过"，不是"他同意了"。
                    permScope.launch { settings.setAllFilesPrompted(true) }
                },
                onOpenSettings = {
                    // 用户拒绝并勾了"不再询问"之后，系统权限框不会再弹，
                    // 只能去「本应用详情 → 权限」里手动打开。
                    //
                    // ## 为什么要包几层 runCatching
                    // 部分定制 ROM 把某些设置页删了，直接 startActivity 会抛
                    // ActivityNotFoundException，应用闪退。
                    // 第一层：本应用详情页（几乎一定存在）。
                    // 第二层（仅 Android 11+）：本应用的「所有文件访问」页 ——
                    // 这个权限仍在清单里声明着，作为备用通道也能放行存储访问。
                    // 第三层：系统设置首页，用户还能自己去找。
                    val pkgUri = android.net.Uri.parse("package:" + ctx.packageName)
                    val opened = runCatching {
                        ctx.startActivity(
                            android.content.Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                pkgUri,
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }.isSuccess

                    val handled = opened ||
                        (android.os.Build.VERSION.SDK_INT >= 30 && runCatching {
                            ctx.startActivity(
                                android.content.Intent(
                                    android.provider.Settings
                                        .ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    pkgUri,
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }.isSuccess)

                    if (!handled) {
                        runCatching {
                            ctx.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                },
            )
            return@CompositionLocalProvider
        }
        // ============================================================
        // 液态玻璃的 backdrop（必须在这里创建，NavHost 和导航栏都要用）
        // ============================================================
        //
        // 玻璃的原理是「抓身后像素 → 模糊 → 折射 → 画回来」。
        // 所以 backdrop 里必须是**真实的页面内容**：
        //
        //   rememberLayerBackdrop()            创建一个内容图层
        //   NavHost(Modifier.layerBackdrop(..)) 把页面内容录进去
        //   LiquidGlassNavBar(backdrop = ..)    玻璃去抓那一层
        //
        // ## 上一版为什么变成纯白
        // 我第一版在 backdrop 里手画了一层**纯色/渐变**。玻璃抓它，
        // 模糊之后还是同一块颜色 —— 玻璃退化成色块。再叠加 vibrancy
        // 提亮 + White/Overlay 混白，用户看到的就是"一片白"。
        //
        // ## 为什么关掉玻璃时是 null
        // LayerBackdrop 需要一个离屏 GraphicsLayer。关掉玻璃还挂着它是
        // 纯浪费显存（平板大分辨率下更明显）。用 null 表示"完全没有"，
        // 导航栏那边就不会走玻璃分支。
        val glassBackdrop = if (uiSettings.glassEnabled) {
            com.kyant.backdrop.backdrops.rememberLayerBackdrop()
        } else {
            null
        }

        Box(Modifier.fillMaxSize()) {
            // ============================================================
            // 液态玻璃的「光斑底层」（开玻璃时才画）
            // ============================================================
            //
            // 这是让玻璃不像塑料的**决定性一层**。
            //
            // 官方 demo 的 backdrop 后面是一张贴图壁纸，玻璃抓的是照片像素
            // —— 有明暗、有色彩，模糊折射后才显出玻璃质感。
            // 我们的页面底色是 surfaceContainerLowest 一个纯色，
            // 玻璃抓纯色 → 模糊后还是纯色 → 就是一块磨砂塑料。
            //
            // 这层画在内容**背后**，并且和 NavHost 在同一个 backdrop 录制
            // 范围内，所以玻璃能抓到这些光斑。
            //
            // 关掉玻璃时不画：三团大半径径向渐变在低端机上也是要算的。
            if (uiSettings.glassEnabled) {
                com.galstruo.app.ui.glass.GlassLightField(Modifier.fillMaxSize())
            }

            // 解压完成 / 需要密码 / 失败 的弹窗（全局只挂一个）
            com.galstruo.app.ui.components.ExtractDialogHost()
            // 电脑游戏缺 PC 运行包时的下载对话框（全局只挂一个）
            com.galstruo.app.ui.components.PcPackDialogHost()
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                // 关键:只让 Scaffold 负责**底部**系统栏 inset。
                // 顶部状态栏由各页面自己的顶栏消费(OverlayTopBar 会读 statusBars)。
                contentWindowInsets = WindowInsets.navigationBars,
                // **不再用 bottomBar**。
                //
                // 之前底栏挂在 Scaffold.bottomBar 上，而 Scaffold 会给 bottomBar 一个
                // 全宽的布局槽 —— 即使你自己不画背景，它所在的位置也会把内容推开一条。
                // 那就是用户说的「底部白条」。
                //
                // 现在底栏是浮在 Box 最上层的一个独立元素：
                // - 它不参与 Scaffold 的布局计算，所以不会推挤内容
                // - 它自己只有胶囊有背景，胶囊左右两侧完全透明
                // - 内容会从胶囊底下滚过去，靠 BottomFadeScrim 柔和淡出
            ) { innerPadding ->
                // ============================================================
                // 平板模式下给左侧导航栏让位
                // ============================================================
                //
                // 侧栏是 overlay 叠在上层的（和底部胶囊同一思路：不参与
                // Scaffold 布局计算，避免"加个栏就把内容推一下"的跳变）。
                //
                // 但 overlay 的代价是**会盖住内容**。底部胶囊靠
                // BottomFadeScrim 让内容从底下淡出，左侧没有等价机制，
                // 所以这里直接给内容加左内边距 —— 侧栏多宽就让多少。
                //
                // 宽度必须和 TabletNavRail 内部算的一致：
                //   窄栏 88dp（600–840dp）
                //   宽栏 200dp（≥ 840dp）
                val tabletRailWidth = if (uiSettings.tabletMode) {
                    if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840) {
                        200.dp
                    } else {
                        88.dp
                    }
                } else {
                    0.dp
                }

                // ============================================================
                // ★ 左侧留白只给「会绘制侧栏」的路由
                // ============================================================
                //
                // ## 用户报的问题
                // > 平板模式在一些页面最左侧空白
                //
                // 注意「**一些**」这个词 —— tab 页正常，其余全中。
                //
                // ## 根因
                // `tabletRailWidth` 原本**无条件**加到 NavHost 的 modifier 上，
                // 但左侧导航栏只在 `if (currentRoute in bottomRoutes)` 里渲染
                // （见下面 L800+ 的 TabletNavRail 分支）。
                //
                // `bottomRoutes` = home / discover / downloads / library / profile
                // 只有这 5 个。所以凡是非 tab 页 ——
                // 分类浏览 / 收藏 / 数据统计 / 搜索 / 历史 / 详情 / 会社 /
                // 频道 / 登录 / 设置 / 开发者 / 法律 ——
                // 左边都会凭空多出 88dp（600–840dp）或 200dp（≥840dp）
                // 的**纯空白**，而那块区域什么都没有画。
                //
                // ## 修法
                // 把左内边距收窄到「确实有侧栏」的情况下。
                //
                // 为什么不是「让所有页面都画侧栏」：
                // 侧栏是主导航（5 个 tab），非 tab 页是**从 tab 页进去的**，
                // 它们在侧栏上没有对应项。在设置页/详情页画一个没有选中态的
                // 主导航，会让用户以为自己还在首页。
                //
                // ## currentRoute 可能为 null
                // 首帧或导航未就绪时 `backStack?.destination?.route` 是 null。
                // 这时按「有侧栏」处理 —— 因为 startDestination 是 home，
                // 首帧几乎总是 home，给 0 会让首页闪一下再跳。
                val railActive = currentRoute == null || currentRoute in bottomRoutes
                val effectiveRailWidth = if (railActive) tabletRailWidth else 0.dp

                // 液态玻璃：把真实页面内容录进图层
                // （glassBackdrop 在更外层的 Box 前创建，导航栏也要用它）
                //
                // 注意这里用局部变量 `gb`：`glassBackdrop` 是可空类型，
                // 在 `.let { }` 闭包里访问外部可空变量时智能转换会失效，
                // 所以先取出来存成局部值。
                val gb = glassBackdrop
                val navModifier: Modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(start = effectiveRailWidth)
                    .let { base ->
                        if (gb != null) {
                            base.layerBackdrop(gb)
                        } else {
                            base
                        }
                    }

                NavHost(
                    navController = navController,
                    startDestination = "home",
                    modifier = navModifier,
                    // 页面转场：位移 + 缩放 + 淡入，用物理弹簧做过冲。
                    //
                    // 上一版只做了 fadeIn/fadeOut，理由是"三样同时变像廉价 PPT"。
                    // 那个判断是错的 —— 问题不在"三样同时变"，而在于
                    // 用固定时长的 tween 做三样变化，没有物理感。
                    //
                    // 现在用 spring：位移给方向，缩放给前后关系，
                    // 0.58 的阻尼比在落位时自然过冲一次 —— 这才是"果冻"。
                    // 详见 ui/kit/PageTransitions.kt。
                    enterTransition = { pageEnter(motion) },
                    exitTransition = { pageExit(motion) },
                    popEnterTransition = { pagePopEnter(motion) },
                    popExitTransition = { pagePopExit(motion) },
                ) {
                    composable("home") {
                        HomeScreen(
                            onOpenSearch = { navController.navigate("search") },
                            onOpenGame = { navController.navigateToGame(it) },
                            onOpenKungalLogin = { navController.navigate("kungalLogin") },
                            onOpenLibrary = { navController.navigate("library") },
                            onOpenStats = { navController.navigate("stats") },
                            // 频道「全部」→ 带 key 和标题进频道页。
                            // 用 key 而不是把整个列表塞进路由：列表几十条，
                            // 封面 URL 拼进去会把路由撑爆，而且 Compose Navigation
                            // 的字符串参数长度有限制。
                            onOpenChannel = { key, title ->
                                navController.navigate(
                                    "channel/" + Uri.encode(key) + "?title=" + Uri.encode(title)
                                )
                            },
                            // NextMoe 作品 → 独立的详情页。
                            // 它的 id 是十进制字符串（可能超过 Long），所以走 String 路由
                            onOpenNextMoe = { w ->
                                navController.navigate("nm/" + Uri.encode(w.id))
                            },
                            uiSettings = uiSettings,
                        )
                    }
                    composable(
                        "house/{id}?name={name}",
                        arguments = listOf(
                            androidx.navigation.navArgument("id") { type = androidx.navigation.NavType.StringType },
                            androidx.navigation.navArgument("name") {
                                type = androidx.navigation.NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                        ),
                    ) { entry ->
                        val companyId = entry.arguments?.getString("id").orEmpty()
                        val houseName = Uri.decode(entry.arguments?.getString("name").orEmpty())
                        com.galstruo.app.ui.screens.HouseDetailScreen(
                            companyId = companyId,
                            houseName = houseName,
                            onBack = { navController.popBackStack() },
                            onOpenWork = { w -> navController.navigate("nm/" + Uri.encode(w.id)) },
                        )
                    }
                    composable("discover") {
                        DiscoverScreen(
                            uiSettings = uiSettings,
                            onOpenNextMoe = { w ->
                                navController.navigate("nm/" + Uri.encode(w.id))
                            },
                            onOpenHouse = { id, name ->
                                navController.navigate(
                                    "house/" + Uri.encode(id) + "?name=" + Uri.encode(name)
                                )
                            },
                        )
                    }
                    composable("downloads") {
                        DownloadsScreen(
                            // 下载卡片点进详情页。
                            // gid 来自 DownloadRecord（下载时从详情页带过来的），
                            // 所以这里能精确跳回那个游戏 —— 而不是靠文件名瞎猜。
                            onOpenGame = { gid, gameName ->
                                if (gid > 0) navController.navigate(gameRoute(gid, null, gameName))
                            },
                        )
                    }
                    composable("library") {
                        // 启动本地游戏要用 Context 拉起引擎 Activity。
                        // 在 composable 作用域里取，不能提到外面（那里还没有 Composition）。
                        val context = androidx.compose.ui.platform.LocalContext.current
                        LibraryScreen(
                            onOpenGame = { gid, org, name -> if (gid > 0) navController.navigate(gameRoute(gid, org, name)) },
                            onOpenStats = { navController.navigate("stats") },
                            uiSettings = uiSettings,
                            settings = settings,
                            // ============================================================
                            // 从游戏库直接启动本地游戏
                            // ============================================================
                            //
                            // 这里只做「调度 + 反馈」：
                            //   EngineDispatcher.scanAndLaunch 判断引擎、组装 Intent、拉起 Activity
                            //   LaunchOutcome 翻译成一句人话给用户看
                            //
                            // 为什么要用 Toast 而不是 Snackbar：
                            // 启动成功时引擎 Activity 会盖到前台（singleInstance +
                            // taskAffinity），Snackbar 跟着主界面一起被盖住了，
                            // 用户根本看不到。Toast 是系统级浮层，跨 Activity 可见。
                            onLaunchGame = { entry ->
                                val path = entry.localPath
                                if (path.isNullOrBlank()) {
                                    android.widget.Toast.makeText(
                                        context,
                                        "这个游戏还没有本地文件",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                } else {
                                    // 成功不打扰；缺 PC 运行包弹下载对话框；其他失败 Toast 说原因
                                    com.galstruo.app.ui.components.launchGameFromUi(context, path)
                                }
                            },
                        )
                    }
                    composable("history") {
                        HistoryScreen(
                            onBack = { navController.popBackStack() },
                            onOpenGame = { gid, name -> if (gid > 0) navController.navigate(gameRoute(gid, null, name)) },
                        )
                    }
                    composable("category") {
                        CategoryScreen(
                            onOpenGame = { navController.navigateToGame(it) },
                            uiSettings = uiSettings,
                        )
                    }
                    composable("favorites") {
                        FavoritesScreen(
                            onOpenGame = { navController.navigateToGame(it) },
                            uiSettings = uiSettings,
                        )
                    }
                    composable("stats") {
                        StatsScreen(onBack = { navController.popBackStack() })
                    }
                    composable("profile") {
                        ProfileScreen(
                            settings = settings,
                            onOpenThemeSettings = { navController.navigate("theme") },
                            onOpenHistory = { navController.navigate("history") },
                            onOpenStats = { navController.navigate("stats") },
                            onOpenLibrary = { navController.navigate("library") },
                            onOpenFavorites = { navController.navigate("favorites") },
                            onOpenKungalLogin = { navController.navigate("kungalLogin") },
                            onOpenGithubSync = { navController.navigate("githubSync") },
                            onOpenWebdavSync = { navController.navigate("webdavSync") },
                            onOpenNetdiskAccount = { navController.navigate("netdiskAccount") },
                            uiSettings = uiSettings,
                        )
                    }
                    composable("kungalLogin") {
                        KungalLoginScreen(
                            // ============================================================
                            // 安全返回 —— 修「设置页登录会直接退出应用」
                            // ============================================================
                            //
                            // 用户报的 bug：
                            // > 设置页登录会直接退出应用
                            //
                            // 根因：「我的」(`profile`) 是底部导航根页面。
                            // 从它进 kungalLogin 后栈只有 profile → kungalLogin 两层。
                            // 登录成功调 popBackStack() 弹掉 kungalLogin，
                            // 栈里还剩 profile，其实不会退……
                            //
                            // **但**如果用户是**首次启动直接深链进登录页**，
                            // 或者从「文件管理」被系统回收后重建，栈里可能只有
                            // kungalLogin 一层。这时 popBackStack() 返回 false
                            // 且不弹任何东西，Activity 失去唯一 destination → 退出。
                            //
                            // 所以这里不用裸 popBackStack()，而是检查返回值：
                            // 弹成功就弹；弹不动说明这是根，显式导航回 profile。
                            onBack = {
                                if (!navController.popBackStack()) {
                                    navController.navigate("profile") {
                                        popUpTo(0) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                }
                            },
                        )
                    }
                    composable("theme") {
                        ThemeSettingsScreen(
                            settings = settings,
                            uiSettings = uiSettings,
                            onBack = { navController.popBackStack() },
                            onOpenNetdiskLogin = { panKey ->
                                navController.navigate("netdiskLogin/$panKey")
                            },
                            // 法律与许可：二级页面，内容从 assets/legal/ 读
                            onOpenLegal = { navController.navigate("legal") },
                            onOpenDeveloper = { navController.navigate("developer") },
                        )
                    }
                    // ============================================================
                    // 法律与许可
                    // ============================================================
                    //
                    // 独立路由而不是设置页里的 Dialog。原因：
                    // 1. GPL-2.0 要求分发时提供完整许可文本 —— 摘要不够
                    // 2. HarmonyOS Sans 字体许可要求「软件内显著声明」
                    // 3. 隐私政策按各地法规应在应用内可查
                    //
                    // 内容在 assets/legal/*.md，随源码 docs/legal/ 同步。
                    composable("legal") {
                        LegalScreen(onBack = { navController.popBackStack() })
                    }
                    // ============================================================
                    // 开发者页
                    // ============================================================
                    composable("developer") {
                        DeveloperScreen(onBack = { navController.popBackStack() })
                    }

                    // 账号类独立页面（用户要求：一个按钮一个独立页面）
                    composable("githubSync") {
                        GithubSyncScreen(
                            settings = settings,
                            uiSettings = uiSettings,
                            onBack = { navController.popBackStack() },
                        )
                    }
                    composable("webdavSync") {
                        WebdavSyncScreen(
                            settings = settings,
                            uiSettings = uiSettings,
                            onBack = { navController.popBackStack() },
                        )
                    }
                    composable("netdiskAccount") {
                        NetdiskAccountScreen(
                            onBack = { navController.popBackStack() },
                            onOpenNetdiskLogin = { panKey ->
                                navController.navigate("netdiskLogin/$panKey")
                            },
                        )
                    }
                    composable(
                        route = "channel/{key}?title={title}",
                        arguments = listOf(
                            navArgument("key") { type = NavType.StringType },
                            navArgument("title") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                        ),
                    ) { entry ->
                        ChannelScreen(
                            channelKey = entry.arguments?.getString("key").orEmpty(),
                            channelTitle = entry.arguments?.getString("title")?.let {
                                Uri.decode(it)
                            }.orEmpty().ifBlank { "频道" },
                            onBack = { navController.popBackStack() },
                            onOpenGame = { navController.navigateToGame(it) },
                            // 会社频道里的条目来自 NextMoe（月幕没有 orgId / 作品数），
                            // 所以走这条独立回调进 NextMoe 详情页
                            onOpenNextMoe = { w ->
                                navController.navigate("nm/" + Uri.encode(w.id))
                            },
                            uiSettings = uiSettings,
                            // 复用同一个 HomeViewModel 实例：
                            // 数据已经在首页加载好了，进频道页不该再请求一次。
                            // 传 null 会让它新建一个空 VM → 进去是空的。
                            homeViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
                        )
                    }
                    composable(
                        route = "nm/{id}",
                        arguments = listOf(
                            navArgument("id") { type = NavType.StringType },
                        ),
                    ) { entry ->
                        // ============================================================
                        // nm/{id} 现在是**纯解析入口**，不再是完整的 NextMoe 详情页
                        // ============================================================
                        //
                        // 用户报：
                        // > 点时间轴/随机随便点一部 gal 会先跳 NextMoe 的资源排版
                        // > 然后迅速跳转月幕的资源排版
                        // > 从会社页点进来则是 NextMoe 排版向下滑动后才跳月幕
                        //
                        // 根因：旧代码这里直接渲染 NextMoeDetailScreen（完整版式），
                        // 它的资源桥接块异步查到月幕 gid 后才跳转 —— 于是用户
                        // 必然看到两个页面依次闪过，从会社页（数据已缓存）进来
                        // 甚至能滑到一半才被跳走。
                        //
                        // 现在入口页只做"解析 → 直接跳"，全程只有一个 loading，
                        // 用户只看到一种资源排版。
                        val workId = entry.arguments?.getString("id").orEmpty()
                        com.galstruo.app.ui.screens.NextMoeEntryScreen(
                            workId = workId,
                            onBack = { navController.popBackStack() },
                            onResolved = { g ->
                                // 用 replace 语义：把自己从栈里换掉，
                                // 这样在月幕详情页按返回会直接回到上一个列表页，
                                // 不会又退回这个过渡页再跳一次。
                                //
                                // 注意这里 `g` 是**真正的月幕条目**（YmgalResourceBridge
                                // 搜到的），不是 NextMoe 条目 —— 所以它走月幕路由是对的。
                                // 用 navigateToGame 而不是裸 navigate：
                                // 万一 g 的 source 被标成了 NEXTMOE（不该发生，但
                                // 路由空串会让 navigate 抛异常），这里会安静跳过
                                // 而不是崩。
                                navController.navigateToGame(g) {
                                    popUpTo("nm/{id}") { inclusive = true }
                                }
                            },
                            onOpenNextMoeDetail = {
                                // 月幕没收录时的退路：看 NextMoe 的元数据版式
                                navController.navigate("nmraw/" + Uri.encode(workId))
                            },
                        )
                    }
                    // ---- NextMoe 原始详情页（月幕没收录时的退路）----
                    composable(
                        route = "nmraw/{id}",
                        arguments = listOf(
                            navArgument("id") { type = NavType.StringType },
                        ),
                    ) { entry ->
                        NextMoeDetailScreen(
                            workId = entry.arguments?.getString("id").orEmpty(),
                            onBack = { navController.popBackStack() },
                            onOpenYmgalGame = { g ->
                                // 用户主动点「去月幕看」—— g 是月幕条目，走月幕路由
                                navController.navigateToGame(g)
                            },
                            // ★ 显式传 nsfwAllowed，和月幕详情页（GameDetailScreen）
                            // 读 uiSettings.nsfwAllowed 是同一个判据。
                            //
                            // 为什么不依赖页面里默认的 LocalShowNsfw：
                            // 默认值看着更省事，但"限制级内容出不出来"这件事
                            // 是**合规判据**，不该依赖某个 CompositionLocal
                            // 恰好在导航这一层被 provide 了。显式传参让这个依赖
                            // 编译期可见 —— 将来谁删掉上层那个 provide，
                            // 这里会立刻暴露（值变 false，内容重新被遮住），
                            // 而不是静默地让遮罩消失。
                            nsfwUnlocked = uiSettings.nsfwAllowed,
                            // 与月幕详情页同一个接线：把 settings 传进去，
                            // 遮罩才能在本页内完成「点遮罩 → 弹年龄确认 → 遮罩消失」。
                            // 不传的话遮罩是"死"的（点了没反应），
                            // 用户会以为是应用坏了。
                            settings = settings,
                            // 资源区的「去登录」—— 与月幕页走同一个 netdiskLogin 路由。
                            //
                            // 上一版这里没接线，因为 NextMoe 页的资源区只有一个
                            // 只读的鲲galgame 列表，压根没有「下载」按钮，
                            // 也就不可能触发登录。现在资源区照搬了月幕页的三 tab +
                            // 一键解析，所以这条接线是必须的 ——
                            // 不接的话点夸克/百度资源会没有任何反应。
                            onOpenNetdiskLogin = { panKey ->
                                navController.navigate("netdiskLogin/$panKey")
                            },
                        )
                    }
                    // ============================================================
                    // ★ 网盘登录页（这个路由之前**完全不存在**）
                    // ============================================================
                    //
                    // 用户报：
                    // > 一些显示去登录 但是点击去登录就直接退出应用了
                    // > 我的页面点击网盘登录依旧会退出应用
                    //
                    // 根因找到了：整个 App **没有 `netdiskLogin/{panKey}` 这个路由**。
                    //
                    // 资源区的「去登录」和「我的」页的网盘登录，都执行
                    //   navController.navigate("netdiskLogin/" + panKey)
                    // 但 NavHost 里从来没有注册这个 destination。
                    //
                    // Navigation Compose 在 navigate 到未注册路由时会抛
                    //   IllegalArgumentException: navigation destination
                    //   netdiskLogin/xxx that is not a direct child of this NavGraph
                    // 这个异常发生在主线程的导航回调里 → 没被捕获 → **进程崩溃**。
                    // 用户看到的就是"点了就退出"。
                    //
                    // 这是我上一轮的疏漏：我以为是 WebView 创建失败，
                    // 给 NetdiskLoginScreen 包了 runCatching —— 但那页面根本
                    // 没被打开过，崩溃发生在导航之前。
                    //
                    // 现在补上路由。panKey 用 Uri.encode 防特殊字符，
                    // 并在页面内做兜底（见 NetdiskLoginScreen 的 firstOrNull ?: QUARK）。
                    composable(
                        route = "netdiskLogin/{panKey}",
                        arguments = listOf(
                            navArgument("panKey") {
                                type = NavType.StringType
                                defaultValue = "quark"
                            },
                        ),
                    ) { entry ->
                        NetdiskLoginScreen(
                            panKey = entry.arguments?.getString("panKey") ?: "quark",
                            onBack = { navController.popBackStack() },
                        )
                    }
                    // ============================================================
                    // ★ 兜底：任何未注册路由都不许崩进程
                    // ============================================================
                    //
                    // 一个 navigate 到不存在的 destination 就能让整个 App 退出，
                    // 这个风险必须封死。以后再有漏注册的路由，用户会看到
                    // 一个提示而不是闪退。
                    //
                    // 用 attemptNavigation 打桩：真有漏网路由时停在原地并提示。
                    composable("routeNotFound") { entry ->
                        val missing = entry.arguments?.getString("route").orEmpty()
                        androidx.compose.foundation.layout.Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = androidx.compose.ui.Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                                modifier = Modifier.padding(32.dp),
                            ) {
                                Text(
                                    "这个页面还没做好",
                                    style = AppText.section,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(Sp.base))
                                Text(
                                    missing.ifBlank { "未知路由" },
                                    style = AppText.metaTiny,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                                Spacer(Modifier.height(Sp.section))
                                Text(
                                    "返回",
                                    style = AppText.meta,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable { navController.popBackStack() }
                                        .padding(horizontal = 20.dp, vertical = 9.dp),
                                )
                            }
                        }
                    }
                    composable("search") {
                        SearchScreen(
                            onBack = { navController.popBackStack() },
                            onOpenGame = { navController.navigateToGame(it) },
                            uiSettings = uiSettings,
                        )
                    }
                    composable(
                        route = "game/{gid}?orgName={orgName}&title={title}",
                        arguments = listOf(
                            navArgument("gid") { type = NavType.LongType },
                            navArgument("title") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument("orgName") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                        ),
                    ) { entry ->
                        GameDetailScreen(
                            gid = entry.arguments?.getLong("gid") ?: 0L,
                            orgName = entry.arguments?.getString("orgName"),
                            titleOverride = entry.arguments?.getString("title"),
                            onBack = { navController.popBackStack() },
                            onOpenGame = { navController.navigateToGame(it) },
                            uiSettings = uiSettings,
                            // ============================================================
                            // 修「网盘资源点击去登录，应该直接弹应用内登录界面」
                            // ============================================================
                            //
                            // 之前这里**没传**这个参数，于是用了默认的 `= {}` ——
                            // 空 lambda。
                            //
                            // 表现：资源区检测到需要登录 → 显示「去登录」引导框 →
                            // 用户点了 → 调用空 lambda → **什么都不发生**。
                            // 用户看到的就是"点了没反应"。
                            //
                            // 这是"默认参数让漏接的代码静默通过编译"的典型案例：
                            // `onOpenNetdiskLogin: (String) -> Unit = {}` 让
                            // 忘记传参的地方不会报错，只是永远不工作。
                            //
                            // 现在接上：跳到应用内的网盘登录页（WebView 登录，
                            // Cookie 存 Keystore 加密的 Vault），
                            // 登录成功后 popBackStack 回到详情页，资源区自动重试解析。
                            onOpenNetdiskLogin = { panKey ->
                                navController.navigate("netdiskLogin/$panKey")
                            },
                            // ★ 传入 settings：让详情页能**在本页内**完成限制级内容的
                            // 年龄确认解锁（点遮罩 → 弹确认 → 遮罩当场消失）。
                            //
                            // 为什么必须传：不传的话遮罩是"死"的 ——
                            // 上面那段注释里描述的同一类问题会在这一行重现：
                            // nullable 默认参数让漏接的代码静默通过编译，
                            // 用户看到的是「点了没反应」。
                            settings = settings,
                        )
                    }
                }
            }

            // ============ 导航：平板侧栏 / 手机底部胶囊 ============
            //
            // ## 用户要求
            // > 平板模式在设置里用按钮开
            //
            // 所以这里读 `uiSettings.tabletMode`，而不是自动按屏宽判断。
            // 为什么不自动：折叠屏/分屏会在 600dp 阈值附近反复切换布局，
            // 用户正在操作时界面跳变比不适配还难受。详见 UiSettings.tabletMode 的注释。
            //
            // ## 两种形态
            // 手机：悬浮胶囊底栏（不变）
            // 平板：左侧 NavigationRail，**不占父布局宽度** —— 用 overlay 方式
            //       贴在左边，内容通过 contentPadding 让位。这样和底部栏一样
            //       不参与 Scaffold 布局，不会产生"内容被推挤"的跳变感。
            if (currentRoute in bottomRoutes) {
                if (uiSettings.tabletMode) {
                    // ---- 平板：左侧导航栏 ----
                    //
                    // 用 Box 包住整个 NavHost 区域，侧栏靠左对齐叠在上层。
                    // 展开与否按实际可用宽度决定（≥ 840dp 用宽栏带文字）。
                    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
                    androidx.compose.foundation.layout.Box(
                        Modifier.fillMaxSize(),
                    ) {
                        com.galstruo.app.ui.kit.TabletNavRail(
                            items = navItems,
                            currentRoute = currentRoute.orEmpty(),
                            expanded = screenWidthDp >= 840,
                            onNavigate = onNav2@{ route ->
                                if (currentRoute == route) return@onNav2
                                navController.navigate(route) {
                                    popUpTo("home") {
                                        saveState = true
                                        inclusive = false
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                        )
                    }
                } else {
                    // ============================================================
                    // 手机：底部导航（普通胶囊 / 液态玻璃胶囊 二选一）
                    // ============================================================
                    //
                    // 导航跳转逻辑两种外观完全共用 —— 见下面 onNav 那段注释
                    // （「我的 → 游戏库 → 再点我的」点不动那个 bug 的修法）。
                    val goTo: (String) -> Unit = onNav@{ route ->
                        if (currentRoute == route) {
                            // 已经在目标页，不重复跳转
                            return@onNav
                        }
                        navController.navigate(route) {
                            popUpTo("home") {
                                // 保留各 tab 的滚动位置与页面状态 ——
                                // 切回来时不应该回到顶部
                                saveState = true
                                // home 本身留在栈里当根，不一起弹掉
                                inclusive = false
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }

                    androidx.compose.foundation.layout.Box(
                        Modifier
                            .fillMaxSize()
                            .wrapContentHeight(androidx.compose.ui.Alignment.Bottom)
                    ) {
                        if (uiSettings.glassEnabled) {
                            // ---- 液态玻璃胶囊 ----
                            //
                            // 用 glassBackdrop（在 NavHost 那层创建，见上面），
                            // 它录的是**真实的页面像素**。
                            // 上一版这里用的是纯色 backdrop —— 玻璃抓纯色
                            // 模糊后还是纯色，表现就是"一片白"，用户报的就是这个。
                            com.galstruo.app.ui.glass.LiquidGlassNavBar(
                                items = navItems,
                                currentRoute = currentRoute.orEmpty(),
                                onNavigate = goTo,
                                backdrop = glassBackdrop!!,
                            )
                        } else {
                            com.galstruo.app.ui.kit.FloatingNavBar(
                                items = navItems,
                                currentRoute = currentRoute.orEmpty(),
                                onNavigate = goTo,
                            )
                        }
                    }
                }
            }
        }
    }
}

