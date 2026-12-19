package com.galstruo.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import com.galstruo.app.ui.components.NsfwBadge
import com.galstruo.app.ui.components.NsfwCoverCornerMark
import com.galstruo.app.ui.components.NsfwCoverMask
import com.galstruo.app.ui.components.NsfwGradeBanner
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 详情页顶部:封面 + 标题 + 关键徽章。
 *
 * **刻意不做满屏 hero**:1.6 宽高比的大图在 360dp 屏上要吃掉 225dp 高度,
 * 等于把"我的记录"和"雷点提醒"推到第一屏之外。这里用左侧小封面 + 右侧文字,
 * 高度 132dp,信息量更大。
 *
 * ## 限制级内容在这里怎么处理
 *
 * 两件事,都由 [restricted] 参数驱动:
 *
 * 1. **分级标记**：封面右上角压 `R18` 角标（[NsfwCoverCornerMark]）。
 *    这是未保法第七十五条要求的三件事里的「分类 + 适龄提示」——
 *    必须在**看到封面之前**就能看到标记,所以它在图上。
 *
 * 2. **未解锁时遮罩封面**（[NsfwCoverMask]）。
 *    用户没开「显示限制级内容」却进到了这一页（搜索 / 历史 / 收藏 /
 *    外部链接 / 系列作品都绕得过来）,封面必须遮住。
 *    标题与会社名不遮 —— 那些是元信息,本身不是成人内容,
 *    遮住它们只会让人不知道自己在看什么,反而不如不遮。
 *
 * @param restricted 这部作品是否限制级（来自 `detail.restricted`）
 * @param nsfwUnlocked 用户是否已通过年龄确认并开启了显示
 * @param onReveal 点遮罩时跳去设置的入口。null 时不显示"点击了解"，
 *   只显示静态遮罩 —— 详情页从分享链接直接打开时用得上
 */
@Composable
fun HeroSection(
    detail: GameDetail,
    restricted: Boolean = detail.restricted,
    nsfwUnlocked: Boolean = true,
    onReveal: (() -> Unit)? = null,
    /** v1.7.5：卡片上的名字（路由参数 title），见 DetailTitle。 */
    titleOverride: String? = null,
) = com.galstruo.app.ui.SizedPart("封面") {
    val useJp = LocalShowJapaneseNames.current
    val (mainTitle, subTitle) = remember(detail, titleOverride, useJp) {
        com.galstruo.app.core.DetailTitle.resolve(titleOverride, detail.displayName, detail.name, useJp)
    }
    val chinese = remember(detail) { ChineseStatusEngine.infer(detail) }

    // 需要遮住封面的唯一情形：这是限制级作品，而用户没有解锁。
    // v1.7.5：分级按日文 / 中文发行版算（见 NsfwPolicy.detailGrade）。
    // 命运石之门这类「只有海外主机版是 R18」的作品，详情页显示 R17+，
    // 不遮封面、不挂红条；日中版本身就是 R18 的作品照旧遮罩。
    val grade = remember(detail, restricted) {
        com.galstruo.app.core.NsfwPolicy.detailGrade(
            releases = detail.releases.orEmpty().map { it.releaseLanguage to it.restrictionLevel },
            restricted = restricted,
        )
    }
    val masked = grade.adult && !nsfwUnlocked

    Column(Modifier.fillMaxWidth()) {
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
        // ---- 封面（带 R18 角标 / 未解锁遮罩）----
        Box(
            Modifier
                .width(96.dp)
                .height(128.dp)
                .clip(Radius.posterShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            AsyncImage(
                model = detail.coverUrl,
                contentDescription = detail.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (masked) {
                NsfwCoverMask(
                    modifier = Modifier.fillMaxSize(),
                    onReveal = onReveal,
                )
            }
            if (grade.adult) {
                NsfwCoverCornerMark(
                    unlocked = nsfwUnlocked,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Sp.tight),
                )
            }
        }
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
                // 分级徽章（问题 10a）。
                //
                // ## 为什么用 detailGradeLabel 而不是写死
                // 旧代码是 `Badge("18+")`，后来改成 `NsfwBadge()`（文字 "R18"）。
                // 两者都错在同一个地方：**它们断言了"这一版是成人内容"**。
                //
                // 实测：月幕的 `restricted` 是「这个作品存在限制级发行版」的
                // 聚合标记 —— 命运石之门 `restricted=true`，而它的
                // `releases[].restrictionLevel` 第一条是 `R15+`。
                // 详情页是用户已经点进来、要看"我下载的是哪一版"的地方，
                // 显示 `R15+` 才对；显示 `R18` 会让他误判手里的文件。
                //
                // detailGradeLabel 的优先级：
                //   具体发行版分级（R15+ / R18+ / 全年龄）
                //   → 都没有时退回「含 R18 版」（准确措辞，不是断言）
                val gradeText = grade.label
                if (gradeText != null) {
                    // 成人级用红色徽章；R17+ / R15+ / 全年龄用普通灰色徽章
                    if (grade.adult) NsfwBadge(text = gradeText)
                    else Badge(gradeText, BadgeTone.Neutral)
                }
                if (chinese != com.galstruo.app.data.library.ChineseStatus.NONE) {
                    Badge(chinese.short, BadgeTone.Primary)
                }
                detail.platforms.firstOrNull()?.let {
                    Badge(platformLabel(it), BadgeTone.Neutral)
                }
            }
            // 分级补充说明，例如「部分海外版为 R18」
            grade.note?.let { note ->
                Spacer(Modifier.height(Sp.tight))
                Text(
                    note,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

        // ---- 顶部告知条：限制级作品一律给（不论是否解锁）----
        //
        // 为什么解锁之后也要显示：
        // - 未保法要的是「适龄提示」，提示不因用户已确认而免除
        // - 共用设备场景下，这一条是给**下一个看屏幕的人**的
        // - 详情页可能被截图分享出去，标记随截图一起走
        //
        // 只在 restricted 时出现 —— 全年龄作品顶部放一条红色警示是噪音。
        if (grade.adult) {
            NsfwGradeBanner(
                detail = if (masked) {
                    "本作含成人向内容，仅限年满 18 周岁者查看。当前未开启显示，封面与简介已隐藏。"
                } else {
                    com.galstruo.app.core.NsfwPolicy.GRADE_DETAIL
                },
                modifier = Modifier.padding(bottom = Sp.base),
            )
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
            .clip(com.galstruo.app.ui.theme.Radius.continuous(Sp.snug))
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
