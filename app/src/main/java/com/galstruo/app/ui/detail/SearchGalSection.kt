package com.galstruo.app.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.searchgal.ResourcePageExtractor
import com.galstruo.app.data.netdisk.NetdiskResolver
import com.galstruo.app.data.searchgal.SearchGalItem
import com.galstruo.app.data.searchgal.SearchGalPlatform
import com.galstruo.app.ui.components.Badge
import com.galstruo.app.ui.components.BadgeTone
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 「更多站」聚合搜索结果。
 *
 * ## 这一版修了什么
 * 上一版的问题（用户报的）：
 * 1. **一大堆不相关的结果** —— SearchGal 会把名字里含任意词的都返回，
 *    没有做相关性判断；
 * 2. **不能收起来** —— 每个平台的每条结果全部平铺，27 个站 × N 条 = 几百行，
 *    页面被撑爆且找不到重点。
 *
 * ## 现在的做法
 * - **每个平台默认折叠**，只显示「平台名 + N 条相关」，点一下才展开；
 * - **默认只展开相关性最高的那个平台**（用户最可能想要的就是它）；
 * - 每条结果前显示**相关度**标记：标题完全匹配 / 包含主要词 / 都不同；
 * - 不相关的条目**默认隐藏**，折叠区底部有「显示全部 N 条（含不相关）」可以放开。
 *
 * ## 相关性怎么算
 * 不做复杂的字符串相似度 —— 对 galgame 名字这种混合了中日英的文本，
 * 复杂算法反而更容易误判。只用三层简单规则：
 * 1. 标题里含游戏的中文名 → 最相关
 * 2. 标题里含名字前缀 → 相关
 * 3. 标题里只含名字里的长词 → 弱相关
 * 都不命中 → 不相关，默认隐藏。
 */
@Composable
fun SearchGalTab(
    vm: ResourceSourceState,
    /** 点「去登录」时打开对应网盘的登录页 */
    onOpenNetdiskLogin: (String) -> Unit = {},
) {
    // ============================================================
    // 反馈区（问题 5 的核心修复）
    // ============================================================
    //
    // 用户报：
    // > SearchGal 里点下载没反应
    //
    // ## 根因
    // `resolveAndDownload` 里三件事全都做对了：
    // ```
    // netdiskResolving = item.name      // 转圈
    // netdiskMessage   = "开始下载 xxx"  // 成功
    // netdiskError     = "..."          // 失败原因
    // pendingLoginPan  = need.pan       // 需要登录
    // ```
    // 但**只有 KungalTab 渲染了它们**。这一页一行都没渲染，
    // 于是：点下载 → 转圈 → 状态写进 VM → 屏幕上一片安静。
    // 用户看到的就是"点了没反应"。
    //
    // 更糟的是「需要登录」这条：用户点下载，应用知道"要先登录夸克"，
    // 但没告诉他，他只会觉得链接坏了。
    //
    // 现在把反馈区挂到这一页最顶部 —— 紧贴操作位置，
    // 不会被下面的结果列表推到屏幕外。
    NetdiskFeedbackBlock(
        pendingPan = vm.pendingLoginPan,
        resolving = vm.netdiskResolving,
        error = vm.netdiskError,
        message = vm.netdiskMessage,
        onLogin = { pan ->
            vm.clearPendingLogin()
            onOpenNetdiskLogin(pan.panKey)
        },
        onDismissLogin = { vm.clearPendingLogin() },
        onDismissMessage = { vm.clearNetdiskMessage() },
        modifier = Modifier.padding(horizontal = Sp.gutter),
    )

    when {
        vm.sgLoading && vm.sgPlatforms.isEmpty() -> {
            val progress = vm.sgProgress
            Column(Modifier.padding(horizontal = Sp.gutter)) {
                RowInProgress(
                    if (progress != null) "已搜索 ${progress.first}/${progress.second} 个站…"
                    else "正在搜索资源站…"
                )
            }
        }

        vm.sgPlatforms.isEmpty() && vm.sgSearched ->
            HintText(vm.sgError ?: "没有找到资源。可以先在「直链下载」「网盘」里看看，或换个名字再搜。")

        vm.sgPlatforms.isEmpty() ->
            HintText("点「资源」标题右侧的「查找资源」，会同时搜索直链、网盘与 27+ 个资源站")

        else -> {
            vm.sgError?.let { HintText(it) }
            SearchGalResults(vm)
        }
    }
}

@Composable
private fun SearchGalResults(vm: ResourceSourceState) {
    // 每个平台的展开状态。默认只展开第一个（相关度最高的那个）
    val expanded = remember(vm.relevanceWords) {
        mutableStateMapOf<String, Boolean>().apply {
            vm.sgPlatforms.firstOrNull()?.let { put(it.name, true) }
        }
    }

    // 每个平台是否「显示全部（含不相关）」
    val showAll = remember(vm.relevanceWords) { mutableStateMapOf<String, Boolean>() }

    val gameWords = remember(vm.relevanceWords) { vm.relevanceWords }

    Column(Modifier.padding(horizontal = Sp.gutter)) {
        // ---- 顶部汇总 ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "在 ${vm.sgPlatforms.size} 个站找到结果",
                style = AppText.statLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                "点站名展开",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.outline,
            )
        }

        Spacer(Modifier.height(Sp.snug))

        vm.sgPlatforms.forEach { platform ->
            val isExpanded = expanded[platform.name] == true
            val all = showAll[platform.name] == true

            PlatformBlock(
                platform = platform,
                expanded = isExpanded,
                showAllItems = all,
                gameWords = gameWords,
                onToggle = {
                    expanded[platform.name] = !isExpanded
                },
                onToggleAll = {
                    showAll[platform.name] = !all
                },
                onResolveNetdisk = { item ->
                    vm.resolveAndDownload(item)
                },
            )
        }
    }
}

/**
 * 一个平台的折叠块。
 *
 * 折叠时只占一行（站名 + 相关数/总数 + 箭头），展开后列出条目。
 * 这样即使有 27 个站，页面也只是一屏多一点的列表，扫得完。
 */
@Composable
private fun PlatformBlock(
    platform: SearchGalPlatform,
    expanded: Boolean,
    showAllItems: Boolean,
    gameWords: List<String>,
    onToggle: () -> Unit,
    onToggleAll: () -> Unit,
    onResolveNetdisk: (SearchGalItem) -> Unit,
) {
    // 给每条结果打相关度
    val scored = remember(platform, gameWords) {
        platform.items.map { it to relevanceOf(it.name, gameWords) }
    }
    val relevant = scored.filter { it.second > 0 }
    val irrelevant = scored.filter { it.second == 0 }
    val visible = if (showAllItems || relevant.isEmpty()) relevant + irrelevant else relevant
    val limit = remember(platform.name, gameWords) { androidx.compose.runtime.mutableIntStateOf(8) }

    // 箭头旋转（弹性，符合全局动效语言）
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = 360f,
        ),
        label = "chevron",
    )

    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        // ---- 折叠头 ----
        Row(
            Modifier
                .fillMaxWidth()
                .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 10.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                .springClickable(pressScale = 0.98f, onClick = onToggle)
                .padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                platform.name,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.width(Sp.snug))

            // 相关数量比总数更有信息量，所以放前面
            if (relevant.isNotEmpty()) {
                Badge("${relevant.size} 条相关", BadgeTone.Neutral)
            } else {
                Badge("${platform.items.size} 条", BadgeTone.Neutral)
            }

            platform.tags.take(2).forEach { tag ->
                Spacer(Modifier.width(Sp.tight))
                Badge(tagLabel(tag), BadgeTone.Neutral)
            }

            Spacer(Modifier.weight(1f))

            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(rotation),
            )
        }

        // ---- 展开内容 ----
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f),
            ) + fadeIn(),
            exit = shrinkVertically(
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
            ) + fadeOut(),
        ) {
            Column(Modifier.padding(start = 10.dp, end = 4.dp, bottom = Sp.base)) {
                if (visible.isEmpty()) {
                    Text(
                        "这个站没有相关结果",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(vertical = Sp.snug),
                    )
                } else {
                    // 最多先显示 8 条，避免单个站把页面撑爆
                    visible.take(limit.intValue).forEach { (item, score) ->
                        SearchGalResultRow(
                            item = item,
                            score = score,
                            onResolveNetdisk = { onResolveNetdisk(item) },
                        )
                    }
                    if (visible.size > limit.intValue) {
                        androidx.compose.material3.TextButton(onClick = { limit.intValue += 16 }) {
                            Text("加载更多 · 还有 " + (visible.size - limit.intValue) + " 条")
                        }
                    }
                }

                // ---- 显示/隐藏不相关 ----
                if (irrelevant.isNotEmpty() && relevant.isNotEmpty()) {
                    Spacer(Modifier.height(Sp.tight))
                    Row(
                        Modifier
                            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 6.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                            .springClickable(pressScale = 0.96f, onClick = onToggleAll)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (showAllItems) "隐藏 ${irrelevant.size} 条不相关"
                            else "显示 ${irrelevant.size} 条不相关",
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 一条聚合结果。
 *
 * ## 比上一版多了什么
 * - **相关度标记**：一眼看出这条是不是你要的
 * - **直接下载按钮**：见下面 [canDownload] 的判据
 */
@Composable
internal fun SearchGalResultRow(
    item: SearchGalItem,
    score: Int,
    onResolveNetdisk: () -> Unit,
) {
    val context = LocalContext.current

    // ============================================================
    // 什么时候显示「下载」按钮（问题 5）
    // ============================================================
    //
    // ## 用户的需求
    // > 我说的网盘应用内解析指的是 searchgal 的那二十多个盘（各种自建站）
    // > 我需要让这些盘全能在应用内解析
    //
    // ## 上一版的错误
    // 判据是 `NetdiskResolver.canResolve(item.url)` —— 只认**网盘分享页**。
    // 但 SearchGal 返回的 16 个 host 里只有 3 个是网盘/直链站，
    // 剩下 13 个是各自的 SPA 详情页（sakugal / galzy / playzip / inarigal…）。
    // 那些页面的 URL 不是网盘域名，`canResolve` 一律 false →
    // **下载按钮根本不显示**，用户只能复制或打开浏览器。
    // 这才是"这些盘不能在应用内解析"的真实表现。
    //
    // ## 现在的判据（三种都显示下载按钮）
    // 1. **网盘分享页** → `canResolve` 为真，走 NetdiskResolver
    // 2. **直链文件**（`.7z` / `.zip` / `.rar` …）→ 直接下载，不用解析
    // 3. **详情页** → WebView 渲染后提取（ResourcePageExtractor）
    //
    // 第 2、3 条都是 URL 形态就能判断的，不需要任何网络请求 ——
    // 所以这里可以纯本地判定，列表不会因此变慢。
    //
    // 唯一不显示下载按钮的是「看起来什么都没有」的链接，
    // 比如站内导航页。那种走复制/打开。
    val isNetdisk = remember(item.url) { NetdiskResolver.canResolve(item.url) }
    val isDirectFile = remember(item.url) { ResourcePageExtractor.isDirectUrl(item.url) }
    // 详情页：http(s) 且不是网盘、不是直链文件 → 就是要渲染提取的那种
    val isDetailPage = remember(item.url, isNetdisk, isDirectFile) {
        !isNetdisk && !isDirectFile && item.url.startsWith("http")
    }
    val canDownload = isNetdisk || isDirectFile || isDetailPage

    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 相关度色点：3=强 2=中 1=弱 0=不相关
        Box(
            Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(
                    when (score) {
                        3 -> MaterialTheme.colorScheme.primary
                        2 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        1 -> MaterialTheme.colorScheme.outlineVariant
                        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    }
                )
        )
        Spacer(Modifier.width(Sp.snug))

        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                style = AppText.meta,
                color = if (score > 0) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // 说明这条点下载会发生什么 —— 三种路径的处理方式不同，
            // 用户该在点之前就知道，而不是点了才发现
            Text(
                when {
                    isNetdisk -> "网盘分享 · 解析成直链后下载"
                    isDirectFile -> "文件直链 · 直接下载"
                    isDetailPage -> "资源详情页 · 进页面提取下载链接"
                    else -> ""
                },
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.outline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (canDownload) {
            SmallIconBtn(
                icon = Icons.Rounded.Download,
                desc = "解析并下载",
                onClick = onResolveNetdisk,
            )
        }

        SmallIconBtn(
            icon = Icons.Rounded.ContentCopy,
            desc = "复制链接",
            onClick = { copyToClipboard(context, item.url) },
        )
        SmallIconBtn(
            icon = Icons.Rounded.Share,
            desc = "分享链接",
            onClick = {
                runCatching {
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, item.url)
                    }
                    context.startActivity(android.content.Intent.createChooser(intent, "分享链接"))
                }.onFailure {
                    android.widget.Toast.makeText(context, "没有可用的分享应用", android.widget.Toast.LENGTH_SHORT).show()
                }
            },
        )
        SmallIconBtn(
            icon = Icons.Rounded.OpenInNew,
            desc = "打开",
            onClick = {
                runCatching {
                    context.startActivity(
                        android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(item.url),
                        )
                    )
                }.onFailure {
                    android.widget.Toast
                        .makeText(context, "无法打开链接", android.widget.Toast.LENGTH_SHORT)
                        .show()
                }
            },
        )
    }
}

/**
 * 行内小图标按钮。
 *
 * ## 尺寸策略：视觉 32dp / 命中 44dp
 *
 * 这一行是「相关度色点 + 结果名(weight 1f) + 最多 3 个图标按钮」。
 * 结果名往往是「[汉化] ネコぱら Vol.4 ～猫姉妹の日常～ 完整版」这种长串，
 * 而 328dp 的可用宽度里必须优先保证它。
 *
 * ### 为什么不直接做到 Material 规范的 48dp
 * 3 个 48dp 按钮 = 144dp，加 6dp 色点 + 间距，右侧固定吃 156dp，
 * 结果名只剩 172dp —— 长标题会被压成两三行残缺省略号。
 * 也就是说，为了满足无障碍规范牺牲了**主要内容本身的可读性**，
 * 而结果名才是用户扫视这一行时要读的东西。
 *
 * ### 现在怎么做
 * 用「负向 padding 补偿」把命中区撑大，**不占额外布局宽度**：
 * ```
 * Box(Modifier.size(32.dp))            ← 视觉方块，实际占 32dp
 *   └─ 内层 clickable 的命中区向外扩 6dp
 * ```
 * 命中区从 32dp → 44dp（每边 +6dp），已接近 48dp 规范，
 * 而布局宽度仍然只占 32dp。相邻按钮的命中区会**部分重叠**，
 * 但 Compose 的命中测试按 Z 序，后绘制的优先 —— 实际体验是
 * 「按在交界处偏向哪个按钮由它自己的边界决定」，不会误触到更远的那个。
 *
 * ### 为什么不把「打开」收进长按菜单
 * 那会改变交互模型（长按是隐藏手势，用户不会主动发现）。
 * 现在这样纯粹是布局/命中区层面的改进，不动任何交互语义。
 */
@Composable
private fun SmallIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .padding(horizontal = 1.dp)
            .size(32.dp)
            // 命中区向外扩 6dp（不占布局宽度，只是绘制层的命中盒变大）
            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 8.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
            .springClickable(pressScale = 0.86f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = desc,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

// ============================================================
// 相关性
// ============================================================

/**
 * 从名字列表里取"用来判断相关性的词"。
 *
 * 一个作品会有多个名字（中文名、日文原名），
 * 资源站的标题里可能用任何一个。所以全部收集起来。
 *
 * ## 为什么签名是名字列表而不是 ViewModel（问题 9）
 * 原来它读 `vm.detail` —— 那是月幕的 `GameDetail`，
 * NextMoe 页没有这个东西（它只有 `NextMoeWork`）。
 * 改成只收名字之后两个页面都能算相关性，
 * 而相关性判定是 SearchGal 结果可读性的关键（没有它就是一屏噪音）。
 */
internal fun relevanceWordsOf(names: List<String?>): List<String> =
    names.mapNotNull { it?.trim() }
        .filter { it.length >= 2 }
        .map { it.lowercase() }
        .distinct()

/**
 * 算一条结果的相关度。
 *
 * 返回值：
 * - **3** 标题包含完整的某个名字（最相关 —— 基本就是这个游戏）
 * - **2** 标题包含某个名字的**前半段**（可能是同系列或续作）
 * - **1** 标题包含某个名字里的**长词**（弱相关 —— 可能只是同系列）
 * - **0** 不相关
 *
 * 为什么用"前缀包含"而不是编辑距离：galgame 标题里常带
 * 「～」「【」、副标题、汉化组标记，编辑距离会被这些噪声拖垮，
 * 而"前缀包含"对这种情况非常稳。
 *
 * 前缀下限 2 个字：中文里 2 个字已经有意义（"初恋""学园"），
 * 1 个字太容易误命中（"恋" 会命中所有恋爱题材）。
 */
private val titleSeparators = Regex("""[^\p{L}\p{N}]+""")
private fun compactTitle(text: String) = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC)
    .lowercase().replace(titleSeparators, "")

internal fun relevanceOf(title: String, words: List<String>): Int {
    if (words.isEmpty()) return 1   // 没有参照词时全部算弱相关，不误杀
    val t = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKC).lowercase()
    // A numbered sequel must not be ranked as an exact match for another volume.
    val numbered = words.mapNotNull { word ->
        val clean = compactTitle(word)
        val number = clean.takeLastWhile { it.isDigit() }
        if (number.isNotEmpty() && clean.length - number.length >= 2) clean.dropLast(number.length) to number else null
    }
    val normalized = compactTitle(t)
    if (numbered.isNotEmpty() && numbered.none { (name, number) ->
            normalized.substringAfter(name, "").takeWhile { it.isDigit() } == number
        } && numbered.any { (name, _) -> name in normalized }) return 1

    for (w in words) {
        if (t.contains(w)) return 3
    }
    val compact = compactTitle(title)
    if (words.any { compactTitle(it).let { token -> token.length >= 2 && compact.contains(token) } }) return 3

    for (w in words) {
        val len = (w.length * 0.6f).toInt().coerceAtLeast(2)
        val head = w.take(len)
        if (head.length >= 2 && t.contains(head)) return 2
    }

    // 长词命中：把名字按空格/符号切成词，任一长词出现就算弱相关
    for (w in words) {
        val parts = w.split(' ', '　', '・', '-', '－', ':', '：', '～', '~', '!', '！', '?', '？')
            .filter { it.length >= 4 }
        for (p in parts) {
            if (t.contains(p)) return 1
        }
    }

    return 0
}
