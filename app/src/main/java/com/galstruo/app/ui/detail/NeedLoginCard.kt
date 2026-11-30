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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.netdisk.NetdiskLogin
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 资源区里的「需要登录」引导框。
 *
 * ## 这是什么场景
 * 用户点一个夸克/百度的网盘资源 → 解析器发现没登录 → 不应该显示
 * "解析失败"（那是资源问题的语气），而应该显示这个：
 *
 * ```
 * ┌────────────────────────────────────┐
 * │ 🔒 夸克网盘需要登录                × │
 * │ 夸克把下载链接放在登录之后。        │
 * │ 登录一次就够了，之后不用再登。       │
 * │                                     │
 * │ [ 去登录 ]                          │
 * └────────────────────────────────────┘
 * ```
 *
 * ## 为什么用圆角框而不是弹窗
 * 用户原话是「点击网盘资源后出现圆角框」。
 *
 * 而且从体验上说，弹窗（Dialog）会遮住整屏，用户点完登录回来后
 * 还得重新找到那条资源。内嵌的圆角框就在原地，
 * 登录回来点一下同一行就继续了。
 *
 * ## 为什么显示"登录一次就够了"
 * 这是这个设计的核心卖点，必须明说 —— 否则用户会以为每次都要登录，
 * 于是干脆不用这个功能。
 */
@Composable
fun NeedLoginCard(
    pan: NetdiskLogin.Pan,
    onLogin: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter, vertical = Sp.snug)
            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 16.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(Sp.base)
    ) {
        // ---- 标题行 ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(Sp.snug))
            Text(
                "${pan.label}需要登录",
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            // 关闭
            Box(
                Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .springClickable(pressScale = 0.85f, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        Spacer(Modifier.height(Sp.tight))

        Text(
            pan.why,
            style = AppText.meta,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
        )

        Spacer(Modifier.height(Sp.tight))

        // 这句话是核心安抚 —— 用户最担心"是不是每次都要登录"
        Text(
            "登录一次就够了，之后所有资源都不用再登。",
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
        )

        Spacer(Modifier.height(Sp.base))

        // ---- 登录按钮 ----
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary)
                .springClickable(pressScale = 0.95f, onClick = onLogin)
                .padding(horizontal = 20.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                "去登录",
                style = AppText.button,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}
