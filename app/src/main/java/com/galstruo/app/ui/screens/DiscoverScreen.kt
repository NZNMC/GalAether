package com.galstruo.app.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.kungal.KungalAuth
import com.galstruo.app.data.nextmoe.NextMoeWork
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.home.HomeViewModel
import com.galstruo.app.ui.kit.HomeHeader
import com.galstruo.app.ui.kit.navBarTotalHeight
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Motion
import com.galstruo.app.ui.theme.Sp
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight

/**
 * 发现页。
 *
 * ## 为什么重做
 * 上一版和首页是**同一套模板**：「区块标题 + 横滑列表」，只换了数据源。
 * 用户说「太同质化了」—— 这不是配色问题，是**职责没分开**：
 *
 * - 首页：消费推荐。你不选，我给你。往下滚就够。
 * - 发现页：主动探索。**你决定怎么逛**。
 *
 * ## 三种浏览模式（布局完全不同，不用横滑列表）
 * 1. **时间轴** —— 整页竖排时间线，从最新一路划到十年前。
 *    左边是年月轴，右边是作品。它能回答「这些年出了什么」。
 * 2. **会社墙** —— 2 列网格，每张卡是一个会社。
 *    封面是该社作品的拼贴，能回答「我喜欢的会社还有多少作品」。
 * 3. **随机漫游** —— 一个大卡 + 筛选 chip + 「再摇一部」。
 *    它服务于「我不想挑，给我一个」。
 *
 * ## 一个刻意的设计
 * 三种模式**都不使用横向滑动**。横向滑动是首页的语言，
 * 发现页再用一遍就等于没换。
 */
@Composable
fun DiscoverScreen(
    uiSettings: UiSettings,
    onOpenNextMoe: (NextMoeWork) -> Unit,
    /** 进入某个会社的作品列表 */
    onOpenHouse: (id: String, name: String) -> Unit = { _, _ -> },
    homeViewModel: HomeViewModel = viewModel(),
) {
    // 当前模式：0=时间轴 1=会社 2=随机
    var mode by rememberSaveable { mutableIntStateOf(0) }

    val kungalUser by KungalAuth.user.collectAsStateWithLifecycle()
    var collapse by remember { mutableStateOf(0f) }

    // 数据来自共享的 HomeViewModel —— 首页已经拉过了，这里直接复用，
    // 不重复请求（NextMoe 匿名限流很紧，省一次是一次）
    // ★ showNsfw → nsfwAllowed：拉数据的开关也必须走合并判据，
    // 否则「本机没确认成年、但 showNsfw 从备份里带过来是 true」时会去请求
    // nsfw=true 的目录，拿到限制级作品后靠下游过滤 —— 那是把门禁放在了下游。
    LaunchedEffect(uiSettings.nsfwAllowed) {
        if (!homeViewModel.nmLoaded) homeViewModel.loadNextMoe(uiSettings.nsfwAllowed)
    }

    val allWorks = remember(homeViewModel.nmRecent, homeViewModel.nmThisMonth) {
        (homeViewModel.nmThisMonth + homeViewModel.nmRecent).distinctBy { it.id }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                bottom = navBarTotalHeight,
            ),
        ) {
            // ---- 标题（跟着滚走，没有固定白条）----
            item(key = "header") {
                HomeHeader(
                    scrollOffset = collapse,
                    totalCount = allWorks.size,
                    loggedInAvatar = kungalUser?.avatar,
                    loginState = when {
                        kungalUser == null -> 0
                        kungalUser!!.id > 0 -> 1
                        else -> 2
                    },
                    onAvatarClick = {},
                    titleOverride = "发现",
                    subtitleOverride = "按时间、会社或随机浏览",
                )
            }

            // ---- 模式切换（弹性滑块）----
            item(key = "modes") {
                ModeSwitch(
                    current = mode,
                    onSelect = { mode = it },
                )
            }

            when {
                homeViewModel.nmLoading && allWorks.isEmpty() -> item(key = "loading") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(420.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        com.galstruo.app.ui.components.CenteredLoading(
                            size = 52.dp,
                        )
                    }
                }

                allWorks.isEmpty() -> item(key = "empty") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(Sp.chunk),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            homeViewModel.nmError ?: "暂时没有内容",
                            style = AppText.body,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Sp.base))
                        Text(
                            "稍后重试",
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }

                mode == 0 -> timelineContent(works = allWorks, onOpen = onOpenNextMoe)

                mode == 1 -> item(key = "houses") {
                    HousesContent(works = allWorks, onOpen = onOpenNextMoe, onOpenHouse = onOpenHouse)
                }

                else -> item(key = "random") {
                    RandomContent(works = allWorks, onOpen = onOpenNextMoe)
                }
            }
        }
    }
}

/**
 * 模式切换器。
 *
 * ## 之前为什么三个文字和按钮没对齐
 * 旧实现是：一个绝对定位的滑块（用 `offset(x = 手算宽度/3*index)`）
 * 叠在三个 `weight(1f)` 的文字上。
 *
 * 两个基准不一致：
 * - 滑块：相对**父容器**定位，但父容器有 `padding(3.dp)`，
 *   `offset` 是从 padding **内部**算的，而宽度用的是 `containerWidth / 3f`
 *   —— 那是**含 padding** 的宽度。分子分母基准不同 → 每个位置都偏 1~3dp。
 * - 文字：`weight(1f)` 自动均分，基准是 padding **内部**宽度。
 *
 * 结果就是滑块永远和文字对不齐，越靠右偏得越多。
 *
 * ## 现在怎么做
 * **不用绝对定位**。把滑块和文字放进同一个 `Row`，
 * 滑块也是 `weight(1f)` 的一员 —— 它和文字共享同一套均分逻辑，
 * 物理上不可能错位。
 *
 * 滑块靠 `animateFloatAsState` 控制透明度（移出当前格就淡出），
 * 位移交给 Compose 的布局系统。
 * 这样连"手算宽度"这个错误源都没有了。
 */
@Composable
private fun ModeSwitch(
    current: Int,
    onSelect: (Int) -> Unit,
) {
    val labels = listOf("时间轴", "会社", "随机")

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.wide, vertical = Sp.item)
            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 14.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { i, label ->
            val selected = current == i

            // 选中格的缩放：轻弹一下，不是凭空放大
            val scale by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (selected) 1f else 0.96f,
                animationSpec = Motion.slide(),
                label = "modeScale$i",
            )

            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 11.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                    // 只有选中格有底色 —— 这就是"滑块"。
                    // 因为它本身就在 weight 布局里，永远和文字同格，
                    // 不存在对不齐的可能
                    .background(
                        if (selected) MaterialTheme.colorScheme.surfaceContainerLowest
                        else androidx.compose.ui.graphics.Color.Transparent
                    )
                    .springClickable(pressScale = 0.94f) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = AppText.button,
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

/** 读取容器宽度（不用 experimental API） */
private fun Modifier.onWidthChanged(block: (Int) -> Unit): Modifier =
    this.then(
        Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            block(placeable.width)
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
    )

// ============================================================
// 模式 1：时间轴
// ============================================================

/**
 * 时间轴。
 *
 * 结构：年 → 月 → 作品。左边一条细竖线 + 月份标签。
 *
 * ## 为什么是 LazyListScope 扩展而不是 @Composable
 * 它需要往调用方的 LazyColumn 里插 `item {}`。写成普通 Composable
 * 就只能整块塞进一个 item，那样列表就完全不虚拟化了 ——
 * 一百多部作品会一次性全部组合，滚动会卡。
 *
 * ## 为什么按年分组而不是平铺
 * 平铺的列表看不出「密度」—— 2011 年只出了一部、
 * 2026 年出了二十部，平铺之后这个信息就丢了。
 */
private fun LazyListScope.timelineContent(
    works: List<NextMoeWork>,
    onOpen: (NextMoeWork) -> Unit,
) {
    val grouped = works
        .filter { !it.releaseDate.isNullOrBlank() }
        .groupBy { it.releaseDate!!.take(7) }
        .toSortedMap(compareByDescending { it })

    if (grouped.isEmpty()) {
        item(key = "tl_empty") {
            Text(
                "暂无带发售日的作品",
                style = AppText.meta,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(Sp.wide),
            )
        }
        return
    }

    var lastYear = ""
    val latestMonth = grouped.keys.firstOrNull()

    grouped.forEach { (yearMonth, items) ->
        val year = yearMonth.take(4)
        val month = yearMonth.substring(5)

        if (year != lastYear) {
            lastYear = year
            item(key = "y_$year") {
                Text(
                    year,
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(
                        start = Sp.wide,
                        top = Sp.section,
                        bottom = Sp.snug,
                    ),
                )
            }
        }

        item(key = "m_$yearMonth") {
            TimelineMonthBlock(
                monthLabel = "${month.toIntOrNull() ?: month}月",
                works = items,
                isLatest = yearMonth == latestMonth,
                onOpen = onOpen,
            )
        }
    }
}

/** 一个月的内容块（在时间轴里作为一个 item） */
@Composable
private fun TimelineMonthBlock(
    monthLabel: String,
    works: List<NextMoeWork>,
    isLatest: Boolean,
    onOpen: (NextMoeWork) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.wide)
    ) {
        // 左侧月份轴 + 竖线
        Box(
            Modifier
                .width(44.dp)
                .padding(end = Sp.item)
        ) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            )
            Text(
                monthLabel,
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = Sp.item),
            )
        }

        // 右侧作品
        Column(Modifier.weight(1f)) {
            works.forEach { w ->
                TimelineRow(
                    work = w,
                    isLatest = isLatest,
                    onClick = { onOpen(w) },
                )
            }
        }
    }
}

@Composable
private fun TimelineRow(
    work: NextMoeWork,
    isLatest: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 10.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
            .springClickable(pressScale = 0.975f, onClick = onClick)
            .padding(vertical = Sp.snug),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = work.thumbUrl,
            contentDescription = work.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(32.dp)
                .height(43.dp)
                .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 7.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Spacer(Modifier.width(Sp.item))
        Column(Modifier.weight(1f)) {
            Text(
                work.title,
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                buildString {
                    append(work.releaseDate?.takeLast(2)?.trimStart('0') ?: "?")
                    append("日 · ")
                    append(if (work.isAdult) "限制级" else "全年龄")
                    if (!work.localizedName.isNullOrBlank()) append(" · 有中文名")
                },
                style = AppText.metaTiny,
                color = if (isLatest) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
        }
    }
}

// ============================================================
// 模式 2：会社墙
// ============================================================

/**
 * 会社墙。
 *
 * ## 修了什么（用户报的三个问题）
 * 1. 「会社只有 12 个」—— 只靠已加载作品分组，数量受限于拉了几页
 * 2. 「小卡片分类出来的很慢」—— 本地分组没问题，但一屏只有一个数据源可等
 * 3. 「点进会社卡片后不出游戏」—— 之前 onClick 打开的是"该社第一部作品"
 *
 * ## 现在两个数据源合并
 * - **`/v2/catalog/companies?include=logo`** —— 完整会社名录，带 logo 和 work_count。
 *   这是主数据源，一次请求给你几百个会社。
 * - **已加载作品** —— 补充 `companyId`（名录里有 id，这里用不上）
 *
 * 之前的 `include=graph` 是**非法参数**，网关回 400 UNKNOWN_INCLUDE，
 * 所以会社列表永远是 0 条。允许的值只有 aliases / logo / intros / links。
 */
@Composable
private fun HousesContent(
    works: List<NextMoeWork>,
    onOpen: (NextMoeWork) -> Unit,
    onOpenHouse: (String, String) -> Unit,
) {
    // ---- 主数据源：会社名录 ----
    var companies by remember { mutableStateOf<List<com.galstruo.app.data.nextmoe.NextMoeCompany>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var pageError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loading = true
        pageError = null
        runCatching {
            com.galstruo.app.data.nextmoe.NextMoeRepository.companiesPage(limit = 100)
        }.onSuccess {
            companies = it
            if (it.isEmpty()) pageError = "NextMoe 没有返回会社数据"
        }.onFailure {
            pageError = it.message ?: "会社数据加载失败"
        }
        loading = false
    }

    // ---- 补充：从已加载作品里拿 logo（名录没给时兜底）----
    val logoByCompany = remember(works) {
        works.filter { !it.companyName.isNullOrBlank() && !it.companyLogoUrl.isNullOrBlank() }
            .associate { it.companyName!! to it.companyLogoUrl!! }
    }

    val sorted = remember(companies, logoByCompany) {
        companies.sortedByDescending { it.workCount }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.wide)
    ) {
        when {
            loading && sorted.isEmpty() -> {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    com.galstruo.app.ui.components.CenteredLoading(size = 52.dp)
                }
            }

            sorted.isEmpty() -> {
                Text(
                    pageError ?: "没有会社数据",
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(Sp.item),
                )
            }

            else -> {
                Text(
                    "共 ${sorted.size} 个会社 · 按作品数排序",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(bottom = Sp.item),
                )

                sorted.forEach { c ->
                    HouseRow(
                        name = c.localizedName?.takeIf { it.isNotBlank() } ?: c.name,
                        logoUrl = c.logoUrl ?: logoByCompany[c.name],
                        workCount = c.workCount,
                        onClick = { onOpenHouse(c.id, c.localizedName?.takeIf { it.isNotBlank() } ?: c.name) },
                    )
                }
            }
        }
    }
}

/**
 * 会社行。
 *
 * ## 为什么从"卡片"改成"行"
 * 用户说小卡片丑、生硬。根本原因是 2 列网格里每格只有 110dp 宽，
 * 装不下 logo + 名称 + 作品数，只能把文字压在封面图上，视觉上很挤。
 *
 * 改成整行之后：logo 有 44dp 圆形容器（不糊）、文字分两行（有呼吸空间）、
 * 整行 72dp 高与列表项一致。会社有几百个，列表比网格更适合看长名单。
 */
@Composable
private fun HouseRow(
    name: String,
    logoUrl: String?,
    workCount: Int,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 14.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
            .springClickable(pressScale = 0.97f, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (!logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = logoUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(7.dp),
                )
            } else {
                Text(
                    name.take(1),
                    style = AppText.section,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.width(Sp.item))

        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (workCount > 0) "$workCount 部作品" else "作品数未知",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Icon(
            androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

// ============================================================
// 模式 3：随机漫游
// ============================================================

@Composable
private fun RandomContent(
    works: List<NextMoeWork>,
    onOpen: (NextMoeWork) -> Unit,
) {
    var filterAllAges by rememberSaveable { mutableStateOf(false) }
    var filterChinese by rememberSaveable { mutableStateOf(false) }
    var idx by rememberSaveable { mutableIntStateOf(0) }

    val pool = remember(works, filterAllAges, filterChinese) {
        works.filter { w ->
            (!filterAllAges || !w.isAdult) &&
                (!filterChinese || !w.localizedName.isNullOrBlank())
        }
    }

    if (pool.isEmpty()) {
        Text(
            "当前筛选条件下没有作品",
            style = AppText.meta,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(Sp.wide),
        )
        return
    }

    val current = pool[idx.coerceIn(0, pool.lastIndex)]

    Column(Modifier.padding(horizontal = Sp.wide)) {
        // ---- 筛选 ----
        Row(horizontalArrangement = Arrangement.spacedBy(Sp.snug)) {
            FilterChip("全年龄", filterAllAges) {
                filterAllAges = !filterAllAges
                idx = 0
            }
            FilterChip("有中文名", filterChinese) {
                filterChinese = !filterChinese
                idx = 0
            }
        }

        Spacer(Modifier.height(Sp.item))

        // ---- 大卡 ----
        Box(
            Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 21.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                .springClickable(pressScale = 0.965f) { onOpen(current) }
        ) {
            AsyncImage(
                model = current.heroUrl,
                contentDescription = current.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // 底部渐变保证文字可读
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.3f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.78f),
                        )
                    )
            )
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(Sp.gutter)
            ) {
                Text(
                    "这次摇到",
                    style = AppText.metaTiny,
                    color = Color.White.copy(alpha = 0.75f),
                )
                Spacer(Modifier.height(Sp.tight))
                Text(
                    current.title,
                    style = AppText.section,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(Sp.tight))
                Text(
                    buildString {
                        current.releaseYear?.let { append("$it 年 · ") }
                        current.companyName?.let { append("$it · ") }
                        append(if (current.isAdult) "限制级" else "全年龄")
                    },
                    style = AppText.metaTiny,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }

        Spacer(Modifier.height(Sp.item))

        // ---- 再摇一部 ----
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary)
                .springClickable(pressScale = 0.95f) {
                    // 随机但避免连续两次同一部
                    if (pool.size > 1) {
                        var next = idx
                        while (next == idx) next = (0 until pool.size).random()
                        idx = next
                    }
                }
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "再摇一部",
                style = AppText.button,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }

        Spacer(Modifier.height(Sp.section))
    }
}

@Composable
private fun FilterChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    // ★ 修：加 text 的 maxLines/softWrap。
    // 这个 chip 高度写死 30dp、没有 padding 兜底，
    // 一旦 label 是长词（如「模拟器可用」），默认 softWrap 会把文字折成两行
    // → 两行文字在 30dp 高的容器里被**纵向裁掉一半**（下半截不可见）。
    // 显式 `maxLines = 1` 让它永不折行，超长时由父 Row 处理（调用方多是 LazyRow/Row）。
    Box(
        Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(50))
            .background(
                if (active) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .springClickable(pressScale = 0.92f, onClick = onClick)
            .padding(horizontal = Sp.item),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = AppText.chip,
            color = if (active) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            softWrap = false,
        )
    }
}
