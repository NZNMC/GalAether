package com.galstruo.app.ui.detail

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.library.SpoilerGate
import com.galstruo.app.data.library.SpoilerText
import com.galstruo.app.data.ymgal.GameDetail
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.LocalSpoilerGate
import com.galstruo.app.ui.components.NsfwTextMask
import com.galstruo.app.ui.components.SectionGap
import com.galstruo.app.ui.components.SectionHeader
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 简介 + 制作人员 + 官网链接 + 同会社作品。
 *
 * ## 剧透闸门在这里真正生效
 * 安全模式下简介只显示前 ~120 字并停在句末,后面一条「展开(含剧透)」按钮。
 * 这不是设置项藏起来就完事 —— 它必须在**读到正文的地方**出现,
 * 否则用户根本不知道自己在读被截断的东西。
 *
 * 角色信息(声优/主角配角)也受同一闸门控制:安全模式下不展开次要角色。
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun InfoSection(
    detail: GameDetail,
    orgName: String?,
    orgGames: List<GameItem>,
    onOpenGame: (GameItem) -> Unit,
    /**
     * 是否遮住简介正文。
     *
     * ## 为什么简介也要遮，而不只是封面
     * galgame 的「简介」不是剧情概述 —— 大量作品在简介里直接写
     * 成人向情节、角色关系、玩法。《网络信息内容生态治理规定》
     * 第六条把淫秽色情列为违法信息，判据落在**内容本身**，不落在它
     * 长在哪个字段里。所以未解锁时简介与封面同等处理。
     *
     * ## 什么**不**遮
     * 制作人员（剧本/原画/音乐）不遮 —— 那是人员署名，
     * 遮住它既没有合规价值，又让用户无法判断这是不是他要找的作品。
     *
     * @param nsfwMasked true 时简介区渲染遮罩而不是正文
     * @param onReveal 点遮罩的回调，见 [com.galstruo.app.ui.components.NsfwTextMask]
     */
    nsfwMasked: Boolean = false,
    onReveal: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val gate = LocalSpoilerGate.current
    var expanded by rememberSaveable(detail.gid) { mutableStateOf(false) }
    var staffExpanded by rememberSaveable(detail.gid) { mutableStateOf(false) }

    val intro = detail.introduction.orEmpty()
    val (shownText, truncated) = remember(intro, gate, expanded) {
        if (expanded || gate == SpoilerGate.FULL) intro to false
        else SpoilerText.truncate(intro, gate)
    }

    Column(Modifier.fillMaxWidth()) {
        // ---- 简介 ----
        SectionHeader("简介")
        Spacer(Modifier.height(Sp.base))
        if (nsfwMasked) {
            // 限制级 + 未解锁：连"有没有简介"都不透露，直接给遮罩。
            NsfwTextMask(
                modifier = Modifier.padding(horizontal = Sp.gutter),
                onReveal = onReveal,
            )
        } else if (intro.isBlank()) {
            Text(
                "这部作品还没有简介",
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Sp.gutter),
            )
        } else {
            Text(
                shownText,
                style = AppText.body,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = Sp.gutter),
            )
            if (truncated) {
                Spacer(Modifier.height(Sp.base))
                // ============================================================
                // ★ 修：按钮 + 一句 20+ 字的说明塞在同一个 Row 里，没有换行保护
                // ============================================================
                //
                // 「展开全文」TextButton ≈ 86dp，后面跟
                // 「安全模式已截断,避免剧透 · 可在设置里调整」共 21 个全角字 ≈ 252dp。
                // 合计 338dp > 328dp 可用宽 —— **说明文字最后一个字被裁掉**，
                // 而且 `SectionHeader` 之外这一行没有 maxLines，
                // 说明文字一旦换行就会变成两行、和按钮的垂直居中对不齐。
                //
                // 改成 FlowRow：窄屏时说明文字整体掉到按钮下一行。
                // 顺带把说明文字 `maxLines = 2 + Ellipsis` 兜底。
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.padding(horizontal = Sp.gutter),
                    horizontalArrangement = Arrangement.spacedBy(Sp.base),
                    verticalArrangement = Arrangement.spacedBy(Sp.tight),
                ) {
                    TextButton(onClick = { expanded = true }) {
                        Text("展开全文", style = AppText.chip, maxLines = 1, softWrap = false)
                    }
                    Text(
                        "安全模式已截断,避免剧透 · 可在设置里调整",
                        style = AppText.statLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // ---- 制作人员 ----
        val staff = detail.staffByJob()
        if (staff.isNotEmpty()) {
            Spacer(Modifier.height(Sp.section))
            SectionHeader("制作人员") {
                Text(
                    if (staffExpanded) "收起" else "展开",
                    style = AppText.chip,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable { staffExpanded = !staffExpanded }
                        .padding(horizontal = Sp.base, vertical = Sp.tight),
                )
            }
            Spacer(Modifier.height(Sp.base))
            val jobs = if (staffExpanded) staff else staff.entries.take(3).associate { it.key to it.value }
            Column(Modifier.padding(horizontal = Sp.gutter)) {
                jobs.forEach { (job, names) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = Sp.tight),
                    ) {
                        Text(
                            job,
                            style = AppText.meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(64.dp),
                        )
                        Text(
                            names.joinToString("、"),
                            style = AppText.meta,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // ---- 官网 / 商店链接 ----
        val websites = detail.website.orEmpty().filter { !it.link.isNullOrBlank() }
        if (websites.isNotEmpty()) {
            Spacer(Modifier.height(Sp.section))
            SectionHeader("相关链接")
            Spacer(Modifier.height(Sp.base))
            // ============================================================
            // ★ 修：这一行是「不定数量的 TextButton 并排」，没有滚动也没有换行
            // ============================================================
            //
            // 旧写法是 `Row(horizontalArrangement = spacedBy(8dp))` 里
            // `websites.forEach { TextButton(w.title) }`。
            // 一部 galgame 的官网常同时有：官网 / Steam / DLsite / Getchu / 推特 / PV
            // —— 6 个链接就是 6 个 TextButton。每个按钮宽 = 标题文字 + 24dp 内容内边距，
            // 6 个加起来轻松 500dp+，而可用宽只有 328dp。
            // 结果：**只有前 3~4 个可见，后面的直接溢出到屏幕外，完全点不到**，
            // 而且没有任何视觉提示说明"还有更多"。
            //
            // 改用 `FlowRow`：超出宽度自动换行。链接是数量不定、长度不定的集合，
            // FlowRow 是它的正确容器（ExposedDropdownMenu 那种才是定宽 Row）。
            androidx.compose.foundation.layout.FlowRow(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Sp.gutter),
                horizontalArrangement = Arrangement.spacedBy(Sp.tight),
                verticalArrangement = Arrangement.spacedBy(Sp.tight),
            ) {
                websites.forEach { w ->
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(w.link)))
                        }
                    }) {
                        Text(
                            w.title ?: "链接",
                            style = AppText.chip,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // ---- 同会社作品已移出本组件 ----
        //
        // 用户报：「同会社作品按钮展开后出现的是简介 制作人员和相关链接
        // 没有同会社作品」。
        //
        // 根因：这个组件把 简介 + 制作人员 + 链接 + 同会社作品 全塞在一起，
        // 而详情页「更多」里那行标题写的是「同会社作品」→ 展开后先看到
        // 一大段简介，得滚很久才到真正的同会社列表。
        //
        // 现在同会社作品独立成 [SameCompanySection]，
        // 每个折叠项的标题都如实描述展开后的内容。
        Spacer(Modifier.height(Sp.section))
    }
}

/** 海报圆角裁剪(避免长链 import) */
private fun Modifier.androidxClip(): Modifier = this.clip(Radius.posterShape)