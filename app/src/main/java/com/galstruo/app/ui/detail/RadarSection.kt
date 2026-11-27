package com.galstruo.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.tags.ContentTag
import com.galstruo.app.data.tags.TagGroup
import com.galstruo.app.ui.components.Badge
import com.galstruo.app.ui.components.BadgeTone
import com.galstruo.app.ui.components.SectionHeader
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 内容雷达 —— 「踩雷」这个痛点的正面回答。
 *
 * ## 为什么是"本地启发式 + 可编辑"而不是"标签库"
 * 月幕开放接口**没有 tags 字段**(实测确认)。任何依赖服务端标签的设计都是空中楼阁。
 * 所以这里的标签来自三处:
 * 1. **关键词启发**:扫简介 / 别名 / staff 职位 / 发行版信息;
 * 2. **分级字段**:`restricted` 与 `releaseLanguage` 是权威的;
 * 3. **用户手改**:加减标签写进本地库,永远覆盖引擎结果。
 *
 * 界面上刻意**不显示"置信度"这种伪精确指标**,只说"推断"并允许一键否掉。
 * 一旦某个标签被用户否掉,它会被记进 `removedTags`,**再也不会被引擎顶回来**。
 *
 * ## 雷点前置
 * 命中雷点(NTR/猎奇/致郁/暗黑/恐怖/特殊癖好)时,顶部给一条 Error 色提示条,
 * 而不是等用户滚到标签区才发现。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RadarSection(vm: GameDetailViewModel) {
    val radar = vm.radar
    var expanded by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        // ---- 雷点前置提示 ----
        if (radar.warnings.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Sp.gutter)
                    .clip(Radius.chipShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f))
                    .padding(horizontal = Sp.item, vertical = Sp.base),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.width(Sp.base))
                Column(Modifier.weight(1f)) {
                    Text(
                        "命中 ${radar.warnings.size} 个雷点:${radar.warnings.joinToString("、") { it.label }}",
                        style = AppText.rowTitle,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "来自简介与作品名的关键词推断,可能误判。点标签可以否掉",
                        style = AppText.statLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(Sp.item))
        }

        SectionHeader("内容雷达") {
            Text(
                if (expanded) "收起" else "编辑",
                style = AppText.chip,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(Radius.chipShape)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = Sp.base, vertical = Sp.tight),
            )
        }
        Spacer(Modifier.height(Sp.base))

        // ---- 已生效标签 ----
        val effective = radar.effective.sortedBy { it.group.ordinal }
        if (effective.isEmpty()) {
            Text(
                "没有识别出题材标签。可以在「编辑」里手动加几个,以后列表里就能直接看到",
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Sp.gutter),
            )
        } else {
            FlowRow(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Sp.gutter),
                horizontalArrangement = Arrangement.spacedBy(Sp.tight),
                verticalArrangement = Arrangement.spacedBy(Sp.tight),
            ) {
                effective.forEach { tag ->
                    val userSet = radar.userAdded.contains(tag)
                    Box {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Badge(tag.label, tag.tone())
                            if (userSet) {
                                Spacer(Modifier.width(2.dp))
                                Text(
                                    "·我",
                                    style = AppText.statLabel,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---- 编辑区 ----
        if (expanded) {
            Spacer(Modifier.height(Sp.item))
            Text(
                "点一下切换:蓝底 = 已标记,虚线 = 未标记。你的改动会覆盖引擎推断,并且永久保存。",
                style = AppText.statLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Sp.gutter),
            )
            Spacer(Modifier.height(Sp.base))
            // 雷点组
            TagGroupPicker("雷点", ContentTag.entries.filter { it.group == TagGroup.WARNING }, vm)
            Spacer(Modifier.height(Sp.base))
            // 题材组
            TagGroupPicker("题材", ContentTag.entries.filter { it.group == TagGroup.FLAVOR }, vm)
        }
        Spacer(Modifier.height(Sp.section))
    }
}

/** 一组标签的选择器 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagGroupPicker(label: String, tags: List<ContentTag>, vm: GameDetailViewModel) {
    Column(Modifier.padding(horizontal = Sp.gutter)) {
        Text(
            label,
            style = AppText.statLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Sp.tight))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Sp.tight),
            verticalArrangement = Arrangement.spacedBy(Sp.tight),
        ) {
            tags.forEach { tag ->
                val active = vm.radar.effective.contains(tag)
                ToggleTag(tag.label, active) { vm.toggleTag(tag) }
            }
        }
    }
}

/** 可切换标签:激活时实底 + 勾,未激活时虚线描边 */
@Composable
private fun ToggleTag(label: String, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .height(Sp.badgeHeight)
            .clip(Radius.badgeShape)
            .background(
                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                else Color.Transparent
            )
            .then(
                if (!active) {
                    Modifier.border(
                        Sp.hairline,
                        MaterialTheme.colorScheme.outlineVariant,
                        Radius.badgeShape,
                    )
                } else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = Sp.snug),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (active) Icons.Rounded.Close else Icons.Rounded.Add,
            contentDescription = null,
            modifier = Modifier.size(10.dp),
            tint = if (active) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(2.dp))
        Text(
            label,
            style = AppText.badge,
            color = if (active) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 标签 → 徽章色调(写死映射,不按名字猜色) */
private fun ContentTag.tone(): BadgeTone = when (this) {
    ContentTag.NTR, ContentTag.RYONA, ContentTag.SCATOLOGY -> BadgeTone.Error
    ContentTag.DEPRESSING, ContentTag.DARK, ContentTag.HORROR -> BadgeTone.Error
    ContentTag.PURE_LOVE, ContentTag.YURI, ContentTag.ALL_AGES -> BadgeTone.Primary
    ContentTag.ADULT -> BadgeTone.Error
    else -> BadgeTone.Neutral
}
