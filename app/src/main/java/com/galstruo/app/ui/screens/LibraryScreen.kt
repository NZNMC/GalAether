package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galstruo.app.data.ListStyle
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.data.series.releaseSortKey
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.FilterBar
import com.galstruo.app.ui.components.FilterChipSpec
import com.galstruo.app.ui.components.GameGridCell
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.TopBarAction
import com.galstruo.app.ui.components.tallBottomInset
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.kit.springClickable
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.text.style.TextOverflow
import com.galstruo.app.ui.components.overscrollBounce

/** 库页的排序方式 */
private enum class LibrarySort(val label: String) {
    RECENT("最近活动"),
    RATING("我的评分 ↓"),
    TITLE("名称 A→Z"),
    RELEASE("发售日 ↓"),
    PLAYTIME("时长 ↓"),
    ;

    companion object {
        fun fromName(n: String?): LibrarySort =
            entries.firstOrNull { it.name == n } ?: RECENT
    }
}

/**
 * 我的游戏库 —— 本应用真正的核心页面。
 *
 * 解决「收藏和进度无处统一」这个痛点:所有玩过的游戏都在这里,
 * 一行一个,右边是状态图标,左边是封面,中间是 meta。
 *
 * 顶部 48dp 单行筛选(状态 + 排序),滚动时吸顶贴在悬浮顶栏下方。
 * 默认紧凑行(一屏 8~9 条),想封面就切网格。
 *
 * **两种列表各自是根容器**,不做"LazyColumn 里嵌 LazyVerticalGrid" ——
 * 那样内层没有虚拟化,库大了会一次性组合全部格子;
 * 而且单元格高度随屏宽与字体缩放变化,任何硬编码的行高总和都会算错。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenGame: (gid: Long, orgName: String?, title: String?) -> Unit,
    onOpenStats: () -> Unit,
    uiSettings: UiSettings,
    /**
     * 启动本地游戏。
     *
     * 由 `GalStoreApp` 提供 —— 它负责调 `EngineDispatcher.scanAndLaunch`
     * 并把失败原因用 Snackbar 告诉用户。
     *
     * 传 null 时游戏库不显示「开始游戏」按钮（详情页的库视图用得上）。
     */
    onLaunchGame: ((LibraryEntry) -> Unit)? = null,
    /**
     * 「扫描」要读写扫描文件夹列表。
     *
     * 传 null 时不显示扫描按钮（没有地方记住文件夹）。
     */
    settings: SettingsStore? = null,
) {
    val entries by LibraryStore.entries.collectAsStateWithLifecycle()

    // ============================================================
    // 自动补封面（老记录）
    // ============================================================
    //
    // ## 为什么需要
    // 旧版下载流程建库条目时没传 coverUrl，那些游戏的封面是 null，
    // 在库里显示成灰色占位块。修好下载流程只能覆盖新下载的，
    // **已经下过的老记录仍然是灰的** —— 用户会以为「功能没修好」。
    //
    // ## 怎么做
    // 进页面时检查有没有缺封面的条目，有就逐个去月幕拉详情补上。
    // 一次最多补 20 个（防抖），失败静默忽略 ——
    // 补图是锦上添花，不该因为这个让用户看到错误提示。
    //
    // ## 为什么放 LaunchedEffect(Unit) 而不是每次重组
    // 拉网络是有代价的。只在进入页面时跑一次，
    // 补完的条目会自动从「缺封面」列表里消失，不会重复请求。
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val missing = LibraryStore.gidsMissingCover().take(20)
        if (missing.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            missing.forEachIndexed { index, gid ->
                runCatching {
                    // ============================================================
                    // 这里唯一的批量循环，单独限速
                    // ============================================================
                    //
                    // ## 为什么这里要限速而别处不限
                    // 全项目的第三方请求默认**不限速**（见 ThirdPartyThrottle 类注释）——
                    // 因为正常浏览路径（详情页发 3~4 个请求）限速会把白屏拖到数秒。
                    //
                    // 但这里是**唯一真正的批量循环**：进游戏库时最多连续补 20 个封面。
                    // 这种"一次操作打出 20 个请求"的形态，才是有法律意义的
                    // 「批量获取」特征。所以只在这里加间隔。
                    //
                    // ## 为什么 200ms
                    // 20 个 × 200ms = 4 秒，分散在后台不影响用户（封面陆续出来）。
                    // 而如果完全无间隔，20 个请求会在几十毫秒内打出去，
                    // 那是明确的"机器行为"特征。
                    //
                    // ## 第一个不等待
                    // index > 0 才 delay —— 第一个立刻发，用户感知不到启动延迟。
                    if (index > 0) kotlinx.coroutines.delay(200L)

                    // 走 Repository 而不是 Api：它带缓存，
                    // 详情页刚看过的话这里直接命中，不会重复打网络。
                    val detail = com.galstruo.app.data.ymgal.YmgalRepository.detail(gid)
                    val cover = detail.mainImg
                    if (!cover.isNullOrBlank()) {
                        LibraryStore.setCoverIfMissing(gid, cover)
                    }
                }
            }
        }
    }

    var filterStatus by rememberSaveable { mutableStateOf(-1) }
    var sortName by rememberSaveable { mutableStateOf(LibrarySort.RECENT.name) }
    val sort = LibrarySort.fromName(sortName)
    var grid by rememberSaveable {
        mutableStateOf(uiSettings.listStyle == ListStyle.GRID)
    }
    // 长按/点击后要操作哪个条目 —— null 表示没弹菜单
    var actionTarget by remember { mutableStateOf<LibraryEntry?>(null) }
    // 「改成正确的游戏」弹层的对象（和操作表分开：操作表先关，再开搜索弹层）
    var rekeyTarget by remember { mutableStateOf<LibraryEntry?>(null) }

    var sortMenuOpen by remember { mutableStateOf(false) }

    // 「扫描」面板开没开
    var scanOpen by remember { mutableStateOf(false) }
    val openScan: (() -> Unit)? = if (settings != null) { { scanOpen = true } } else null

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val scrollOffset by remember {
        derivedStateOf {
            val idx = if (grid) gridState.firstVisibleItemIndex
            else listState.firstVisibleItemIndex
            val off = if (grid) gridState.firstVisibleItemScrollOffset
            else listState.firstVisibleItemScrollOffset
            if (idx > 0) 56f else (off / 3f).coerceIn(0f, 56f)
        }
    }

    val shown = remember(entries, filterStatus, sort) {
        val filtered = if (filterStatus < 0) entries else entries.filter { it.status == filterStatus }
        when (sort) {
            LibrarySort.RECENT -> filtered.sortedByDescending { maxOf(it.updatedAt, it.lastPlayedAt) }
            LibrarySort.RATING -> filtered.sortedWith(
                compareByDescending<LibraryEntry> { it.rating }.thenByDescending { it.updatedAt }
            )
            LibrarySort.TITLE -> filtered.sortedBy { it.name }
            // 发售日:用解析后的整数降序,缺日期的排最后(不能直接比字符串)
            LibrarySort.RELEASE -> filtered.sortedWith(
                compareByDescending<LibraryEntry> { releaseSortKey(it.releaseDate) == 0 }
                    .thenByDescending { releaseSortKey(it.releaseDate) }
            )
            LibrarySort.PLAYTIME -> filtered.sortedByDescending { it.playtimeMinutes }
        }
    }

    // ============================================================
    // 顶部留白怎么算（用户说"最上方有白色底"的第二层原因）
    // ============================================================
    //
    // 旧代码：
    //     val topInset = statusTop + titleBlockHeight      // 状态栏 + 68dp
    //     contentPadding(top = topInset + Sp.filterBarHeight)   // 再加 48dp
    // 而列表/网格的**第一项又是 LibraryTitleBlock**（标题）。
    //
    // 于是标题被算了两次：
    //   - topInset 里预留给它的 68dp
    //   - 它自己作为 item 占的高度
    // 结果列表开头凭空多出 68dp 空档，露出页面底色 —— 就是那"一块白"。
    //
    // 正确算法：列表只让出**状态栏**和**吸顶筛选条**的高度，
    // 标题由 item 自己占位，不要再预留。
    val statusTop = scrollTitleTopPadding()
    val topInset = statusTop
    val titleBlockHeight = 68.dp
    val bottomInset = tallBottomInset()

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        when {
            entries.isEmpty() -> Column {
                ScrollTitle(
                    title = "游戏库",
                    subtitle = "在详情页「我的记录」里选状态，游戏会出现在这里",
                    actions = {
                        if (openScan != null) {
                            SpringIconAction(
                                icon = Icons.Rounded.FolderOpen,
                                desc = "扫描游戏文件夹",
                                onClick = openScan,
                            )
                        }
                        SpringIconAction(
                            icon = Icons.Rounded.Insights,
                            desc = "数据统计",
                            onClick = onOpenStats,
                        )
                    },
                    modifier = Modifier.padding(top = statusTop),
                )
                EmptyState(
                    icon = Icons.Rounded.Favorite,
                    title = "游戏库还是空的",
                    subtitle = "在游戏详情页的「我的记录」里选一个状态,游戏就会出现在这里",
                )
            }

            grid -> LazyVerticalGrid(
                // ============================================================
                // 自适应列数（平板适配）
                // ============================================================
                //
                // 之前写死 `GridCells.Fixed(2)`：
                // - 手机上 2 列是对的（每格约 170dp，海报 3:4 刚好）
                // - 但平板上 2 列会把每格拉到 500dp+，海报巨大、一屏只看到
                //   4 部作品 —— 白扔掉大屏的信息密度
                //
                // 改成 `GridCells.Adaptive(minSize = 132.dp)`：
                // - 手机（390dp 可用）：约 2 列（390/132 ≈ 2.95 → 2~3 列）
                // - 小平板（800dp）：约 5 列
                // - 10 寸横屏（1200dp）：约 8 列
                //
                // 132dp 这个值的来由：海报是 3:4，132dp 宽的格子高 176dp，
                // 加上标题两行（32dp）≈ 210dp —— 一行能放下的最小可读尺寸。
                // 再小海报上的字就看不清了。
                columns = GridCells.Adaptive(minSize = 132.dp),
                state = gridState,
                modifier = Modifier
                    .fillMaxSize()
                    .overscrollBounce(),
                contentPadding = PaddingValues(
                    start = Sp.gutter,
                    end = Sp.gutter,
                    top = topInset + Sp.filterBarHeight,
                    bottom = bottomInset,
                ),
                horizontalArrangement = Arrangement.spacedBy(Sp.item),
                verticalArrangement = Arrangement.spacedBy(Sp.item),
            ) {
                // 标题 + 筛选条作为 grid 的第一项（跨两列）
                item(span = { GridItemSpan(maxLineSpan) }, key = "title") {
                    LibraryTitleBlock(
                        count = shown.size,
                        total = entries.size,
                        onOpenStats = onOpenStats,
                        onOpenScan = openScan,
                        modifier = Modifier.padding(bottom = Sp.item),
                    )
                }
                gridItems(shown, key = { it.gid }) { e ->
                    GameGridCell(
                        item = e.toGameItem(),
                        onClick = { actionTarget = e },
                        entry = e,
                        // ============================================================
                        // ★ 修：网格视图以前**完全没接** onLaunchGame
                        // ============================================================
                        //
                        // `LibraryScreen` 接了 `onLaunchGame` 参数、
                        // `GalStoreApp` 也认真传了一个做扫描 + Toast 的 lambda，
                        // 但网格分支这里没往下传 —— 于是用户在网格视图里
                        // **看不到任何「开始」入口**，只能切回紧凑行才能启动。
                        // 这是「用户要求本地游戏启动直接放在游戏库」这个需求
                        // 在网格模式下的实现缺失。
                        //
                        // 只有回调非 null 且这一项确实有本地文件时才传，
                        // GameGridCell 内部也会再判 `entry.canLaunch`。
                        onLaunch = onLaunchGame?.let { launch -> { launch(e) } },
                        showExtract = true,
                    )
                }
            }

            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .overscrollBounce(),
                contentPadding = PaddingValues(
                    start = Sp.base,
                    end = Sp.base,
                    top = topInset + Sp.filterBarHeight,
                    bottom = bottomInset,
                ),
            ) {
                item(key = "title") {
                    LibraryTitleBlock(
                        count = shown.size,
                        total = entries.size,
                        onOpenStats = onOpenStats,
                        onOpenScan = openScan,
                        modifier = Modifier.padding(bottom = Sp.item),
                    )
                }
                items(shown, key = { it.gid }) { e ->
                    GameListRow(
                        item = e.toGameItem(),
                        onClick = { actionTarget = e },
                        entry = e,
                        // ★ 同上：紧凑行视图也要接上启动入口。
                        // 这里以前同样漏了 —— onLaunchGame 传进来但没人用，
                        // 导致「游戏库里直接启动本地游戏」这个功能整条链路
                        // 从 UI 层就是断的（引擎、数据层都写好了，唯独按钮不存在）。
                        onLaunch = onLaunchGame?.let { launch -> { launch(e) } },
                        showExtract = true,
                    )
                    RowDivider()
                }
            }
        }

        // 吸顶筛选条：贴在状态栏 + 标题之后。
        // 注意没有背景色带 —— 它浮在内容上，靠 stickyBackground 自己遮挡。
        if (entries.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = topInset)
                    .height(Sp.filterBarHeight),
            ) {
                FilterBar(
                    chipGroups = listOf(
                        listOf(FilterChipSpec("全部 ${entries.size}", filterStatus < 0) {
                            filterStatus = -1
                        }) + PlayStatus.filterable.map { st ->
                            FilterChipSpec(
                                "${PlayStatus.label(st)} ${entries.count { it.status == st }}",
                                filterStatus == st,
                            ) { filterStatus = st }
                        }
                    ),
                    sortLabel = sort.label,
                    onSortClick = { sortMenuOpen = true },
                    onFilterClick = { grid = !grid },
                    activeFilterCount = 0,
                    stickyBackground = true,
                )
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false },
                ) {
                    LibrarySort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label, style = AppText.body) },
                            onClick = {
                                sortName = option.name
                                sortMenuOpen = false
                            },
                        )
                    }
                }
            }
        }

        // ============================================================
        // 条目操作表
        // ============================================================
        //
        // ## 为什么需要这个
        // 之前点游戏库任何一项只能"进详情页"，**没有任何办法把游戏从库里去掉**。
        // 用户在详情页改了状态之后，库里就永远留着，删不掉。
        //
        // ## 为什么点一下弹菜单而不是长按
        // 长按是隐藏手势，用户不会主动去发现（尤其这是个人应用，
        // 不会有人去读文档）。点一下弹菜单更直白。
        // 代价是多一次点击才能进详情，但菜单里第一条就是"打开详情"，
        // 所以实际路径没变长。
        // 「扫描」面板
        if (scanOpen && settings != null) {
            LibraryScanSheet(
                scanDirs = uiSettings.scanDirs,
                downloadUri = uiSettings.downloadUri,
                settings = settings,
                onDismiss = { scanOpen = false },
            )
        }

        actionTarget?.let { target ->
            androidx.compose.material3.ModalBottomSheet(
                onDismissRequest = { actionTarget = null },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(Modifier.padding(bottom = Sp.chunk)) {
                    // 标题
                    Column(Modifier.padding(horizontal = Sp.wide, vertical = Sp.item)) {
                        Text(
                            target.name,
                            style = AppText.section,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            PlayStatus.label(target.status),
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )

                    // 打开详情 —— 「未识别」条目（gid 为负数，月幕上没查到）没有详情页，不显示
                    if (target.gid > 0) {
                        SheetAction("打开详情", tint = null) {
                            actionTarget = null
                            onOpenGame(target.gid, target.orgName, target.name)
                        }
                    } else {
                        Text(
                            "这个游戏在月幕上没认出来，所以没有详情页。",
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Sp.wide, vertical = Sp.item),
                        )
                    }

                    // 认错游戏 / 没认出来：让用户自己在月幕上搜正确的那一个
                    SheetAction(
                        if (target.gid > 0) "认错了？改成正确的游戏" else "改成正确的游戏",
                        tint = MaterialTheme.colorScheme.primary,
                    ) {
                        rekeyTarget = target
                        actionTarget = null
                    }

                    // 运行方式（1.7.5，Q5=①）：只对已经关联了本地文件夹的游戏有意义
                    val sheetCtx = androidx.compose.ui.platform.LocalContext.current
                    if (!target.localPath.isNullOrBlank()) {
                        val curMode = com.galstruo.app.data.library.RunMode.normalize(target.runMode)
                        Text(
                            "运行方式（现在：" + com.galstruo.app.data.library.RunMode.label(curMode) + "）",
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(start = Sp.wide, top = Sp.item, bottom = Sp.tight),
                        )
                        com.galstruo.app.data.library.RunMode.choices.forEach { m ->
                            if (m != curMode) {
                                SheetAction(
                                    "改成「" + com.galstruo.app.data.library.RunMode.label(m) + "」 · " +
                                        com.galstruo.app.data.library.RunMode.hint(m),
                                    tint = null,
                                ) {
                                    LibraryStore.setRunMode(target.gid, m)
                                    android.widget.Toast.makeText(
                                        sheetCtx,
                                        "运行方式已改成「" + com.galstruo.app.data.library.RunMode.label(m) + "」",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                    actionTarget = null
                                }
                            }
                        }
                        // 电脑模式语言（1.7.7）：日语 / 简体中文 / 繁体中文。只在「自动」和「电脑模式」下显示
                        if (curMode == null || curMode == com.galstruo.app.data.library.RunMode.PC) {
                            val curLoc = com.galstruo.app.data.library.PcLocale.normalize(target.pcLocale)
                            Text(
                                "电脑模式语言（现在：" + com.galstruo.app.data.library.PcLocale.label(curLoc) + "）",
                                style = AppText.metaTiny,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(start = Sp.wide, top = Sp.item, bottom = Sp.tight),
                            )
                            com.galstruo.app.data.library.PcLocale.choices.forEach { loc ->
                                if (loc != curLoc) {
                                    SheetAction(
                                        "改成「" + com.galstruo.app.data.library.PcLocale.label(loc) + "」 · " +
                                            com.galstruo.app.data.library.PcLocale.hint(loc),
                                        tint = null,
                                    ) {
                                        LibraryStore.setPcLocale(target.gid, loc)
                                        android.widget.Toast.makeText(
                                            sheetCtx,
                                            "电脑模式语言已改成「" + com.galstruo.app.data.library.PcLocale.label(loc) + "」，下次启动生效",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                        actionTarget = null
                                    }
                                }
                            }
                            // 画面居中放大（1.7.7）：游戏框框不在正中间时用。默认开
                            val curCenter = target.pcCenterScale != false
                            Text(
                                "电脑模式画面（现在：" + (if (curCenter) "居中放大" else "原样显示") + "）",
                                style = AppText.metaTiny,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(start = Sp.wide, top = Sp.item, bottom = Sp.tight),
                            )
                            SheetAction(
                                if (curCenter) "改成「原样显示」 · 放大后画面不对时用这个"
                                else "改成「居中放大」 · 游戏画面不在正中间时用这个（推荐）",
                                tint = null,
                            ) {
                                LibraryStore.setPcCenterScale(target.gid, !curCenter)
                                android.widget.Toast.makeText(
                                    sheetCtx,
                                    "电脑模式画面已改成「" + (if (!curCenter) "居中放大" else "原样显示") + "」，下次启动生效（游戏里侧边菜单也能临时切换）",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                                actionTarget = null
                            }
                        }
                    }
                    // 改状态：所有可选状态列出来，当前状态标出来
                    Text(
                        "改状态",
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(start = Sp.wide, top = Sp.item, bottom = Sp.tight),
                    )
                    PlayStatus.filterable.forEach { st ->
                        if (st != target.status) {
                            SheetAction(PlayStatus.label(st), tint = null) {
                                LibraryStore.setStatus(target.gid, st, target)
                                actionTarget = null
                            }
                        }
                    }

                    Spacer(Modifier.height(Sp.base))

                    // 移除 —— 这是用户最需要的那个动作
                    SheetAction("从游戏库移除", tint = MaterialTheme.colorScheme.error) {
                        LibraryStore.remove(target.gid)
                        actionTarget = null
                    }
                }
            }
        }

        rekeyTarget?.let { t ->
            LibraryRekeySheet(target = t, onDismiss = { rekeyTarget = null })
        }
    }
}

/**
 * 操作表里的一行。
 *
 * 不用 ListItem：它自带 72dp 高 + 图标槽，在底部弹层里太占地方。
 * 这里只要一行文字 + 48dp 触控高度。
 */
@Composable
private fun SheetAction(
    label: String,
    tint: androidx.compose.ui.graphics.Color?,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .springClickable(pressScale = 0.98f, onClick = onClick)
            .padding(horizontal = Sp.wide, vertical = 14.dp)
    ) {
        Text(
            label,
            style = AppText.body,
            color = tint ?: MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 游戏库的标题块。
 *
 * 抽出来是因为 grid 和 list 两种模式都要用它 ——
 * 而且两处的顶部内边距必须一致，否则切换列表形态时标题会跳一下。
 */
@Composable
private fun LibraryTitleBlock(
    count: Int,
    total: Int,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenScan: (() -> Unit)? = null,
) {
    ScrollTitle(
        title = "游戏库",
        subtitle = if (count == total) "共 $total 部" else "$count / $total 部",
        actions = {
            if (onOpenScan != null) {
                SpringIconAction(
                    icon = Icons.Rounded.FolderOpen,
                    desc = "扫描游戏文件夹",
                    onClick = onOpenScan,
                )
            }
            SpringIconAction(
                icon = Icons.Rounded.Insights,
                desc = "数据统计",
                onClick = onOpenStats,
            )
        },
        modifier = modifier,
    )
}

/** 标题右侧的图标动作，带按压回弹 */
@Composable
private fun SpringIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(percent = 50))
            .springClickable(pressScale = 0.88f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = desc,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp),
        )
    }
}

/** 库条目 → 列表条目(列表行与网格都吃 GameItem) */
private fun LibraryEntry.toGameItem(): GameItem = GameItem(
    gid = gid,
    mainName = name,
    mainImg = coverUrl,
    releaseDate = releaseDate,
    orgName = orgName,
)
