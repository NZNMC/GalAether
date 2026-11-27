package com.galstruo.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 徽章色调通道。**只有 4 个**,不按标签名猜色。
 *
 * 为什么不能"纯爱=粉 / NTR=红 / 汉化=绿":主色是用户自选色相(HCT 0~359),
 * 彩虹标签在任意色相下必然与主题撞色,且浅色相(黄/亮绿)会让浅字压浅底。
 * 这里所有颜色都从 colorScheme 派生 + 低 alpha 叠加,恒等于 lerp(surface, role, α),
 * 在浅深两套里都是低饱和淡色块。
 */
enum class BadgeTone {
    /** 题材类:纯爱 / 百合 / 猎奇 / 悬疑 / 日常 / 全年龄 */
    Neutral,

    /** 肯定类:汉化 / 官中 / 在玩 / 想玩 */
    Primary,

    /** 进度类:已通关 / 100% */
    Tertiary,

    /** 告警类:仅 NTR / 猎奇分级 / 18+ */
    Error,
}

/**
 * 小徽章:高 18dp、圆角 6dp(不是胶囊 —— 全 App 唯一允许 pill 的是底部导航)。
 *
 * @param text 显示文字,超过 6 汉字会省略
 * @param tone 色调通道,见 [BadgeTone]
 * @param outlined 描边式(用于 "+N" 溢出徽章)
 */
@Composable
fun Badge(
    text: String,
    tone: BadgeTone = BadgeTone.Neutral,
    modifier: Modifier = Modifier,
    outlined: Boolean = false,
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    // 深色下低 alpha 几乎不可见,必须抬高
    var alpha = if (dark) 0.16f else 0.12f

    val role: Color? = when (tone) {
        BadgeTone.Neutral -> null
        BadgeTone.Primary -> MaterialTheme.colorScheme.primary
        BadgeTone.Tertiary -> MaterialTheme.colorScheme.tertiary
        BadgeTone.Error -> MaterialTheme.colorScheme.error
    }

    // 浅色相兜底:primary/tertiary 亮度 > 0.65(黄、亮绿)时浅字压浅底,对比不足。
    // 处理:降 alpha + 文字改用 onSurfaceVariant + 加一圈 0.5 alpha 描边。
    val roleTooLight = role != null && !dark && role.luminance() > 0.65f
    if (roleTooLight) alpha = 0.10f

    val bg: Color = when {
        outlined -> Color.Transparent
        role == null -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> role.copy(alpha = alpha)
    }
    val fg: Color = when {
        role == null -> MaterialTheme.colorScheme.onSurfaceVariant
        roleTooLight -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> role
    }
    val borderColor: Color? = when {
        outlined -> MaterialTheme.colorScheme.outlineVariant
        roleTooLight -> role!!.copy(alpha = 0.5f)
        else -> null
    }

    Box(
        modifier
            // 用 clip + background 而不是 Surface:Surface 会按 elevation 对半透明色再叠一层 tint,
            // 最终颜色与上面的公式对不上。
            .height(Sp.badgeHeight)
            .widthIn(max = Sp.badgeMaxWidth)
            .clip(Radius.badgeShape)
            .background(bg)
            .then(
                if (borderColor != null) {
                    Modifier.border(Sp.hairline, borderColor, Radius.badgeShape)
                } else Modifier
            )
            .padding(horizontal = Sp.snug),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = AppText.badge,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 一行徽章:最多显示 3 枚,第 4 枚起折叠为 "+N"(描边式)。
 *
 * 高度固定 18dp,不会因标签数量变化而跳动 —— 这是列表行高可预算的前提。
 */
@Composable
fun BadgeRow(
    badges: List<Pair<String, BadgeTone>>,
    modifier: Modifier = Modifier,
    maxVisible: Int = 3,
) {
    if (badges.isEmpty()) return
    val visible = badges.take(maxVisible)
    val overflow = badges.size - visible.size
    Row(
        modifier.heightIn(min = Sp.badgeHeight).fillMaxHeight(),
        horizontalArrangement = Arrangement.spacedBy(Sp.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visible.forEach { (text, tone) -> Badge(text, tone) }
        if (overflow > 0) Badge("+$overflow", outlined = true)
    }
}
