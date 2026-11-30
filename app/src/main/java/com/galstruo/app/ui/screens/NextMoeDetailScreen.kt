package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.nextmoe.NextMoeApi
import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.nextmoe.WorkDetail
import com.galstruo.app.ui.components.OverlayTopBarWithBack
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.navBarTotalHeight
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp
import com.galstruo.app.ui.kit.springClickable

/**
 * NextMoe 作品详情页。
 *
 * ## 为什么不复用 GameDetailScreen
 * 两个数据源的详情结构差别太大：
 * - 月幕：单一来源，有完整简介、角色、staff
 * - NextMoe：六源对齐，有**正典标签**、**多源评分**（各自刻度）、banner、发行版本
 *
 * 硬塞进一个页面会变成一堆 `if (source == ...)`。分开更干净。
 *
 * ## 这个页面现在做了什么
 * 1. **banner 大图**打头 —— 它比竖版封面更能"一眼认出这是什么游戏"
 * 2. **标签** —— 这是 NextMoe 最有价值的部分，直接告诉你这是什么类型
 * 3. **多源评分并列** —— 分开展示，不归一化
 * 4. **发售版本** —— 平台 / 语言 / 日期
 *
 * 简介这块要说明：列表接口不返回简介，详情接口的 `intro` 字段在部分作品上
 * 也是空的（六源对齐不等于每个字段都有）。空的时候如实不显示，不编造。
 */
@Composable
fun NextMoeDetailScreen(
    workId: String,
    onBack: () -> Unit,
    /**
     * 打开月幕详情页。
     *
     * NextMoe 只负责会社和作品元数据；游戏资源、评分、系列这些
     * 都跟着月幕 gid 走，所以这里需要一条能跳到月幕详情页的通道。
     */
    onOpenYmgalGame: (com.galstruo.app.data.ymgal.GameItem) -> Unit = {},
) {
    var detail by remember(workId) { mutableStateOf<WorkDetail?>(null) }
    var loading by remember(workId) { mutableStateOf(true) }
    var error by remember(workId) { mutableStateOf<String?>(null) }
    // 重试计数器：+1 就重新触发 LaunchedEffect
    var reloadKey by remember(workId) { mutableStateOf(0) }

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

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = navBarTotalHeight),
        ) {
            item(key = "bar") {
                OverlayTopBarWithBack(
                    title = detail?.work?.title ?: "作品详情",
                    onBack = onBack,
                )
            }

            when {
                loading -> item(key = "loading") {
                    Box(
                        // 整屏居中 —— 用户要求加载动画在屏幕最中央。
                        // 之前只给 180dp 高，动画落在偏上位置，像"这里有个洞"
                        Modifier
                            .fillMaxWidth()
                            .height(420.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        com.galstruo.app.ui.components.CenteredLoading(
                            message = "正在加载作品详情…",
                            size = 52.dp,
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
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primary)
                                .springClickable(pressScale = 0.93f) {
                                    reloadKey++
                                }
                                .padding(horizontal = 20.dp, vertical = 9.dp),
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

                    // ---- banner 大图 ----
                    val hero = d.work.heroUrl
                    if (!hero.isNullOrBlank()) {
                        item(key = "hero") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Sp.gutter)
                                    .height(172.dp)
                                    .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 18.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            ) {
                                AsyncImage(
                                    model = hero,
                                    contentDescription = d.work.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }

                    // ---- 标题区 ----
                    item(key = "title") {
                        Column(Modifier.padding(horizontal = Sp.gutter, vertical = Sp.item)) {
                            Text(
                                d.work.title,
                                style = AppText.pageTitle,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            // 原名（和显示名不同才显示，避免重复）
                            if (d.work.displayName != d.work.title) {
                                Spacer(Modifier.height(Sp.tight))
                                Text(
                                    d.work.displayName,
                                    style = AppText.meta,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(Sp.base))
                            Text(
                                buildMetaLine(d),
                                style = AppText.meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // ---- 标签 ----
                    if (d.tags.isNotEmpty()) {
                        item(key = "tags") {
                            Column(Modifier.padding(horizontal = Sp.gutter)) {
                                SectionLabel("标签")
                                Spacer(Modifier.height(Sp.base))
                                FlowRowSimple(d.tags.map { it.name })
                            }
                        }
                    }

                    // ---- 多源评分 ----
                    if (d.ratings.isNotEmpty()) {
                        item(key = "ratings") {
                            Column(
                                Modifier
                                    .padding(horizontal = Sp.gutter)
                                    .padding(top = Sp.section)
                            ) {
                                SectionLabel("评分（各源刻度不同，分开看）")
                                Spacer(Modifier.height(Sp.base))
                                d.ratings.forEach { r ->
                                    // ============================================================
                                    // ★ 修：源名固定 width(110.dp)，后面各段没有 weight/overflow
                                    // ============================================================
                                    //
                                    // 旧写法：
                                    // ```
                                    // Row {
                                    //     Text(r.source, modifier = Modifier.width(110.dp))   // ← 硬宽
                                    //     Text(分数)                                           // ← 无约束
                                    //     if (count != null) Text("(N 人)")                    // ← 无约束
                                    // }
                                    // ```
                                    // 两个问题：
                                    // 1. 源名写死 110dp：短名（"VNDB"）白占 60dp，
                                    //    长名（"Bangumi 番组计划" / "ErogameScape"）超出 110dp 时
                                    //    默认 Clip → **源名被硬切**，用户不知道是哪个站的分。
                                    // 2. 后面两段无 weight 无 overflow：`Row` 里非 weight 子项
                                    //    溢出时按比例压缩，分数文字会被压到需要折行 ——
                                    //    分数是短数字（"8.6"），一旦折行就变成 "8." / "6" 竖排，
                                    //    看起来像乱码。
                                    //
                                    // 修法：源名改 `weight(1f)` 吃剩余空间（配 Ellipsis），
                                    // 分数和人数 `softWrap=false` 保证绝不折行 ——
                                    // 源名可省，数字不可省（数字才是这一行的信息）。
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 5.dp),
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
                            }
                        }
                    }

                    // ---- 发行版本 ----
                    if (d.releases.isNotEmpty()) {
                        item(key = "releases") {
                            Column(
                                Modifier
                                    .padding(horizontal = Sp.gutter)
                                    .padding(top = Sp.section)
                            ) {
                                SectionLabel("发行版本")
                                Spacer(Modifier.height(Sp.base))
                                d.releases.take(8).forEach { rel ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            rel.releaseDate ?: "—",
                                            style = AppText.metaTiny,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(88.dp),
                                        )
                                        Text(
                                            listOfNotNull(rel.platform, rel.language)
                                                .joinToString(" · ")
                                                .ifBlank { "—" },
                                            style = AppText.meta,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ---- 简介 ----
                    if (!d.intro.isNullOrBlank()) {
                        item(key = "intro") {
                            Column(
                                Modifier
                                    .padding(horizontal = Sp.gutter)
                                    .padding(top = Sp.section)
                            ) {
                                SectionLabel("简介")
                                Spacer(Modifier.height(Sp.base))
                                Text(
                                    d.intro,
                                    style = AppText.body,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    // ============================================================
                    // 游戏资源 —— 走月幕，不走 NextMoe
                    // ============================================================
                    //
                    // 用户明确要求的分工：
                    // > 只要 gal 会社用 NextMoe，游戏资源这些应该用月幕呀
                    //
                    // 所以这里不是"用 NextMoe 的数据找资源"（那条路不通：
                    // 资源在鲲galgame 上，跟着月幕 gid 走），
                    // 而是**用作品名去月幕反查**，找到就跳过去。
                    //
                    // 为什么必须这一块：用户报过
                    // > 发现页面的随机和时间轴 gal 点进去后只有介绍 没有下载那些
                    // 根因就是这个页面从头到尾没有资源入口。
                    item(key = "resources") {
                        Column(Modifier.padding(top = Sp.section)) {
                            com.galstruo.app.ui.detail.YmgalResourceBridge(
                                // 中文名优先：月幕收录的是中文语境下的名字，
                                // 用英文原名搜命中率明显低
                                searchName = d.work.localizedName?.takeIf { it.isNotBlank() }
                                    ?: d.work.displayName,
                                fallbackName = d.work.displayName,
                                onOpenYmgalGame = onOpenYmgalGame,
                            )
                        }
                    }

                    item(key = "footer") {
                        Spacer(Modifier.height(Sp.chunk))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = AppText.section,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/**
 * 简易流式布局。
 *
 * 用 `Column` + 手动分行而不是官方 `FlowRow`（它是 experimental，
 * 在不同 Compose 版本间 API 会变）。这里只需要"能换行"这一件事。
 */
@Composable
private fun FlowRowSimple(items: List<String>) {
    // 每行最多 4 个，按序号分组。简单但对标签这种短文本足够。
    val rows = remember(items) { items.chunked(4) }
    Column(verticalArrangement = Arrangement.spacedBy(Sp.snug)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Sp.snug)) {
                row.forEach { tag ->
                    Box(
                        Modifier
                            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 6.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            tag,
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** 一行元信息：发售日 · 会社 · 尺度 */
private fun buildMetaLine(d: WorkDetail): String {
    val parts = mutableListOf<String>()
    d.work.releaseDate?.let { parts.add(it) }
    d.work.companyName?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    parts.add(
        when (d.work.contentRating) {
            "r18" -> "R18"
            "sensitive" -> "敏感内容"
            else -> "全年龄"
        }
    )
    return parts.joinToString(" · ")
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
