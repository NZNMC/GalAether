package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.galstruo.app.core.NsfwPolicy
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.nextmoe.NextMoeApi
import com.galstruo.app.data.nextmoe.NextMoeRating
import com.galstruo.app.data.nextmoe.NextMoeRelease
import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.nextmoe.NextMoeTag
import com.galstruo.app.data.nextmoe.WorkDetail
import com.galstruo.app.ui.components.Badge
import com.galstruo.app.ui.components.CollapsibleRow
import com.galstruo.app.ui.components.LocalShowNsfw
import com.galstruo.app.ui.components.MoreSectionHeader
import com.galstruo.app.ui.components.NsfwTextMask
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.OverlayTopBarWithBackNav
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.overscrollBounce
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.launch

/**
 * NextMoe 作品详情页 —— **排版完全照搬月幕详情页**。
 *
 * ## 用户的要求（原话）
 * > 如果月幕 galgame 没有收录这件作品，就会使用 nextmoe 资源页，
 * > 但是 nextmoe 资源页做的特别丑，使用月幕资源页的排版
 *
 * 之前这个页面的顺序是「banner 大图 → 标题 → 标签 → 多源评分 → 发售版本 →
 * 简介 → 资源」，和月幕页（[GameDetailScreen]）几乎是两套设计语言：
 * 两个页面之间跳转时，用户会明显感到"这是另一个应用"。
 *
 * ## 现在的首屏顺序（与 [GameDetailScreen] 逐项对齐）
 * ```
 * NextMoeHeroSection        封面 96×128 + 标题 + 副标题 + 徽章行（月幕 HeroSection 的复刻）
 * NextMoeSummarySection     简介（受限时换成遮罩，与月幕 InfoSection 同一策略）
 * YmgalResourceBridge       月幕反查：命中就跳走，跳走前不白查鲲galgame
 * NextMoeResourceSection    鲲galgame 直搜（只在月幕没收录时渲染）
 * MoreSectionHeader         「更多」小标题
 * CollapsibleRow 标签        折进「更多」，带摘要
 * CollapsibleRow 多源评分    折进「更多」，带摘要
 * CollapsibleRow 发售版本    折进「更多」，带摘要
 * CollapsibleRow 作品信息    折进「更多」，带摘要
 * footer                    区块间距
 * ```
 *
 * ## 「藏」和「缺」的区别
 * 标签 / 多源评分 / 发售版本是 NextMoe 相对月幕**多出来的**内容，
 * 一条都没删 —— 它们被折进「更多」，并且每一项都带一句摘要
 * （`12 个标签 · 恋爱 / 学园 / 奇幻`）。摘要不是装饰：
 * 一个只有标题的折叠行，用户不知道里面有没有东西，所以不会点，
 * 看起来就和"这个功能不存在"一样。
 *
 * ## 简介为空时不显示
 * 列表接口不返回简介，详情接口的 `intro` 在部分作品上也是空的
 * （六源对齐不等于每个字段都有）。空的时候如实不显示，不编造 ——
 * 这比显示"暂无简介"好，因为后者会让用户以为"加载失败可以重试"。
 *
 * @param onOpenYmgalGame 打开月幕详情页。资源 / 评分 / 系列都跟着月幕 gid 走，
 *   所以必须有一条能跳过去的通道。
 * @param nsfwUnlocked 是否已通过年龄确认并开启「显示限制级内容」。
 *   默认读 [LocalShowNsfw] —— 那是 [com.galstruo.app.ui.GalStoreApp] 下发的
 *   `uiSettings.nsfwAllowed`（= 想显示 **且** 本机确认过成年，见
 *   [NsfwPolicy.canShowNsfw]），不是裸的 `showNsfw`。
 * @param settings 传了才能在**本页内**完成「解锁限制级内容」。
 *   和月幕页一样：点遮罩 → 弹确认 → 留在当前页。
 *   没有它时遮罩退化为静态（宁可不给入口，也不给一个点了没反应的入口）。
 */
@Composable
fun NextMoeDetailScreen(
    workId: String,
    onBack: () -> Unit,
    onOpenYmgalGame: (com.galstruo.app.data.ymgal.GameItem) -> Unit = {},
    nsfwUnlocked: Boolean = LocalShowNsfw.current,
    settings: SettingsStore? = null,
) {
    var detail by remember(workId) { mutableStateOf<WorkDetail?>(null) }
    var loading by remember(workId) { mutableStateOf(true) }
    var error by remember(workId) { mutableStateOf<String?>(null) }
    // 重试计数器：+1 就重新触发 LaunchedEffect
    var reloadKey by remember(workId) { mutableStateOf(0) }
    // 月幕反查的状态：查过了没？查到了没？
    // 这两个变量决定要不要显示「鲲galgame 直搜」区块 ——
    // 月幕命中时它会跳走，不该再白费一次第三方请求。
    var ymgalChecked by remember(workId) { mutableStateOf(false) }
    var ymgalFound by remember(workId) { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // ---- 页内解锁（与月幕页 GameDetailScreen 完全同一套流程）----
    var showInlineNsfwConfirm by remember { mutableStateOf(false) }
    val onRevealNsfw: (() -> Unit)? = if (settings != null) {
        { showInlineNsfwConfirm = true }
    } else {
        null
    }

    LaunchedEffect(workId, reloadKey) {
        loading = true
        error = null
        val r = runCatching { NextMoeRepository.detail(workId) }
        detail = r.getOrNull()
        // ============================================================
        // 错误原因从哪来
        // ============================================================
        //
        // 用户报的 bug：
        // > 从会社页面点进会社作品再点进作品详情，一些作品会显示加载失败
        //
        // 这里原来只读 `r.exceptionOrNull()?.message`，
        // 但 `NextMoeApi.work()` 出错时是**返回 null 而不是抛异常** ——
        // 所以 exceptionOrNull() 永远是 null，error 也是 null，
        // 界面只能显示笼统的"加载失败"。
        //
        // 现在 `work()` 会把原因写进 `NextMoeApi.lastDetailError`
        // （区分"被限流了"和"网络不好"和"404"），这里读它。
        error = r.exceptionOrNull()?.message
            ?: if (r.getOrNull() == null) {
                NextMoeApi.lastDetailError ?: "加载失败"
            } else null
        loading = false
    }

    // 顶栏随滚动淡入 / 收起 —— 与月幕页同一套（详情页顶栏不垫底色，
    // 返回键浮在内容上，所以滚动时必须能收起来，否则一直挡住封面）。
    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                Sp.topBarHeight.value
            } else {
                (listState.firstVisibleItemScrollOffset / 3f)
                    .coerceIn(0f, Sp.topBarHeight.value)
            }
        }
    }

    // 限制级判据走 core 里的唯一来源（NextMoe 的 contentRating + contentLimit）
    val restricted = detail?.work?.let {
        NsfwPolicy.needsGradeMark(it.contentRating, it.contentLimit)
    } ?: false
    val masked = restricted && !nsfwUnlocked

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                // 触底回弹 —— 与月幕页一致（用户要求过上下滑动要有回弹）
                .overscrollBounce(),
            contentPadding = PaddingValues(
                // top = 0：封面自己用「屏高 1/8」留白给顶栏让位，
                // 这里再留一份就会变成月幕页修过的那条"白条"
                bottom = contentBottomInset(),
            ),
        ) {
            when {
                loading -> item(key = "loading") {
                    Box(
                        // 加载动画要在**屏幕最中央**（用户明确要求）。
                        // 用 fillParentMaxSize 而不是给一个固定高度：
                        // 固定 180dp 时动画落在偏上位置，看起来像"这里有个洞"；
                        // 写死 420dp 又会在小屏（640dp 高）上略微偏下。
                        // 填满列表可视区 + 居中，在任何屏高上都正好在屏幕中央。
                        Modifier
                            .fillParentMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        com.galstruo.app.ui.components.CenteredLoading(
                            message = "正在加载作品详情…",
                            // 52dp = Sp.chunk(32) + Sp.wide(20)，用 token 相加
                            // 而不是写死，改间距体系时会跟着走
                            size = Sp.chunk + Sp.wide,
                        )
                    }
                }

                detail == null -> item(key = "error") {
                    // ============================================================
                    // 错误态：说人话 + 给个重试按钮
                    // ============================================================
                    //
                    // 用户报「一些作品会显示加载失败」。查下来最可能的原因是
                    // NextMoe 的 30 次/分限流（会社页一次拉 100 部，
                    // 再点进作品就超了）。这种情况**重试一下通常就好了**，
                    // 所以必须给按钮，不能让用户只能干看着。
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(Sp.gutter),
                    ) {
                        Text(
                            error ?: "加载失败",
                            style = AppText.body,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(Sp.base))
                        Text(
                            // 提示重试是有效的，避免用户以为这部作品坏了
                            "如果一直失败，可能是 NextMoe 暂时限流了，过一会儿再点重试。",
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Spacer(Modifier.height(Sp.item))
                        Row(
                            Modifier
                                .clip(Radius.circle)
                                .background(MaterialTheme.colorScheme.primary)
                                .springClickable(pressScale = 0.93f) {
                                    reloadKey++
                                }
                                .padding(horizontal = Sp.wide, vertical = Sp.base),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "重试",
                                style = AppText.meta,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }

                else -> {
                    val d = detail!!

                    // ---- 1. 封面 + 标题 + 徽章行（月幕 HeroSection 的复刻）----
                    item(key = "hero") {
                        com.galstruo.app.ui.detail.NextMoeHeroSection(
                            detail = d,
                            nsfwUnlocked = nsfwUnlocked,
                            onReveal = onRevealNsfw,
                        )
                    }

                    // ---- 2. 简介 ----
                    //
                    // 限制级 + 未解锁时**不把简介交给 NextMoeSummarySection** ——
                    // 那个组件没有遮罩能力（签名只有 intro: String?），
                    // 而月幕页在这一层用的是 NsfwTextMask（见 InfoSection）。
                    // 所以这里在调用点分流：遮罩由本页给出，语义与月幕一致
                    // （"连有没有简介都不透露"）。
                    item(key = "summary") {
                        // 遮罩能力现在收在组件内部（NextMoeSummarySection
                        // 的 nsfwMasked 参数）—— 调用方只需传对参数，
                        // 不可能出现"忘了分流导致简介泄露"。
                        com.galstruo.app.ui.detail.NextMoeSummarySection(
                            intro = d.intro,
                            nsfwMasked = masked,
                            onReveal = onRevealNsfw,
                        )
                    }

                    // ============================================================
                    // 3. 游戏资源
                    // ============================================================
                    //
                    // ## 两层策略（用户确认的方案）
                    //
                    // **第一层**：先尝试走月幕（[YmgalResourceBridge]）
                    // - 月幕有收录 → 自动跳过去，用户看到月幕页完整资源
                    //   （三 tab：直链 / 鲲galgame / SearchGal + 评分 + 系列）
                    // - 月幕没收录 → 这条桥什么都不显示（不产生任何 UI）
                    //
                    // **第二层**：直接用作品名搜鲲galgame（[NextMoeResourceSection]）
                    // - 这是用户明确要求补的：「月幕找不到的 gal，
                    //   NextMoe 页没有下载界面」
                    // - 技术上成立：`KungalApi.searchResources(keyword)` 只按关键词搜，
                    //   `resourceLinks(kungalId)` 只要 kungal 自己的 id，
                    //   两条都不依赖月幕 gid
                    //
                    // ## 为什么两层都放（不是二选一）
                    // 月幕收录时跳过去体验更好（有评分/系列/多源）。
                    // 但跳转是**异步**的 —— 查询要几百毫秒，
                    // 这期间用户看到的还是 NextMoe 页。如果只等跳转，
                    // 那几百毫秒里页面下半截是空的。
                    //
                    // 所以两层同时挂：月幕那条命中就跳走（用户看不到下面），
                    // 没命中就自然露出鲲galgame 的结果。互补，不冲突。
                    item(key = "resources") {
                        Column(Modifier.padding(top = Sp.section)) {
                            com.galstruo.app.ui.detail.YmgalResourceBridge(
                                // 中文名优先：月幕收录的是中文语境下的名字，
                                // 用英文原名搜命中率明显低
                                searchName = d.work.localizedName?.takeIf { it.isNotBlank() }
                                    ?: d.work.displayName,
                                fallbackName = d.work.displayName,
                                onOpenYmgalGame = onOpenYmgalGame,
                                // 月幕命中就跳走 → 告诉下面那块别再查了
                                onResolved = { ymgalHit ->
                                    ymgalFound = ymgalHit != null
                                    ymgalChecked = true
                                },
                            )
                        }
                    }

                    // ============================================================
                    // 4. 鲲galgame 直搜 —— 只在**月幕没收录**时出现
                    // ============================================================
                    //
                    // 为什么用 `ymgalChecked && !ymgalFound` 而不是直接渲染：
                    // 月幕查询要几百毫秒。这期间如果就开始查鲲galgame，
                    // 而月幕随后命中了 → 用户被跳走，那次鲲galgame 请求白费。
                    // 更糟的是它可能触发一次**不需要的第三方请求**。
                    //
                    // 所以先等月幕的结论（ymgalChecked），确认没收录才查鲲galgame。
                    // 这个等待对用户无感 —— 月幕查询期间页面上方是加载态。
                    if (ymgalChecked && !ymgalFound) {
                        item(key = "resources_kungal") {
                            Column(Modifier.padding(top = Sp.section)) {
                                com.galstruo.app.ui.detail.NextMoeResourceSection(
                                    searchName = d.work.localizedName?.takeIf { it.isNotBlank() }
                                        ?: d.work.displayName,
                                    fallbackName = d.work.displayName,
                                    onOpenExternal = { resourceId ->
                                        // 打开鲲galgame 原页面（resourceId = 0 时进搜索页）
                                        val url = if (resourceId > 0) {
                                            "https://www.kungal.com/galgame/resource/$resourceId"
                                        } else {
                                            val kw = java.net.URLEncoder.encode(
                                                d.work.localizedName?.takeIf { it.isNotBlank() }
                                                    ?: d.work.displayName,
                                                "UTF-8",
                                            )
                                            "https://www.kungal.com/galgame/resource?keywords=$kw"
                                        }
                                        runCatching {
                                            context.startActivity(
                                                android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                    android.net.Uri.parse(url),
                                                )
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // ---- 5. 「更多」：折起的功能，每项带摘要 ----
                    //
                    // 与月幕页完全同一个结构（MoreSectionHeader + CollapsibleRow），
                    // 用的也是同一个组件 —— 不在这里另写一套折叠逻辑。
                    item(key = "more_header") {
                        MoreSectionHeader()
                    }

                    // ---- 标签 ----
                    //
                    // 这是 NextMoe 相对月幕最有价值的部分（月幕开放接口没有 tags 字段），
                    // 所以不能删，只能折起来 + 摘要。
                    if (d.tags.isNotEmpty()) {
                        item(key = "more_tags") {
                            CollapsibleRow(
                                title = "标签",
                                summary = tagsSummary(d.tags),
                            ) {
                                TagsContent(d.tags)
                            }
                        }
                    }

                    // ---- 多源评分 ----
                    if (d.ratings.isNotEmpty()) {
                        item(key = "more_ratings") {
                            CollapsibleRow(
                                title = "多源评分",
                                summary = ratingsSummary(d.ratings),
                            ) {
                                RatingsContent(d.ratings)
                            }
                        }
                    }

                    // ---- 发售版本 ----
                    if (d.releases.isNotEmpty()) {
                        item(key = "more_releases") {
                            CollapsibleRow(
                                title = "发售版本",
                                summary = releasesSummary(d.releases),
                            ) {
                                ReleasesContent(d.releases)
                            }
                        }
                    }

                    // ---- 会社 / 分级 / 媒介等元信息 ----
                    item(key = "more_info") {
                        CollapsibleRow(
                            title = "作品信息",
                            summary = infoSummary(d),
                        ) {
                            InfoContent(d)
                        }
                    }

                    item(key = "footer") {
                        Spacer(Modifier.height(Sp.chunk))
                    }
                }
            }
        }

        // 顶栏浮在内容上（不参与列表布局）—— 与月幕页一致。
        // 之前它是 LazyColumn 的第一个 item，会跟着内容滚走，
        // 而且把封面推下去，等于凭空多出一条白条。
        OverlayTopBar(
            title = detail?.work?.let { it.localizedName?.takeIf { n -> n.isNotBlank() } ?: it.displayName }
                ?: "作品详情",
            scrollOffset = collapse,
            showTitle = false,
            hideOnScroll = true,
            navigationIcon = { OverlayTopBarWithBackNav(onBack) },
        )
    }

    // ============================================================
    // 页内解锁确认（点遮罩时弹出）—— 与月幕页同一份告知
    // ============================================================
    //
    // 文本、版本号全部来自 NsfwPolicy，不在这里另写一份：
    // 告知文本是法律文件，两处各写一份就必然漂移。
    if (showInlineNsfwConfirm && settings != null) {
        AlertDialog(
            onDismissRequest = { showInlineNsfwConfirm = false },
            title = { Text("开启限制级内容前请确认") },
            text = {
                Column {
                    Text(
                        NsfwPolicy.CONFIRM_BODY,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(Sp.item))
                    Text(
                        NsfwPolicy.CONFIRM_RECORD_NOTE,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showInlineNsfwConfirm = false
                    scope.launch {
                        // 顺序与设置页 / 月幕详情页一致：先落确认记录，再开开关。
                        // 反过来会在中间态里出现"开关开了但内容不出"。
                        settings.confirmNsfwAge(NsfwPolicy.CONFIRM_VERSION)
                        settings.setShowNsfw(true)
                    }
                }) {
                    Text("我已满 18 岁，继续")
                }
            },
            dismissButton = {
                TextButton(onClick = { showInlineNsfwConfirm = false }) {
                    Text("取消")
                }
            },
        )
    }
}

// ============================================================
// 「更多」里的内容
// ============================================================
//
// 这些内容都活在 CollapsibleRow 的内容区里，而那个区已经有一层
// padding(start = Sp.item, end = Sp.gutter)（见 CollapsibleRow.kt）。
// 折叠行标题在 Sp.gutter（16dp），内容从 Sp.item（12dp）起笔 ——
// 差 4dp 会让展开后的文字比标题"探出去"一点。
// 所以下面每个内容都补一个 Sp.tight，让第一列与标题左边缘严格对齐。

/** 折叠内容与折叠行标题的左边缘对齐量（见上方说明） */
private val ContentAlign = Sp.tight

/** 标签：与月幕页「内容雷达」同一套徽章（Badge），不另画 chip */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagsContent(tags: List<NextMoeTag>) {
    FlowRow(
        Modifier
            .fillMaxWidth()
            .padding(start = ContentAlign),
        horizontalArrangement = Arrangement.spacedBy(Sp.tight),
        verticalArrangement = Arrangement.spacedBy(Sp.tight),
    ) {
        tags.forEach { tag ->
            tag.name.takeIf { it.isNotBlank() }?.let { Badge(it) }
        }
    }
}

/**
 * 多源评分。
 *
 * **不做归一化** —— VNDB 是 10 分制、ErogameScape 是 100 分制，
 * 归一化会让两个源都不认这个数。所以按原值显示，并在末尾说明这一点
 * （不说明的话用户会以为 VNDB 的 8.6 比 ErogameScape 的 86 低）。
 *
 * 布局沿用旧实现里修过的那个约束：源名 `weight(1f)` + Ellipsis 吃剩余宽度，
 * 分数与人数 `softWrap = false` 保证绝不折行 ——
 * 源名可以省，数字不能省（数字才是这一行的信息）。
 */
@Composable
private fun RatingsContent(ratings: List<NextMoeRating>) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = ContentAlign),
    ) {
        ratings.forEach { r ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = Sp.tight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    r.source,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Sp.base))
                Text(
                    r.score?.let { fmtScore(it) } ?: "—",
                    style = AppText.rowTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
                if (r.count != null) {
                    Spacer(Modifier.width(Sp.snug))
                    Text(
                        "(${r.count} 人)",
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        Spacer(Modifier.height(Sp.tight))
        Text(
            "各源刻度不同（10 分制 / 百分制），这里按原值显示，不做归一化",
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

/** 折叠区里最多列几个发售版本；超出的用一句"还有 N 个"交代，不静默丢弃 */
private const val RELEASES_PREVIEW = 8

/**
 * 发售版本：日期 · 平台 · 语言，一行一条。
 *
 * 为什么不是"日期左列 + 平台右列"的表格样式：
 * 那种样式需要一个固定宽度的日期列，而日期宽度（`2019-03-29` vs `2019`）
 * 差别很大 —— 写死宽度要么切字、要么留一大块空白。
 * 这里用单行自然拼接，信息一个不丢，也不受宽度影响。
 */
@Composable
private fun ReleasesContent(releases: List<NextMoeRelease>) {
    val shown = releases.take(RELEASES_PREVIEW)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = ContentAlign),
    ) {
        shown.forEach { rel ->
            Text(
                releaseLine(rel),
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = Sp.tight),
            )
        }
        if (releases.size > shown.size) {
            Text(
                "还有 ${releases.size - shown.size} 个版本未列出",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/** 会社 / 发售日 / 分级 / 媒介 / 原名 —— 月幕页「作品信息」那一套的对应物 */
@Composable
private fun InfoContent(d: WorkDetail) {
    val rows = buildList {
        d.work.companyName?.takeIf { it.isNotBlank() }?.let { add("会社" to it) }
        d.work.releaseDate?.takeIf { it.isNotBlank() }?.let { add("发售日" to it) }
        add("分级" to gradeLabel(d.work.contentRating, d.work.contentLimit))
        // medium 是非空 String（见 NextMoeWork），空串表示服务端没给
        d.work.medium.takeIf { it.isNotBlank() }?.let { add("媒介" to it) }
        if (d.work.displayName.isNotBlank() && d.work.displayName != d.work.localizedName) {
            add("原名" to d.work.displayName)
        }
        if (d.work.companyWorkCount > 0) {
            add("会社作品" to "共 ${d.work.companyWorkCount} 部")
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = ContentAlign),
    ) {
        rows.forEach { (label, value) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = Sp.tight),
            ) {
                Text(
                    label,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // 标签列宽 = Sp.gutter 的四倍（64dp），与月幕页
                    // InfoSection 里制作人员那一列的列宽一致。
                    // 用 token 相乘而不是写死 64.dp，改间距体系时一起跟着走。
                    modifier = Modifier.width(Sp.gutter * 4),
                )
                Text(
                    value,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 限制级 + 未解锁时的简介区：给遮罩，与月幕页 InfoSection 的处理一致 */
@Composable
private fun MaskedIntro(onReveal: (() -> Unit)?) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter)
            .padding(top = Sp.section),
    ) {
        Text(
            "简介",
            style = AppText.section,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Sp.base))
        NsfwTextMask(onReveal = onReveal)
    }
}

// ============================================================
// 摘要文案（折叠行的"里面确实有东西"证明）
// ============================================================

/** 例：`12 个标签 · 恋爱 / 学园 / 奇幻` */
private fun tagsSummary(tags: List<NextMoeTag>): String = buildString {
    append("${tags.size} 个标签")
    val head = tags.asSequence()
        .map { it.name }
        .filter { it.isNotBlank() }
        .take(3)
        .joinToString(" / ")
    if (head.isNotBlank()) append(" · ").append(head)
}

/** 例：`3 个来源 · VNDB 8.6` */
private fun ratingsSummary(ratings: List<NextMoeRating>): String = buildString {
    append("${ratings.size} 个来源")
    ratings.firstOrNull()?.let { r ->
        val score = r.score?.let { fmtScore(it) }
        if (score != null) append(" · ").append(r.source).append(' ').append(score)
    }
}

/** 例：`共 5 个版本 · 最早 2019-03-29` */
private fun releasesSummary(releases: List<NextMoeRelease>): String = buildString {
    append("共 ${releases.size} 个版本")
    // 日期是 ISO 形态（yyyy-MM-dd），字符串比较即可取最早
    releases.mapNotNull { it.releaseDate?.takeIf { d -> d.isNotBlank() } }
        .minOrNull()
        ?.let { append(" · 最早 ").append(it) }
}

/** 例：`NekoNeko Soft · R18（成人向）· 2019` */
private fun infoSummary(d: WorkDetail): String = listOfNotNull(
    d.work.companyName?.takeIf { it.isNotBlank() },
    gradeLabel(d.work.contentRating, d.work.contentLimit),
    d.work.releaseDate?.take(4)?.takeIf { it.length == 4 },
).joinToString(" · ")

/** 一个发售版本的单行形态：`2019-03-29 · PC · 日语` */
private fun releaseLine(rel: NextMoeRelease): String = buildString {
    append(rel.releaseDate?.takeIf { it.isNotBlank() } ?: "日期未知")
    val tail = listOfNotNull(
        rel.platform?.takeIf { it.isNotBlank() },
        rel.language?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    if (tail.isNotBlank()) append(" · ").append(tail)
}

/**
 * NextMoe 的分级字段转人话。
 *
 * 判据与 [NsfwPolicy.needsGradeMark] 同源（那边决定"要不要打标记"，
 * 这里决定"标记上写什么"），但**不要**把两者合并：
 * 一个是保守的展示策略，一个是如实描述事实分级。
 */
private fun gradeLabel(contentRating: String, contentLimit: String): String = when {
    contentRating.equals("r18", ignoreCase = true) -> "${NsfwPolicy.GRADE_BADGE}（成人向）"
    contentRating.equals("sensitive", ignoreCase = true) -> "敏感内容"
    contentLimit.equals("nsfw", ignoreCase = true) -> "含限制级内容"
    contentRating.equals("all_ages", ignoreCase = true) -> "全年龄"
    contentRating.isBlank() -> "分级未知"
    else -> contentRating
}

/**
 * 评分格式化。
 *
 * **不做归一化** —— VNDB 是 10 分制、ErogameScape 是 100 分制。
 * 直接把原始值按它自己的精度显示：≥20 的当百分制取整，否则一位小数。
 */
private fun fmtScore(v: Double): String {
    return if (v >= 20) v.toInt().toString() else "%.1f".format(v)
}
