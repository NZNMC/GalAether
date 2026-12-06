package com.galstruo.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.core.NsfwPolicy
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 限制级（NSFW）内容的**视觉标记层** —— 分级标记、详情页告知条、未解锁遮罩、
 * 首次遇到的一次性提示。
 *
 * ============================================================
 * 为什么"标记"本身就是合规动作，而不是装饰
 * ============================================================
 *
 * 判据与理由见 [com.galstruo.app.core.NsfwPolicy] 的文件头。
 * 这里只强调和本文件直接相关的那一条：
 *
 * 《中华人民共和国未成年人保护法》**第七十五条**要求网络游戏服务提供者
 * 「对游戏产品进行分类，作出适龄提示，并采取技术措施」。
 * 三个动作是一个整体：
 *
 * | 法定动作 | 本项目的实现 |
 * |---|---|
 * | 分类 | `NsfwPolicy.GRADE_BADGE` = `R18`，打在卡片/列表项上 |
 * | 适龄提示 | [NsfwGradeBanner]（详情页顶部）+ 徽章本身 |
 * | 技术措施 | 默认屏蔽 + 年龄门禁（[com.galstruo.app.core.NsfwPolicy.canShowNsfw]）+ [NsfwCoverMask] |
 *
 * 少了「标记」这一环，前两条就变成"内容确实被藏起来了，但一旦显示就和
 * 全年龄内容长得一模一样" —— 那等于分类只存在于数据库里，使用者看不到。
 *
 * ============================================================
 * 设计约束（跟随项目既有规范）
 * ============================================================
 * - 徽章复用 [Badge] + [BadgeTone.Error]（项目里 `18+` 已用这个通道，
 *   见 `HeroSection`），不新增颜色 token。
 * - **不用 `Modifier.blur`**：它需要 API 31，而本项目 minSdk 26 ——
 *   在 26~30 上会静默失效，遮罩看起来"什么都没发生"，比不做还糟。
 *   见 `OverlayTopBar` 里同类注释。这里用不透明度 + 斜向渐变，全版本一致。
 */

// ============================================================
// B. 分级徽章
// ============================================================

/**
 * 列表项 / 卡片上的分级徽章。
 *
 * ## 为什么文字不再写死 `R18`（问题 10a 的修复）
 * 用户报：
 * > 有些首页显示全年龄但是点进去却显示 R18，例如命运石之门
 *
 * 实测（2026-12，直连月幕开放接口）之后发现月幕**没有不一致**：
 * `gid=11843` 的列表和详情都返回 `restricted=true`。
 *
 * 真正的原因是 `restricted` 的语义比我们以为的宽 —— 它表示
 * 「这个作品**存在**限制级发行版」，不是「你看到的这版是限制级」。
 * 命运石之门在月幕关联了 103 个发行版（PC 初代 / PSP / PS3 / Xbox360 /
 * Steam / 各平台汉化…），既有全年龄主机版也有 R18 的 PC 版，
 * 聚合出来自然是 true。而 NextMoe 收录的是主机版（`all_ages`）。
 * **两个数据源都对**，回答的是不同的问题。
 *
 * ## 所以断言要改成事实陈述
 * 写 `R18` 是在断言"这条内容是成人内容"。对命运石之门这种条目，
 * 那个断言是**错的** —— 用户点进去看到的分级是 `R15+`。
 * 写「含 R18 版」则是准确的：它同时告诉用户"这部作品有成人版本"和
 * "未必是你看到的这一版"。这比原来的信息**更多**，不是更少。
 *
 * 过滤方向完全不变：默认仍然屏蔽、仍然需要年龄确认 ——
 * 变的只是"标得对不对"。未保法第七十五条要的是「分类 + 适龄提示 +
 * 技术措施」，标错分类恰恰是那一条最不该出的问题。
 *
 * @param compact 紧凑模式（网格单元、行内）：只出文字，不加图标。
 *   列表行高度是 68dp 的固定节奏，多一个图标会把标题行挤扁。
 * @param text 覆盖默认文字。详情页在知道具体发行版分级时传
 *   `R15+` / `R18+` 这类精确值（见 [NsfwPolicy.detailGradeLabel]）。
 */
@Composable
fun NsfwBadge(
    modifier: Modifier = Modifier,
    compact: Boolean = true,
    text: String = NsfwPolicy.BADGE_HAS_ADULT_RELEASE,
) {
    Badge(
        text = text,
        tone = BadgeTone.Error,
        modifier = modifier,
    )
}

/**
 * 在封面图**角上**压一个 R18 标记。
 *
 * 用在网格单元（`GameGridCell`）和列表行封面（`GameListRow`）——
 * 那些地方标题右侧已经有评分/年份/标签，没有位置再塞一个徽章，
 * 而封面角是天然的"分级记号位"（实体包装上的 R18 印在那里）。
 *
 * @param unlocked 用户是否已解锁限制级内容。
 *   `false` 时标记用「描边 + 半透明底」的弱化样式 —— 因为此时内容本身
 *   已经被遮罩或过滤掉了，标记只是解释"为什么你看不到"。
 */
@Composable
fun NsfwCoverCornerMark(
    unlocked: Boolean,
    modifier: Modifier = Modifier,
    text: String = NsfwPolicy.BADGE_HAS_ADULT_RELEASE,
) {
    val fg = if (unlocked) {
        Color.White
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val bg = if (unlocked) {
        // 已解锁：实心暗红，在任何封面上都够显眼
        MaterialTheme.colorScheme.error.copy(alpha = 0.92f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f)
    }
    Box(
        modifier
            .clip(Radius.badgeShape)
            .background(bg)
            .padding(horizontal = Sp.snug, vertical = Sp.micro),
    ) {
        Text(
            text,
            style = AppText.metaTiny,
            color = fg,
            maxLines = 1,
            softWrap = false,
        )
    }
}

// ============================================================
// B. 详情页顶部分级条
// ============================================================

/**
 * 详情页顶部的限制级告知条。
 *
 * ## 为什么在**顶部**而不是埋在简介里
 * 未保法第七十五条要的是「适龄提示」—— 提示要出现在**看到内容之前**。
 * 放在简介下方、折叠区里、或者页面底部，都等于"事后告知"。
 * 详情页是内容的第一屏，顶部是唯一合规的位置。
 *
 * ## 为什么同时说"是什么"和"谁可以看"
 * 只写 `R18` 是**记号**，不是提示。gom 用户不一定知道 R18 的准确含义，
 * 未成年人也可能不知道。所以第二行必须是人话：
 * 「本作含成人向内容，仅限年满 18 周岁者查看」。
 *
 * @param detail 可选的一句话补充（例如"已在设置中开启限制级内容"）
 */
@Composable
fun NsfwGradeBanner(
    modifier: Modifier = Modifier,
    detail: String = NsfwPolicy.GRADE_DETAIL,
) {
    val err = MaterialTheme.colorScheme.error
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter)
            .clip(Radius.chipShape)
            .background(err.copy(alpha = 0.09f))
            .border(Sp.hairline, err.copy(alpha = 0.45f), Radius.chipShape)
            .padding(horizontal = Sp.item, vertical = Sp.base),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Rounded.Lock,
            contentDescription = null,
            tint = err,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(14.dp),
        )
        Spacer(Modifier.width(Sp.base))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    NsfwPolicy.GRADE_TITLE,
                    style = AppText.meta,
                    color = err,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(Sp.micro))
            Text(
                detail,
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ============================================================
// C. 未解锁时的内容遮罩
// ============================================================

/**
 * 盖在封面/简介上的遮罩：**未解锁**限制级内容但仍进入了详情页时用。
 *
 * ## 什么情况下会出现
 * 用户没开 `showNsfw`，但通过某个绕不过去的路径看到了这部作品的详情：
 * - 搜索（搜索接口不受 `showNsfw` 影响，这是既有行为）
 * - 浏览历史 / 收藏 / 游戏库（历史里那条记录是当初解锁时留下的）
 * - 外部链接（`GA<gid>` 形式的分享链接）
 * - 系列作品 / 同会社作品列表里点到
 *
 * ## 为什么必须遮，而不是"反正他自己点进来的"
 * 那正是问题所在：**"用户主动点进来"不等于"这台设备的使用者在法律意义上
 * 被允许看"**。分享链接可以发给任何人，共用设备上另一个人可以点开历史记录。
 * 所以这里只给标题、会社、年份这些**元信息**（它们本身不是成人内容），
 * 封面与简介一律遮住，并给出明确的解锁路径。
 *
 * ## 为什么不用 `Modifier.blur`
 * 见本文件头部注释：minSdk 26，`blur` 需要 API 31，会静默失效。
 * 用一个高不透明度的 `surfaceContainerHighest` 盖层 +
 * 轻微斜向渐变（制造"这里被挡住了"的质感），全版本行为一致。
 *
 * @param onReveal 点遮罩时的回调。调用方应当把它接到「去设置里开启」或
 *   直接在当前页弹年龄确认 —— 不是"揭一下看看"。
 */
@Composable
fun NsfwCoverMask(
    modifier: Modifier = Modifier,
    onReveal: (() -> Unit)? = null,
) {
    Box(
        modifier
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                )
            )
            .then(
                if (onReveal != null) {
                    Modifier.clickable(onClick = onReveal)
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(Sp.base),
        ) {
            Icon(
                Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.height(Sp.tight))
            Text(
                NsfwPolicy.MASK_HINT,
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                textAlign = TextAlign.Center,
            )
            if (onReveal != null) {
                Spacer(Modifier.height(Sp.micro))
                Text(
                    NsfwPolicy.MASK_ACTION,
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * 简介区域的遮罩（比封面遮罩更宽扁，文字居左）。
 *
 * 与 [NsfwCoverMask] 分开是因为两者的容器比例差很多：
 * 封面是 3:4 竖版、遮罩要竖排居中；简介是一整块横区，竖排居中会显得空。
 */
@Composable
fun NsfwTextMask(
    modifier: Modifier = Modifier,
    onReveal: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(Radius.chipShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                if (onReveal != null) Modifier.clickable(onClick = onReveal) else Modifier
            )
            .padding(Sp.item),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(Sp.base))
        Column(Modifier.weight(1f)) {
            Text(
                NsfwPolicy.MASK_HINT,
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Sp.micro))
            Text(
                "本作简介与封面在「显示限制级内容」关闭时保持隐藏",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onReveal != null) {
            Spacer(Modifier.width(Sp.base))
            Text(
                NsfwPolicy.MASK_ACTION,
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

// ============================================================
// D. 首次遇到限制级内容的一次性告知
// ============================================================

/**
 * 一次性轻量告知 —— 已解锁用户在浏览中**第一次**看到限制级内容时出现。
 *
 * ## 为什么是 Snackbar 而不是对话框
 * 这个时点的用户刚刚在设置里主动确认过成年、主动打开了开关。
 * 再用一个对话框拦住他，是在为"他刚刚要求的事"再要一次确认 ——
 * 那是骚扰，不是保护。
 *
 * 但完全不提也不行：他可能是在几分钟前随手点的，已经不记得自己开了什么。
 * 所以给一条**可忽略、不阻断**的提示，并明确告诉他"随时可以关掉"。
 *
 * ## 为什么"只出一次"
 * 每次进列表都弹一条 Snackbar，用户会学会无视它 —— 那样连真正重要的
 * 提示（错误、失败）也会被无视。一次性告知的价值在于**它稀有**。
 *
 * 用 `rememberSaveable` 而不是 DataStore：
 * - 这个标记的正确粒度是"这次会话"，不是"这台设备永远"
 * - 用户可能几个月后再打开应用，那时提要一次是有意义的
 * - 不落盘 = 不需要考虑它进不进备份
 *
 * @param showSnackbar 复用页面已有的 [SnackbarHostState]。
 *   没有 Snackbar host 的页面传 `null`，组件会渲染一条**页内提示条**。
 * @param nsfwVisible 当前页面上是否真的有已解锁的限制级内容可见。
 *   传 false 时什么都不做 —— 没内容可提示的时候弹提示是噪音。
 */
@Composable
fun NsfwFirstEncounterNotice(
    nsfwVisible: Boolean,
    modifier: Modifier = Modifier,
    showSnackbar: SnackbarHostState? = null,
) {
    var alreadyShown by rememberSaveable { mutableStateOf(false) }
    if (!nsfwVisible || alreadyShown) return

    if (showSnackbar != null) {
        LaunchedEffect(nsfwVisible) {
            alreadyShown = true
            showSnackbar.showSnackbar(
                message = NsfwPolicy.FIRST_SEEN_HINT,
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
        }
    } else {
        // 没有 snackbar host 的页面：一条不可关闭的页内窄条。
        // 它没有交互，所以不需要"消失"—— 页面滚走就没了。
        LaunchedEffect(nsfwVisible) { alreadyShown = true }
        Row(
            modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.gutter)
                .clip(Radius.chipShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = Sp.item, vertical = Sp.base),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NsfwBadge(compact = true)
            Spacer(Modifier.width(Sp.base))
            Text(
                NsfwPolicy.FIRST_SEEN_HINT,
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ============================================================
// 判据的 Compose 侧封装
// ============================================================

/**
 * 当前页面**是否应当**展示限制级内容。
 *
 * 这是 `LocalShowNsfw` 的语义收口：以前它等于 `uiSettings.showNsfw`
 * （一个偏好布尔），现在它等于 [NsfwPolicy.canShowNsfw] 的结果
 * （偏好 **且** 本机确认过成年）。
 *
 * 为什么不在每个调用点自己拼：
 * 拼的地方越多，漏一处就是一次"内容没遮住"。集中成一个函数，
 * 将来判据变化（比如加地区开关）只改这里。
 */
@Composable
fun nsfwVisibleNow(
    requested: Boolean,
    confirmedAt: Long,
    confirmedVersion: Int,
): Boolean = NsfwPolicy.canShowNsfw(requested, confirmedAt, confirmedVersion)
