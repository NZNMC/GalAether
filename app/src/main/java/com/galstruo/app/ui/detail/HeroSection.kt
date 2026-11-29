package com.galstruo.app.ui.detail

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
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.library.ChineseStatusEngine
import com.galstruo.app.data.library.LengthBucket
import com.galstruo.app.data.library.RunOnAndroid
import com.galstruo.app.data.ymgal.GameDetail
import com.galstruo.app.ui.components.Badge
import com.galstruo.app.ui.components.BadgeTone
import com.galstruo.app.ui.components.LocalShowJapaneseNames
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 详情页顶部:封面 + 标题 + 关键徽章。
 *
 * **刻意不做满屏 hero**:1.6 宽高比的大图在 360dp 屏上要吃掉 225dp 高度,
 * 等于把"我的记录"和"雷点提醒"推到第一屏之外。这里用左侧小封面 + 右侧文字,
 * 高度 132dp,信息量更大。
 */
@Composable
fun HeroSection(detail: GameDetail) {
    val useJp = LocalShowJapaneseNames.current
    val mainTitle = if (useJp && !detail.name.isNullOrBlank()) detail.name.orEmpty()
    else detail.displayName
    val subTitle = if (useJp) detail.displayName else detail.name.orEmpty()
    val chinese = remember(detail) { ChineseStatusEngine.infer(detail) }

    Row(
        Modifier
            .fillMaxWidth()
            // ============================================================
            // 顶部留白 = 屏幕高度的 1/8
            // ============================================================
            //
            // 用户要求：
            // > 从首页点进去的 gal 详情，gal 封面上面应该留手机屏幕八分之一的空
            //
            // 为什么是 1/8 而不是固定 dp：
            // 详情页没有顶栏底色（之前那轮按用户要求去掉了白底），
            // 顶栏的返回/收藏按钮是浮在内容上的。如果封面直接贴到屏幕顶端，
            // 那排按钮就会压在封面图上 —— 视觉上很挤，而且按钮的
            // 半透明圆底和封面图案叠在一起会显脏。
            //
            // 1/8 屏高（在 1080×2400 的机器上约 300px ≈ 100dp）刚好让
            // 状态栏 + 顶栏那一整条落在空白区里，封面从顶栏下面开始。
            //
            // 用屏幕比例而不是固定 dp，是因为不同机器状态栏高度差很多
            // （刘海屏 vs 打孔屏），按比例才能在各种机器上都留够。
            .padding(
                top = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp / 8,
            )
            .padding(horizontal = Sp.gutter, vertical = Sp.item),
    ) {
        AsyncImage(
            model = detail.coverUrl,
            contentDescription = detail.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(96.dp)
                .height(128.dp)
                .clip(Radius.posterShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Spacer(Modifier.width(Sp.item))
        Column(Modifier.weight(1f)) {
            Text(
                mainTitle,
                style = AppText.pageTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (subTitle.isNotBlank() && subTitle != mainTitle) {
                Spacer(Modifier.height(Sp.tight))
                Text(
                    subTitle,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(Sp.base))
            // 徽章行:限制级 -> 汉化 -> 平台。用 FlowRow 允许换行,但最多两行
            Row(
                horizontalArrangement = Arrangement.spacedBy(Sp.tight),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (detail.restricted) {
                    Badge("18+", BadgeTone.Error)
                }
                if (chinese != com.galstruo.app.data.library.ChineseStatus.NONE) {
                    Badge(chinese.short, BadgeTone.Primary)
                }
                detail.platforms.firstOrNull()?.let {
                    Badge(platformLabel(it), BadgeTone.Neutral)
                }
            }
        }
    }
}

/**
 * 一句话判定区 —— 详情页的"30 秒决策带"。
 *
 * 四件事并排:**能不能在手机跑 / 大概多长 / 汉化够不够 / 数据全不全**。
 * 这四个问题决定"要不要开",比简介更该出现在第一屏。
 *
 * 每一项都明确标注"估计"或给出数据来源,不编造权威感。
 */
@Composable
fun SummarySection(vm: GameDetailViewModel) {
    val runner = vm.runner
    val length = vm.lengthBucket
    val chinese = vm.chineseStatus
    val health = vm.health

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter),
    ) {
        SummaryRow(
            icon = Icons.Rounded.PhoneAndroid,
            title = runner.first.label,
            detail = runner.second,
            tone = when (runner.first) {
                RunOnAndroid.NATIVE -> BadgeTone.Primary
                RunOnAndroid.EMULATOR -> BadgeTone.Neutral
                RunOnAndroid.PC_ONLY -> BadgeTone.Error
                RunOnAndroid.UNKNOWN -> BadgeTone.Neutral
            },
        )
        SummaryRow(
            icon = Icons.Rounded.Schedule,
            title = if (length == LengthBucket.UNKNOWN) "时长未知" else length.label,
            detail = if (length == LengthBucket.UNKNOWN) {
                "还没有时长数据。你自己记录的时长会显示在「我的记录」里"
            } else {
                "${length.hint}(根据简介与制作规模粗估,不是官方数据)"
            },
            tone = BadgeTone.Neutral,
        )
        SummaryRow(
            icon = Icons.Rounded.Translate,
            title = chinese.label,
            detail = when (chinese) {
                com.galstruo.app.data.library.ChineseStatus.OFFICIAL ->
                    "官方发行过中文版(releases 里有中文语言版本)"
                com.galstruo.app.data.library.ChineseStatus.FAN_TRANSLATED ->
                    "有中文,但具体是人工汉化还是 AI/机翻,建议下载前确认"
                com.galstruo.app.data.library.ChineseStatus.NONE -> "生肉,需要自己找汉化补丁"
                else -> "部分汉化"
            },
            tone = if (chinese.hasChinese) BadgeTone.Primary else BadgeTone.Neutral,
        )
        SummaryRow(
            icon = Icons.Rounded.Verified,
            title = "数据 ${health.grade}(${health.score}/100)",
            detail = health.reasons.take(3).joinToString(" · ").ifBlank { "字段齐全" },
            tone = if (health.isHealthy) BadgeTone.Tertiary else BadgeTone.Error,
        )
    }
}

/** 判定区的一行:图标 + 结论 + 依据。高 44dp,不换行 */
@Composable
private fun SummaryRow(
    icon: ImageVector,
    title: String,
    detail: String,
    tone: BadgeTone,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(Sp.base))
        Text(
            title,
            style = AppText.rowTitle,
            color = when (tone) {
                BadgeTone.Error -> MaterialTheme.colorScheme.error
                BadgeTone.Tertiary -> MaterialTheme.colorScheme.tertiary
                BadgeTone.Primary -> MaterialTheme.colorScheme.primary
                BadgeTone.Neutral -> MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
        )
        Spacer(Modifier.width(Sp.item))
        Text(
            detail,
            style = AppText.meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 平台代码转中文名(月幕用 win/andr/psp 等代码) */
internal fun platformLabel(code: String): String {
    val c = code.lowercase()
    return when {
        c.contains("win") -> "PC"
        c.contains("andr") -> "安卓"
        c == "ios" -> "iOS"
        c.contains("web") || c.contains("html") -> "网页"
        c.contains("lin") -> "Linux"
        c.contains("mac") -> "Mac"
        c.contains("psp") -> "PSP"
        c.contains("psv") -> "PSV"
        c.contains("nds") -> "NDS"
        c.contains("switch") || c == "ns" -> "Switch"
        else -> code
    }
}

/** 信息小徽章(把多个平台/会社一行塞下) */
@Composable
internal fun InfoChip(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(Sp.snug))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = Sp.snug, vertical = 2.dp),
    ) {
        Text(
            text,
            style = AppText.badge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
