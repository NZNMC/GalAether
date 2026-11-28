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

private fun openGameRoute(game: GameItem): String =
    "game/${game.gameId}?orgName=${Uri.encode(game.orgName.orEmpty())}"

/**
 * 按 gid 打开详情页的路由。
 *
 * 列表页(库/历史/收藏)手里只有 gid,但**详情页的「同会社作品」依赖 orgName 参数**
 * 才能发起会社搜索。旧代码直接拼 `"game/$gid"` 丢掉这个参数,
 * 于是从库里点进去看不到同会社作品,从首页点进去却能看到 —— 行为不一致。
 * 这里允许传入已知的 orgName,拿不到时留空(详情页会自己从 detail 里补)。
 */
private fun gameRoute(gid: Long, orgName: String? = null): String =
    "game/$gid?orgName=${Uri.encode(orgName.orEmpty())}"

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
        LocalShowJapaneseNames provides uiSettings.showJapaneseNames,
        LocalShowNsfw provides uiSettings.showNsfw,
        LocalSpoilerGate provides uiSettings.spoilerGate,
    ) {
        // 首次启动:先展示新手引导,完成后才进入主界面
        if (!uiSettings.onboardingDone) {
            val scope = rememberCoroutineScope()
            OnboardingScreen(onDone = {
                scope.launch { settings.setOnboardingDone(true) }
            })
            return@CompositionLocalProvider
        }
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                // 页面底色用最"远"的那一层(surfaceContainerLowest),
                // 这样内容面板(surfaceContainerLow)、可交互元素(surfaceContainerHigh)
                // 和悬浮底栏(surfaceContainerHighest)才有一层层浮起来的关系。
                // 之前全部铺同一个 surface,视觉上就是一张平纸 —— 即"过于扁平"。
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                // 关键:只让 Scaffold 负责**底部**系统栏 inset。
                // 顶部状态栏由各页面自己的顶栏消费(OverlayTopBar 会读 statusBars)。
                // 旧代码用默认 contentWindowInsets(= systemBars)又把 innerPadding 整块
                // 加到 NavHost 上,导致每个页面顶部被补了两次状态栏高度 ——
                // 这就是「顶栏下面一大片空白」和「顶栏盖住内容」两个 bug 的共同根因。
                contentWindowInsets = WindowInsets.navigationBars,
                bottomBar = {
                    if (currentRoute in bottomRoutes) {
                        FloatingBottomBar(
                            currentRoute = currentRoute,
                            onNavigate = { route ->
                                navController.navigate(route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                        )
                    }
                },
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = "home",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    // 页面切换只做 fade:三合一(位移+缩放+透明度)在 300ms 里同时变三样,
                    // 是廉价 PPT 转场的典型特征,而且拖慢了一级页面的出现速度。
                    enterTransition = { if (motion) fadeIn(tween(150)) else EnterTransition.None },
                    exitTransition = { if (motion) fadeOut(tween(100)) else ExitTransition.None },
                    popEnterTransition = { if (motion) fadeIn(tween(150)) else EnterTransition.None },
                    popExitTransition = { if (motion) fadeOut(tween(100)) else ExitTransition.None },
                ) {
                    composable("home") {
                        HomeScreen(
                            onOpenSearch = { navController.navigate("search") },
                            onOpenGame = { navController.navigate(openGameRoute(it)) },
                            onOpenKungalLogin = { navController.navigate("kungalLogin") },
                            onOpenLibrary = { navController.navigate("library") },
                            onOpenStats = { navController.navigate("stats") },
                            uiSettings = uiSettings,
                        )
                    }
                    composable("discover") {
                        DiscoverScreen(
                            onOpenGame = { navController.navigate(openGameRoute(it)) },
                            onOpenSearch = { navController.navigate("search") },
                            onOpenCategory = { navController.navigate("category") },
                            uiSettings = uiSettings,
                        )
                    }
                    composable("downloads") { DownloadsScreen() }
                    composable("library") {
                        LibraryScreen(
                            onOpenGame = { gid, org -> navController.navigate(gameRoute(gid, org)) },
                            onOpenStats = { navController.navigate("stats") },
                            uiSettings = uiSettings,
                        )
                    }
                    composable("history") {
                        HistoryScreen(
                            onBack = { navController.popBackStack() },
                            onOpenGame = { gid -> navController.navigate(gameRoute(gid)) },
                        )
                    }
                    composable("category") {
                        CategoryScreen(
                            onOpenGame = { navController.navigate(openGameRoute(it)) },
                            uiSettings = uiSettings,
                        )
                    }
                    composable("favorites") {
                        FavoritesScreen(
                            onOpenGame = { navController.navigate(openGameRoute(it)) },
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
                            uiSettings = uiSettings,
                        )
                    }
                    composable("kungalLogin") {
                        KungalLoginScreen(onBack = { navController.popBackStack() })
                    }
                    composable("theme") {
                        ThemeSettingsScreen(
                            settings = settings,
                            uiSettings = uiSettings,
                            onBack = { navController.popBackStack() },
                        )
                    }
                    composable("search") {
                        SearchScreen(
                            onBack = { navController.popBackStack() },
                            onOpenGame = { navController.navigate(openGameRoute(it)) },
                            uiSettings = uiSettings,
                        )
                    }
                    composable(
                        route = "game/{gid}?orgName={orgName}",
                        arguments = listOf(
                            navArgument("gid") { type = NavType.LongType },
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
                            onBack = { navController.popBackStack() },
                            onOpenGame = { navController.navigate(openGameRoute(it)) },
                            uiSettings = uiSettings,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 悬浮胶囊底栏。
 *
 * 全 App **唯一**允许的 pill 形状与唯一允许的阴影(elevation 6dp) —— 别的元素都不许浮。
 * 图标 24dp,label 11sp Medium;选中态用 primaryContainer 底 + 加粗 label。
 */
@Composable
private fun FloatingBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
) {
    // 底栏必须坐在**不透明**的页面底色上,否则列表内容会从胶囊两侧的
    // 透明区域"透出来",滚动时看起来就是"白条带着内容一起动"。
    // navigationBarsPadding 让导航栏区域也被底色填满(而不是露出 Activity 的 window 背景)。
    Box(
        Modifier
            .fillMaxWidth()
            .background(pageBackground)
            .navigationBarsPadding(),
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier
                .fillMaxWidth()
                .padding(start = Sp.wide, end = Sp.wide, top = Sp.snug, bottom = Sp.item),
        ) {
            Surface(
                shape = RoundedCornerShape(percent = 50),
                color = floatingColor,
                tonalElevation = 0.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = Sp.snug),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                bottomItems.forEach { item ->
                    val selected = currentRoute == item.route
                    val interaction = androidx.compose.runtime.remember { MutableInteractionSource() }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(Radius.posterShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer
                                else Color.Transparent,
                                Radius.posterShape,
                            )
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                            ) { onNavigate(item.route) }
                            .padding(vertical = Sp.base),
                    ) {
                        BounceIcon(
                            selected = selected,
                            icon = item.icon,
                            contentDescription = item.label,
                            modifier = Modifier.size(24.dp),
                            selectedIcon = item.selectedIcon,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            item.label,
                            style = AppText.navLabel,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
            }
        }
    }
}
