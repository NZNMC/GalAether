package com.galstruo.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.nextmoe.NextMoeAnalysis
import com.galstruo.app.data.nextmoe.NextMoeRelease
import com.galstruo.app.data.nextmoe.NextMoeTag
import com.galstruo.app.data.nextmoe.NextMoeWork
import com.galstruo.app.ui.components.Badge
import com.galstruo.app.ui.components.BadgeTone
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * NextMoe 详情页的**数据分析**区块 —— 问题 9 的第二半。
 *
 * ============================================================
 * 一、这个组件在补什么
 * ============================================================
 *
 * 用户原文：
 * > 而且月幕资源页有的那些功能nextmoe也要有 如引擎显示 长篇还是短篇
 * > 有无汉化 数据分析 我的记录 我的评分 本地游戏 补丁存档攻略添加这些功能
 *
 * 用户对歧义的答复：
 * > **全部都要，数据分析用 NextMoe 字段重算**
 *
 * 月幕页的对应物是 `RadarSection` + `InfoSection` 里的若干行。
 * 那些都吃月幕的 `GameDetail`，NextMoe 页造不出来，所以这里是
 * **用 NextMoe 自己的字段重算**的一套（见 [NextMoeAnalysis] 的实测表）。
 *
 * ============================================================
 * 二、为什么有的项显示「暂无数据」
 * ============================================================
 *
 * 五项分析里，三项有真实依据，两项没有：
 *
 * | 项 | 依据 | 状态 |
 * |---|---|---|
 * | 手机可运行性 | `releases[].platform` 里有 `and`/`ios` | ✅ 事实 |
 * | 内容雷达 | 名字 + `tags[]` 关键词扫描 | ✅ 启发式（会标注）|
 * | 引擎 | `RunnerEngine` 词典命中 | ✅ 启发式（会标注）|
 * | 长短篇 | intro 空、无 staff、HLTB 非时长 | ❌ 暂无数据 |
 * | 汉化 | `releases[].language` 全空 | ❌ 暂无数据 |
 *
 * 「暂无数据」这四项**不显示成空**，而是显示成一条带原因的说明。
 *
 * ## 为什么不做成"看起来有结论"
 * 用户报过「首页显示全年龄、点进去是 R18」那类问题的本质是
 * **标注与实际不符**。在这里把"不知道"渲染成"中篇"/"生肉"是同一种错误的翻版，
 * 而且更隐蔽 —— 用户没有办法验证它是编的。
 *
 * 反过来，明确写「NextMoe 没有记录发行版语言」有两个好处：
 * 1. 用户知道这不是 bug，是这个数据源没有
 * 2. 他还能从**资源行的「汉化」标记**拿到这个信息（那是资源级、有依据的）
 *
 * ============================================================
 * 三、为什么不放在「更多」折叠里
 * ============================================================
 * 月幕页把雷达等信息折进「更多」，是因为那一页首屏已经有 hero + summary +
 * 我的记录 + 三 tab 资源区，东西太多了。
 *
 * 而 NextMoe 页的「数据分析」是用户**明确提出要的**功能（原话里逐项列了），
 * 而且一共只有 5 行、信息密度低。折起来会让用户以为没做。
 * 所以直接显示在资源区下面。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NextMoeAnalysisSection(
    work: NextMoeWork,
    tags: List<NextMoeTag>,
    releases: List<NextMoeRelease>,
) {
    // 分析是纯函数、无 IO，但仍用 remember 避免每次重组重算雷达的关键词扫描
    val runOn = remember(work.id, releases) { NextMoeAnalysis.runOnAndroid(work, releases) }
    val length = remember(work.id, tags) { NextMoeAnalysis.length(tags) }
    val chinese = remember(work.id, releases) { NextMoeAnalysis.chineseStatus(releases) }
    val engine = remember(work.id, tags) { NextMoeAnalysis.engineHint(work, tags) }
    val radar = remember(work.id, tags) { NextMoeAnalysis.radar(work, tags) }

    Column(Modifier.fillMaxWidth()) {
        Text(
            "数据分析",
            style = AppText.section,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = Sp.gutter),
        )
        Spacer(Modifier.height(Sp.base))

        Column(Modifier.padding(horizontal = Sp.gutter)) {
            AnalysisRow(
                title = "手机运行",
                finding = runOn,
                // 这一项是**事实**不是推断，所以不标"估计"
                badge = if (runOn.known) "事实" else "无数据",
                badgeTone = if (runOn.known) BadgeTone.Primary else BadgeTone.Neutral,
            )
            AnalysisRow(
                title = "引擎",
                finding = engine,
                badge = "推断",
                badgeTone = BadgeTone.Neutral,
            )
            AnalysisRow(
                title = "长短篇",
                finding = length,
                badge = if (length.known) "标签" else "无数据",
                badgeTone = BadgeTone.Neutral,
            )
            AnalysisRow(
                title = "汉化",
                finding = chinese,
                badge = if (chinese.known) "发行版" else "无数据",
                badgeTone = BadgeTone.Neutral,
            )

            // ---- 内容雷达 ----
            Spacer(Modifier.height(Sp.base))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "内容雷达",
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(76.dp),
                )
                if (radar.heuristic.isEmpty()) {
                    Text(
                        "未识别到题材倾向",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Text(
                        // 明说这是关键词命中，不是人工分类
                        "关键词命中（非人工分类）",
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            if (radar.heuristic.isNotEmpty()) {
                Spacer(Modifier.height(Sp.tight))
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Sp.tight),
                    verticalArrangement = Arrangement.spacedBy(Sp.tight),
                ) {
                    // 警告组用 Error 色调，风味组用 Neutral ——
                    // 与月幕页 RadarSection 同一套语义：
                    // 前者是用户可能想避开的内容，后者只是题材描述
                    radar.heuristic
                        .sortedBy { it.group.ordinal }
                        .forEach { tag ->
                            Badge(
                                tag.label,
                                if (tag.group == com.galstruo.app.data.tags.TagGroup.WARNING) {
                                    BadgeTone.Error
                                } else {
                                    BadgeTone.Neutral
                                },
                            )
                        }
                }
            }

            Spacer(Modifier.height(Sp.base))

            // ---- 数据来源说明 ----
            //
            // 必须写。用户看到「暂无数据」时第一反应是"没做好"，
            // 这句话告诉他"是这个数据源确实没有，不是我漏了"。
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.chip))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f))
                    .padding(horizontal = Sp.item, vertical = Sp.base),
            ) {
                Text(
                    "以上均由 NextMoe 字段推算（不是月幕数据）。" +
                        "标「无数据」的项是这个数据源没有对应字段 —— " +
                        "NextMoe 未记录发行版语言，也没有简介字数/制作人数，" +
                        "所以汉化与长短篇无法判定。" +
                        "某条资源是否汉化，请看资源行上的「汉化」标记（那是资源级信息，有依据）。",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 一行分析：标题 + 结论 + 依据标签 + 说明。
 *
 * ## 为什么结论和说明分两行
 * 结论（`安卓原生` / `暂无数据`）要一眼能看到；
 * 说明（`NextMoe 记录有 Android 发行版`）是"凭什么这么说"。
 * 挤成一行会让结论淹没在解释里。
 *
 * ## 为什么 `known = false` 时结论用 outline 色
 * 这是视觉上的**诚实标记**：有数据是正常文字色，
 * 没数据是灰色 —— 扫一眼就知道哪几项是实打实的、哪几项是空的。
 */
@Composable
private fun AnalysisRow(
    title: String,
    finding: NextMoeAnalysis.Finding,
    badge: String,
    badgeTone: BadgeTone,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Sp.tight),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            title,
            style = AppText.meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(76.dp),
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    finding.label,
                    style = AppText.rowTitle,
                    // 无数据 → 灰；有数据 → 正常
                    color = if (finding.known) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                )
                Spacer(Modifier.width(Sp.tight))
                Badge(badge, badgeTone)
            }
            if (finding.detail.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    finding.detail,
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
