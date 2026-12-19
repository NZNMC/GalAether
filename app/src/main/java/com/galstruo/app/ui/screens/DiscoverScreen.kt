package com.galstruo.app.ui.screens

import androidx.compose.material.icons.rounded.Search
import com.galstruo.app.ui.kit.SlidingTabs
import java.time.YearMonth
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.overscrollBounce
import com.galstruo.app.ui.kit.contentWidthLimit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.nextmoe.NextMoeWork
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.home.HomeViewModel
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
    onAndroid: (Boolean) -> Unit,
    onSearch: () -> Unit,
    onOpenGame: (GameItem) -> Unit,
    onOpenNextMoe: (NextMoeWork) -> Unit,
    /** 进入某个会社的作品列表 */
    onOpenHouse: (id: String, name: String) -> Unit = { _, _ -> },
    homeViewModel: HomeViewModel = viewModel(),
) {
    // 当前模式：0=时间轴 1=会社 2=随机
    var mode by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(uiSettings.nsfwAllowed) {
        homeViewModel.loadNextMoe(uiSettings.nsfwAllowed)
    }

    val allWorks = remember(homeViewModel.calendarWorks, uiSettings.nsfwAllowed) {
        homeViewModel.calendarWorks.filter { uiSettings.nsfwAllowed || !it.isAdult }
    }
    var start by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var older by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.parse(start)
    val results = remember(start, uiSettings.nsfwAllowed) {
        androidx.compose.runtime.mutableStateMapOf<YearMonth, List<GameItem>?>()
    }
    val byMonth = remember(allWorks) { allWorks.groupBy { it.releaseDate?.take(7) } }
    val target = month.minusMonths(older.toLong())
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(mode, start, older, retry, uiSettings.nsfwAllowed) {
        if (mode != 0) return@LaunchedEffect
        for (i in 0..older) {
            val requested = month.minusMonths(i.toLong())
            if (results.containsKey(requested)) continue
            results[requested] = try {
                com.galstruo.app.data.ymgal.YmgalRepository.month(requested)
                    .filter { uiSettings.nsfwAllowed || !it.restricted }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    Box(Modifier.fillMaxSize().contentWidthLimit()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().overscrollBounce(),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                bottom = com.galstruo.app.ui.components.contentBottomInset(),
            ),
        ) {
            // ---- 标题（跟着滚走，没有固定白条）----
            item(key = "header") {
                com.galstruo.app.ui.kit.ScrollTitle("发现", actions = {
                    com.galstruo.app.ui.SizedPart("搜索按钮") {
                    androidx.compose.material3.IconButton(onClick = onSearch) {
                        Icon(Icons.Rounded.Search, "搜索游戏", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    }
                })
            }
            item(key = "android") { AndroidEntrances(onAndroid) }

            // ---- 模式切换（弹性滑块）----
            item(key = "modes") {
                ModeSwitch(
                    current = mode,
                    onSelect = { mode = it },
                )
            }

            when {
                mode == 0 -> {
                    item(key = "month_selector") {
                        MonthSelector(month) {
                            start = it.toString()
                            older = 0
                        }
                    }
                    for (i in 0..older) {
                        val requested = month.minusMonths(i.toLong())
                        timelineMonth(requested, results[requested], byMonth[requested.toString()].orEmpty(), results.containsKey(requested),
                            uiSettings.showJapaneseNames, onOpenGame, onOpenNextMoe) {
                            results.remove(requested)
                            retry++
                        }
                    }
                    // 仅当列表滚到月末才加载上一月。断网且本地无记录时停在重试入口。
                    if (results.containsKey(target) && (results[target] != null || !byMonth[target.toString()].isNullOrEmpty()) && target.year > 1) item(key = "earlier_$target") {
                        Spacer(Modifier.height(1.dp))
                        LaunchedEffect(target) {
                            if (month.minusMonths(older.toLong()) == target) older++
                        }
                    }
                }
                mode == 1 -> item(key = "houses") {
                    HousesContent(works = allWorks, onOpen = onOpenNextMoe, onOpenHouse = onOpenHouse)
                }
                homeViewModel.nmLoading && allWorks.isEmpty() -> item(key = "loading") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(164.dp),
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
                            if (homeViewModel.nmError != null) "作品列表暂时无法加载" else "暂时没有内容",
                            style = AppText.body,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Sp.base))
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { homeViewModel.loadNextMoe(uiSettings.nsfwAllowed, force = true) },
                        ) { Text("重新加载") }
                    }
                }



                else -> item(key = "random") {
                    RandomContent(works = allWorks, onOpen = onOpenNextMoe)
                }
            }
        }
    }
}

@Composable
private fun ModeSwitch(current: Int, onSelect: (Int) -> Unit) = com.galstruo.app.ui.SizedPart("分类滑块") {
    val labels = listOf("发售日历", "会社", "随机推荐")
    val colors = MaterialTheme.colorScheme
    SlidingTabs(
        count = labels.size,
        current = current,
        onSelect = onSelect,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(CircleShape)
            .background(androidx.compose.ui.graphics.lerp(colors.surfaceContainer, colors.primaryContainer, 0.38f))
            .padding(horizontal = 4.dp).height(48.dp),
    ) { index, _ ->
        Text(labels[index], style = AppText.button, maxLines = 1, color = colors.onSurface)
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
            pageError = "会社加载失败，请检查网络后重试"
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
                        .height(164.dp),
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
) = com.galstruo.app.ui.SizedPart("会社列表") {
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
) = com.galstruo.app.ui.SizedPart("随机推荐") {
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
        androidx.compose.material3.TextButton(onClick = {
            filterAllAges = false
            filterChinese = false
            idx = 0
        }) { Text("清除筛选") }
        Text(
            "当前筛选条件下没有作品",
            style = AppText.meta,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(Sp.wide),
        )
        return@SizedPart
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
