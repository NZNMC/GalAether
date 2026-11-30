package com.galstruo.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.kungal.KungalAuth
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.local.FavoriteGame
import com.galstruo.app.data.local.FavoriteStore
import com.galstruo.app.data.local.HistoryStore
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.ErrorState
import com.galstruo.app.ui.components.ListSkeleton
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.overscrollBounce
import com.galstruo.app.ui.components.TopBarAction
import com.galstruo.app.ui.components.favoriteStarScale
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.components.overscrollBounce
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.detail.GameDetailViewModel
import com.galstruo.app.ui.detail.HeroSection
import com.galstruo.app.ui.detail.InfoSection
import com.galstruo.app.ui.detail.MyRecordSection
import com.galstruo.app.ui.detail.RadarSection
import com.galstruo.app.ui.detail.ResourceSection
import com.galstruo.app.ui.detail.SeriesSection
import com.galstruo.app.ui.detail.SummarySection
import com.galstruo.app.ui.components.CollapsibleRow
import com.galstruo.app.ui.components.MoreSectionHeader
import com.galstruo.app.ui.detail.SameCompanySection
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Alignment

/**
 * 游戏详情页。
 *
 * 结构顺序即优先级(从上往下就是用户真正关心的顺序):
 * 1. [HeroSection]   封面 + 标题(视觉锚点,但不占满一屏)
 * 2. [SummarySection] 一句话判定:能不能在手机跑 / 大概多长 / 汉化什么状态 / 健不健康
 * 3. [MyRecordSection] **我的记录** —— 状态/评分/时长/路线/备注。这是本页最私人的部分
 * 4. [RadarSection]  内容雷达(雷点前置提醒 + 标签可加减)
 * 5. [SeriesSection] 系列时间线(先玩哪一作)
 * 6. [ResourceSection] 资源三来源 + 附属资源清单(补丁/存档/攻略)
 * 7. [InfoSection]   简介(受剧透闸门控制)+ 制作人员 + 官网链接 + 同会社作品
 *
 * 拆成多个文件的理由:原文件 1343 行,任何改动都要在大段 Compose 里找位置。
 * 现在每个 Section 一个文件,各自有自己的参数,改一个不影响别的。
 */
@Composable
fun GameDetailScreen(
    gid: Long,
    orgName: String?,
    onBack: () -> Unit,
    onOpenGame: (GameItem) -> Unit,
    uiSettings: UiSettings,
    detailViewModel: GameDetailViewModel = viewModel(key = "game-$gid") {
        GameDetailViewModel(gid, orgName)
    },
    /** 打开网盘登录页（资源区发现需要登录时调用） */
    onOpenNetdiskLogin: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val detail = detailViewModel.detail
    val tasks by DownloadManager.tasks.collectAsStateWithLifecycle()
    val favorites by FavoriteStore.favorites.collectAsStateWithLifecycle()
    val isFav = favorites.any { it.gid == gid }
    val starScale = favoriteStarScale(isFav)
    val entry = detailViewModel.entry

    // 打开详情自动记浏览历史。
    // key 必须是 gid 而不是整个 detail 对象 —— detail 是 data class,
    // refresh()/recomputeLocal() 都会产生新实例,用对象当 key 会在同一次浏览里反复
    // 重写历史记录(viewedAt 被不断刷新,把这条顶到最前并挤压其它真实记录)。
    LaunchedEffect(detail?.gid) {
        detail?.let { HistoryStore.record(it.gid, it.displayName, it.coverUrl) }
    }
    // 登录鲲galgame 后回到详情页:自动升级重搜网盘资源
    val kungalUser by KungalAuth.user.collectAsStateWithLifecycle()
    LaunchedEffect(kungalUser) {
        if (kungalUser != null && detailViewModel.kungalSearched) {
            detailViewModel.searchKungal()
        }
    }
    // 离开页面时把计时器结算掉(不依赖 onDispose,因为进程可能被杀)
    var timerStarted by remember { mutableStateOf(false) }
    LaunchedEffect(entry?.timerStartedAt) {
        timerStarted = (entry?.timerStartedAt ?: 0L) != 0L
    }

    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 56f
            else (listState.firstVisibleItemScrollOffset / 3f).coerceIn(0f, 56f)
        }
    }
    val useJp = com.galstruo.app.ui.components.LocalShowJapaneseNames.current
    val barTitle = detail?.let { d ->
        if (useJp && !d.name.isNullOrBlank()) d.name.orEmpty() else d.displayName
    } ?: "游戏详情"

    Box(Modifier.fillMaxSize()) {
        when {
            detailViewModel.loading && detail == null -> Column(
                // 加载态不需要给顶栏让位 —— 多边形居中显示在整个屏幕，
                // 留那块空白反而会让人以为上方还有内容没加载出来
                Modifier.padding(top = overlayTopBarHeight()),
            ) { ListSkeleton(rows = 6) }

            detail == null && detailViewModel.error != null -> Box(
                Modifier.padding(top = overlayTopBarHeight()),
            ) {
                ErrorState(
                    message = detailViewModel.error.orEmpty(),
                    onRetry = detailViewModel::load,
                )
            }

            detail != null -> LazyColumn(
                state = listState,
                // 触底回弹 —— 用户要求上下滑动要有回弹，不要生硬
                modifier = Modifier.overscrollBounce().then(
                    // ============================================================
                    // 平板：内容限宽居中
                    // ============================================================
                    //
                    // 大屏上让正文一行铺满 1200dp 是典型的"没做适配" ——
                    // 人眼扫一行超过 ~90 个字符就会丢行，读简介会很难受。
                    //
                    // 720dp 这个值的来由：M3 规范里正文的舒适阅读宽度上限
                    // 约等于 600–720dp（约 60–75 个汉字）。取上限 720，
                    // 既不浪费屏宽，也不至于缩成手机那样窄。
                    //
                    // 注意是 `wrapContentWidth` + `align(CenterHorizontally)`：
                    // 只在**确实超过 720dp** 时收窄，手机上（390dp）不受影响。
                    Modifier
                        .wrapContentWidth()
                        .widthIn(max = 720.dp)
                        .align(Alignment.TopCenter)
                ),
                contentPadding = PaddingValues(
                    // ============================================================
                    // 这里为什么是 0 而不是 overlayTopBarHeight()
                    // ============================================================
                    //
                    // 用户报的 bug：「游戏资源详情页最上方有白条」。
                    //
                    // 根因就是这一行。`overlayTopBarHeight()` = 状态栏 + 56dp，
                    // 把它当 `contentPadding.top` 会让**列表内容整体下移一整条**，
                    // 于是屏幕顶部露出那一块没有内容的底色 —— 就是白条。
                    //
                    // 正确的做法（和项目里其他 8 个页面一致）：
                    // 内容从 y=0 开始，头图直接铺到状态栏下面，
                    // 顶栏浮在上面、滚动时才渐显。
                    top = 0.dp,
                    bottom = contentBottomInset(),
                ),
            ) {
                // ============================================================
                // 首屏顺序（"少即是多"）
                // ============================================================
                // 用户要求：简介的页面里藏特别多功能，
                // 但简介不代表没有细节没有颜色。
                //
                // 所以首屏只放"决定要不要下这部"的信息：
                //   封面+标题+会社年份 → 简介 → 我的进度 → 资源
                //
                // 其余全部折进「更多」，但每一项都带一句摘要，
                // 让人知道点开有东西 —— 这是"藏"和"缺"的区别。
                item { HeroSection(detail) }
                item { SummarySection(detailViewModel) }
                item {
                    MyRecordSection(
                        gid = gid,
                        vm = detailViewModel,
                        entry = entry,
                        onOpenLibrary = null,
                    )
                }

                // ---- 资源优先：这是用户来详情页的主要目的 ----
                item {
                    ResourceSection(
                        vm = detailViewModel,
                        tasks = tasks,
                        onOpenNetdiskLogin = onOpenNetdiskLogin,
                    )
                }

                // ---- 更多：折起的功能，每项带摘要 ----
                item(key = "more_header") {
                    MoreSectionHeader()
                }

                item(key = "more_radar") {
                    CollapsibleRow(
                        title = "内容雷达",
                        // 摘要让用户知道里面有什么。没有摘要的折叠行
                        // 等于"藏起来的东西"，用户不会点。
                        summary = buildString {
                            append("${detailViewModel.radar.effective.size} 个标签")
                            val w = detailViewModel.radar.warnings.size
                            if (w > 0) append(" · $w 个雷点")
                        },
                    ) {
                        RadarSection(vm = detailViewModel)
                    }
                }

                detailViewModel.series?.let { s ->
                    item(key = "more_series") {
                        CollapsibleRow(
                            title = "系列作品",
                            summary = "${s.title} · 共 ${s.members.size} 部",
                        ) {
                            SeriesSection(series = s, onOpenGame = onOpenGame)
                        }
                    }
                }

                // ---- 同会社作品：只放同会社作品 ----
                //
                // 用户报：「同会社作品按钮展开后出现的是简介 制作人员和相关链接
                // 没有同会社作品」。
                //
                // 之前这里调 InfoSection（简介+制作人员+链接+同会社的合集），
                // 展开后先是一大段简介，得滚很久才看到同会社。
                // 现在拆开：这一项只放 SameCompanySection。
                item(key = "more_org") {
                    CollapsibleRow(
                        title = "同会社作品",
                        summary = buildString {
                            append(orgName ?: "未知会社")
                            val n = detailViewModel.orgGames.size
                            if (n > 0) append(" · 还有 ${n} 部") else append(" · 暂无")
                        },
                    ) {
                        SameCompanySection(
                            orgName = orgName,
                            orgGames = detailViewModel.orgGames,
                            onOpenGame = onOpenGame,
                        )
                    }
                }

                // ---- 简介与制作人员：真正对应 InfoSection 的内容 ----
                //
                // 标题如实描述内容 —— 折叠项的标题和展开后的东西对不上，
                // 用户就会觉得"里面没有我要找的"。
                item(key = "more_info") {
                    CollapsibleRow(
                        title = "简介与制作人员",
                        summary = buildString {
                            val staff = detail.staffByJob()
                            append("${staff.size} 位制作人员")
                            if (!detail.website.isNullOrEmpty()) append(" · 有官网链接")
                        },
                    ) {
                        InfoSection(
                            detail = detail,
                            orgName = orgName,
                            orgGames = detailViewModel.orgGames,
                            onOpenGame = onOpenGame,
                        )
                    }
                }
            }
        }

        OverlayTopBar(
            title = barTitle,
            scrollOffset = collapse,
            showTitle = false,
            // 用户要求：gal 详情的返回 / 分享 / 收藏键应该和首页一样下滑收起。
            // 详情页没有顶栏底色，按钮是浮在封面图上的，一直挂着会持续挡住内容。
            hideOnScroll = true,
            navigationIcon = {
                com.galstruo.app.ui.components.OverlayTopBarWithBackNav(onBack)
            },
            actions = {
                TopBarAction(
                    icon = Icons.Rounded.Share,
                    contentDescription = "分享",
                ) {
                    detail?.let { d ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "${d.displayName} - 月幕Galgame: https://www.ymgal.games/GA${gid}",
                            )
                        }
                        context.startActivity(Intent.createChooser(intent, "分享游戏"))
                    }
                }
                Box(Modifier.graphicsLayer {
                    scaleX = starScale
                    scaleY = starScale
                }) {
                    TopBarAction(
                        icon = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (isFav) "取消收藏" else "收藏",
                        tint = if (isFav) {
                            androidx.compose.material3.MaterialTheme.colorScheme.primary
                        } else {
                            androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ) {
                        detail?.let { d ->
                            FavoriteStore.toggle(
                                FavoriteGame(
                                    gid = d.gid,
                                    name = d.displayName,
                                    coverUrl = d.coverUrl,
                                    releaseDate = d.releaseDate,
                                )
                            )
                        }
                    }
                }
            },        )
    }
}
