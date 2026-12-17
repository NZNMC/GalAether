package com.galstruo.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 解析/下载的**统一反馈区** —— 登录引导 / 错误 / 成功三种状态。
 *
 * ## 为什么抽成组件（问题 5 的直接修复）
 * 用户报：
 * > SearchGal 里点下载没反应
 *
 * 排查之后发现 `GameDetailViewModel` 里三件事都做对了：
 * ```
 * pendingLoginPan = need.pan        // 需要登录
 * netdiskError    = "..."           // 解析失败
 * netdiskMessage  = "开始下载 xxx"   // 成功
 * ```
 * 但**只有 KungalTab 读了它们**。`SearchGalTab` 一行都没读 ——
 * 于是点「解析并下载」之后：状态写进去了、屏幕上一片安静、用户以为坏了。
 *
 * 这是典型的"状态写了但没人消费"。抽成一个组件之后，
 * 任何有下载入口的 tab 都挂同一个反馈区，不可能再出现某个 tab 漏掉。
 *
 * ## 三种状态为什么必须都显示
 * | 状态 | 不显示会怎样 |
 * |---|---|
 * | 需要登录 | 用户不知道"点了要登录"，以为链接坏了 |
 * | 解析失败 | 用户看到转圈结束、什么都没变，以为应用卡死 |
 * | 成功 | 用户不知道文件已经在下载了，会重复点 |
 *
 * 前两个是"假死"，第三个是"重复下载" —— 都是最影响信任的那类反馈缺失。
 *
 * ## 位置
 * 放在 tab 内容**最顶部**，紧贴操作之后出现的位置。
 * 放底部会被列表推到屏幕外，等于没显示。
 */
@Composable
fun NetdiskFeedbackBlock(
    /** 需要登录的网盘。非 null 时显示登录引导卡 */
    pendingPan: com.galstruo.app.data.netdisk.NetdiskLogin.Pan?,
    /** 正在解析/提取中的资源。显示在请求发出到结果返回之间，避免用户误以为按钮无效。 */
    resolving: String? = null,
    error: String?,
    message: String?,
    onLogin: (com.galstruo.app.data.netdisk.NetdiskLogin.Pan) -> Unit,
    onDismissLogin: () -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasAny = pendingPan != null ||
        resolving?.isNotBlank() == true ||
        error?.isNotBlank() == true ||
        message?.isNotBlank() == true
    if (!hasAny) return

    Column(modifier.fillMaxWidth()) {
        // ---- 1. 需要登录 ----
        pendingPan?.let { pan ->
            NeedLoginCard(
                pan = pan,
                onLogin = { onLogin(pan) },
                onDismiss = onDismissLogin,
                modifier = Modifier.padding(horizontal = 0.dp),
            )
            Spacer(Modifier.height(Sp.base))
        }

        // ---- 2. 处理中 ----
        resolving?.takeIf { it.isNotBlank() }?.let { name ->
            NetdiskSimpleBar(
                text = "正在处理：$name",
                actionLabel = "后台进行中",
                container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                content = MaterialTheme.colorScheme.onPrimaryContainer,
                onAction = {},
            )
            Spacer(Modifier.height(Sp.base))
        }

        // ---- 3. 失败 ----
        error?.takeIf { it.isNotBlank() }?.let { err ->
            NetdiskSimpleBar(
                text = err,
                actionLabel = "知道了",
                container = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                content = MaterialTheme.colorScheme.onErrorContainer,
                onAction = onDismissMessage,
            )
            Spacer(Modifier.height(Sp.base))
        }

        // ---- 3. 成功 ----
        message?.takeIf { it.isNotBlank() }?.let { msg ->
            NetdiskSimpleBar(
                text = msg,
                actionLabel = "看下载",
                container = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                content = MaterialTheme.colorScheme.onSecondaryContainer,
                onAction = onDismissMessage,
            )
            Spacer(Modifier.height(Sp.base))
        }
    }
}

/**
 * 一条反馈横条：文字 + 右侧操作。
 *
 * 从 `KungalTab` 里抽出来的 —— 那里原本是一段内联的 Row 组合，
 * 抽出来之后 SearchGal 也能用同一份，样式不会再漂。
 */
@Composable
fun NetdiskSimpleBar(
    text: String,
    actionLabel: String,
    container: Color,
    content: Color,
    onAction: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.poster))
            .background(container)
            .padding(horizontal = Sp.item, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = AppText.metaTiny,
            color = content,
            modifier = Modifier.weight(1f),
        )
        Text(
            actionLabel,
            style = AppText.metaTiny,
            color = content,
            modifier = Modifier
                .springClickable(pressScale = 0.9f) { onAction() }
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
