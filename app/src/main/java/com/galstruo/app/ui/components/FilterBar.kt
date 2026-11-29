package com.galstruo.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 筛选 chip(高 30dp、圆角 8dp、水平 10dp)。
 *
 * 选中动效只有 100ms 的**变色** —— 首屏最常点的东西,100ms 给出"已响应"的确定感,
 * 同时不打断连续点击(带缩放/位移的动画在这里只会碍事)。
 */
@Composable
fun FilterChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(100),
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(100),
        label = "chipFg",
    )
    val border = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Box(
        modifier
            .height(Sp.chipHeight)
            .clip(Radius.chipShape)
            .background(bg)
            .border(Sp.hairline, border, Radius.chipShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = AppText.chip,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 单行吸顶筛选条(48dp):
 * `[全部][在玩][已通关]…  │ [排序当前值]  ☰(3)`
 *
 * 一行做完状态 + 排序,标签走抽屉 —— 总占用 48dp,
 * 等于一个常规 M3 筛选区(标题 + 副标题 + 间距)的一半。
 *
 * @param chipGroups 每组 chip(组间显示 1dp 竖线),通常一组状态、一组分类
 * @param sortLabel 排序 chip 显示**当前值**("评分 ↓"),不显示"排序"字样
 * @param activeFilterCount 抽屉里激活的条件数,>0 时在按钮右上角显示计数点
 */
@Composable
fun FilterBar(
    chipGroups: List<List<FilterChipSpec>>,
    sortLabel: String,
    onSortClick: () -> Unit,
    onFilterClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeFilterCount: Int = 0,
    stickyBackground: Boolean = false,
    /** 收藏页这类只需要状态 chip 的页面可以关掉排序与筛选按钮 */
    showSortAndFilter: Boolean = true,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(Sp.filterBarHeight)
            // ============================================================
            // ★ 吸顶背景 —— 不再画纯白底 + hairline
            // ============================================================
            //
            // 用户报的 bug：
            // > 游戏库界面的最上方有白色底
            //
            // 根因就是这里：`stickyBackground = true` 时会画
            //   .background(MaterialTheme.colorScheme.surface)   // 纯白
            // 再在底部加一条 outlineVariant 的 hairline。
            //
            // 在游戏库页面上，这一整条白色横贯屏幕，非常突兀 ——
            // 而且它上方还有标题区，两者叠起来就是"顶部一大块白"。
            //
            // ## 为什么不能简单删掉
            // 吸顶条**确实需要**遮挡：下面的网格滑上来时会从 chip 之间透出来，
            // 不遮的话文字会互相压着，完全没法看。
            //
            // ## 现在怎么遮
            // 用 `surfaceContainerLowest` + **90% 不透明度**，并且**不加 hairline**：
            // - 和页面底色（pageBackground 也是 surfaceContainerLowest）
            //   同色 → 视觉上"没有色块边界"，只起到遮住下面内容的作用
            // - 留 10% 透明 → 下面的封面颜色极淡地透一点上来，
            //   看起来像"一层很薄的雾"，而不是"贴了一条白纸"
            //
            // 这是项目无边框规则（v4/v5/v6）的正确做法：
            // 需要遮挡时用**同色微透**，不要用"另一种颜色 + 分隔线"。
            .background(
                if (stickyBackground) {
                    MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.90f)
                } else {
                    Color.Transparent
                }
            )
            .padding(horizontal = Sp.gutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Sp.base),
        ) {
            chipGroups.forEachIndexed { gi, group ->
                if (gi > 0) {
                    Box(
                        Modifier
                            .width(Sp.hairline)
                            .height(16.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                }
                group.forEach { chip ->
                    FilterChip(chip.label, chip.selected, onClick = chip.onClick)
                }
            }
        }
        if (showSortAndFilter) {
            Spacer(Modifier.width(Sp.base))
            FilterChip(sortLabel, selected = false, onClick = onSortClick)
            Spacer(Modifier.width(Sp.base))
            // 筛选按钮:40dp 视觉,右上角激活计数点
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(Radius.chipShape)
                        .clickable(onClick = onFilterClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.FilterList,
                        contentDescription = "筛选",
                        modifier = Modifier.size(20.dp),
                        tint = if (activeFilterCount > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                if (activeFilterCount > 0) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(14.dp)
                            .clip(Radius.circle)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$activeFilterCount",
                            style = AppText.statLabel,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        }
    }
    // 吸顶时的底部分隔线 —— **已删除**
    //
    // 用户报「游戏库界面的最上方有白色底」时，这一条 hairline 是"白条"的
    // 可见边界：上面是纯白 filterBar，下面一条灰线，构成一条完整的色带。
    //
    // 现在背景改成同色微透，分隔线就没有存在意义了 ——
    // 保留它反而会把"雾"切成一条硬边。项目无边框原则本来也禁止这种线。
}

/** 筛选 chip 的数据描述(把 onClick 挂在数据上,省掉调用方大量的 lambda 嵌套) */
data class FilterChipSpec(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/** 简单的下拉菜单式排序 chip(点击弹 DropdownMenu) */
@Composable
fun SortChipWithMenu(
    label: String,
    options: List<Pair<String, () -> Unit>>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    Box {
        FilterChip(label, selected = false, onClick = { onExpandedChange(true) })
        androidx.compose.material3.DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
        ) {
            options.forEach { (text, action) ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(text, style = AppText.body) },
                    onClick = {
                        onExpandedChange(false)
                        action()
                    },
                )
            }
        }
    }
}

/** 设置/详情里的小节标题(比 [SectionHeader] 更轻,带说明) */
@Composable
fun SettingSection(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    androidx.compose.foundation.layout.Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter, vertical = Sp.base),
    ) {
        Text(
            title,
            style = AppText.section,
            color = MaterialTheme.colorScheme.primary,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(Sp.tight))
            Text(
                subtitle,
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 圆角 14dp 的轻卡片(仅用于设置分组 / sheet 内分组,**列表不用它**) */
@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(Radius.posterShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(Sp.item),
    ) { content() }
}
