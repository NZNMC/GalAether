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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.nextmoe.WorkDetail
import com.galstruo.app.ui.components.Badge
import com.galstruo.app.ui.components.BadgeTone
import com.galstruo.app.ui.components.LocalShowJapaneseNames
import com.galstruo.app.ui.components.NsfwBadge
import com.galstruo.app.ui.components.NsfwCoverCornerMark
import com.galstruo.app.ui.components.NsfwCoverMask
import com.galstruo.app.ui.components.NsfwTextMask
import com.galstruo.app.ui.components.NsfwGradeBanner
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * NextMoe 版的 Hero 区。
 *
 * ## 为什么单独写一个而不是复用 `HeroSection`
 *
 * `HeroSection(detail: GameDetail, ...)` 强绑定月幕的 `GameDetail` 模型。
 * NextMoe 的 `WorkDetail` 是另一套结构（`work` + `tags` + `ratings` +
 * `releases` + `intro`），字段名和语义都不同。
 *
 * 更关键的是：`GameDetail` 里有 `gid`、`platforms`、`restricted` 这些
 * 月幕专有概念。如果为了复用而硬造一个假 `GameDetail` 塞进去，
 * 那么 `HeroSection` 内部任何依赖 gid 的逻辑（比如跳转、收藏）
 * 都会拿到一个无意义的数字，产生更难查的问题。
 *
 * ## 所以这里做什么
 *
 * **复刻视觉，不复用实现**。所有视觉 token 与 `HeroSection` 完全一致：
 * - 顶部留白 = 屏高 1/8（同一个 `screenHeightDp.dp / 8`）
 * - 封面 96×128dp，`Radius.posterShape`
 * - 标题 `AppText.pageTitle`，最多 3 行
 * - 副标题 `AppText.meta`，`onSurfaceVariant`
 * - 徽章行 `Sp.tight` 间距
 * - NSFW：同样用 `NsfwCoverMask` / `NsfwCoverCornerMark` / `NsfwGradeBanner`
 *
 * 这样用户从月幕页切到 NextMoe 页时，看到的是**同一个视觉语言**，
 * 不会觉得"这是另一个应用"。
 *
 * ## NSFW 处理
 *
 * NextMoe 有明确的分级字段：
 * - `contentRating`：`all_ages` / `sensitive` / `r18`（事实分级）
 * - `contentLimit`：`sfw` / `nsfw`（展示轴）
 *
 * 按 `NextMoeApi` 里的注释，**做过滤要用 `contentLimit`，不是 `contentRating`**。
 * 这里按 `r18` 或 `sensitive + nsfw` 判为限制级 —— 保守处理：
 * 只要可能含成人向内容就标记，宁可多标不可漏标。
 *
 * @param nsfwUnlocked 用户是否已通过年龄确认并开启显示
 * @param onReveal 点遮罩时的引导入口
 */
@Composable
fun NextMoeHeroSection(
    detail: WorkDetail,
    nsfwUnlocked: Boolean = true,
    onReveal: (() -> Unit)? = null,
) = com.galstruo.app.ui.SizedPart("封面") {
    val work = detail.work
    val useJp = LocalShowJapaneseNames.current

    // 标题：中文名优先（与月幕页一致），日文原名作副标题
    val mainTitle = if (useJp) {
        work.displayName
    } else {
        work.localizedName?.takeIf { it.isNotBlank() } ?: work.displayName
    }
    val subTitle = if (useJp) {
        work.localizedName?.takeIf { it.isNotBlank() }.orEmpty()
    } else {
        work.displayName
    }

    // 是否限制级。
    //
    // 判据说明：
    // - `r18` 是明确成人向
    // - `sensitive` 表示含敏感内容（可能只是暴力/猎奇），保守起见也标
    // - `contentLimit == "nsfw"` 是展示轴上的独立信号
    //
    // 三者任一命中即视为需要标记。宁可多标 —— 漏标的法律后果
    // （未成年人可见成人内容）远大于多标（全年龄作品多了个标记）的体验损失。
    val restricted = work.contentRating.equals("r18", ignoreCase = true) ||
        work.contentRating.equals("sensitive", ignoreCase = true) ||
        work.contentLimit.equals("nsfw", ignoreCase = true)

    val masked = restricted && !nsfwUnlocked

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                // 顶部留白 = 屏幕高度的 1/8 —— 与 HeroSection 完全同一个算法。
                // 详见 HeroSection.kt 里那段注释（为什么要按比例而不是固定 dp）。
                .padding(
                    top = LocalConfiguration.current.screenHeightDp.dp / 8,
                )
                .padding(horizontal = Sp.gutter, vertical = Sp.item),
        ) {
            // ---- 封面 ----
            Box(
                Modifier
                    .width(96.dp)
                    .height(128.dp)
                    .clip(Radius.posterShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                AsyncImage(
                    model = work.coverUrl,
                    contentDescription = work.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (masked) {
                    NsfwCoverMask(
                        modifier = Modifier.fillMaxSize(),
                        onReveal = onReveal,
                    )
                }
                if (restricted) {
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

                // 徽章行：分级 → 会社 → 发售年
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Sp.tight),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (restricted) NsfwBadge()
                    work.companyName?.takeIf { it.isNotBlank() }?.let {
                        Badge(it, BadgeTone.Neutral)
                    }
                    work.releaseDate?.take(4)?.takeIf { it.length == 4 }?.let {
                        Badge(it, BadgeTone.Neutral)
                    }
                }
            }
        }

        // ---- 顶部告知条（与月幕页同一套逻辑）----
        if (restricted) {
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
 * NextMoe 版的「简介」区。
 *
 * 与月幕页 `SummarySection` 的区别：月幕那个是"30 秒决策带"
 * （能不能跑 / 多长 / 汉化 / 数据全不全），依赖 `GameDetailViewModel`。
 * NextMoe 没有这些数据（它只有六源对齐的元数据），
 * 所以这里就是**纯简介**，没有别的。
 *
 * ## 简介为空时怎么办
 * `intro` 字段在部分作品上是空的（六源对齐不等于每个字段都有）。
 * 空的时候**如实不显示**，不编造 —— 这比显示"暂无简介"好，
 * 因为后者会让用户以为"加载失败可以重试"。
 *
 * ## NSFW 遮罩
 * [nsfwMasked] 为 true 时，整段简介被 `NsfwTextMask` 盖住。
 *
 * 为什么遮罩要在这里做而不是由调用方分流：
 * 「简介」和「遮罩」是同一块内容的两面 —— 分开写会导致
 * 调用方要记得"如果是限制级且未解锁就换成另一个组件"，
 * 那种约定一旦有人忘了，就是简介泄露。
 * 收进来之后，**只要传对参数就不可能漏**。
 *
 * ## 遮罩为什么不显示"暂无简介"
 * 遮罩状态下连"有没有简介"都不该透露 —— 否则等于告诉用户
 * "这部作品有内容，只是被挡住了"，依然是在暗示。
 * 月幕页的 `InfoSection` 用的是同一个策略。
 */
@Composable
fun NextMoeSummarySection(
    intro: String?,
    nsfwMasked: Boolean = false,
    /** 点遮罩时的引导（去开启年龄确认）。null 时遮罩不可点。 */
    onReveal: (() -> Unit)? = null,
) {
    // 遮罩优先：即使 intro 为空也要出遮罩。
    // 否则"有简介的限制级作品显示遮罩、没简介的什么都不显示"
    // —— 那个差异本身就是信息泄露。
    if (nsfwMasked) {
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
            NsfwTextMask(
                modifier = Modifier.fillMaxWidth(),
                onReveal = onReveal,
            )
        }
        return
    }

    if (intro.isNullOrBlank()) return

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
        Text(
            intro,
            style = AppText.body,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
