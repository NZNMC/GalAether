package com.galstruo.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.BuildConfig
import com.galstruo.app.R
import com.galstruo.app.ui.components.OverlayTopBarWithBack
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 开发者页。
 *
 * ## 内容
 * - 两位开发者：NZNMC（主开发） / KurumiEstrella
 * - 应用信息（版本、包名、构建环境）
 * - 技术栈致谢
 *
 * ## 为什么单独一页而不是塞进「关于」弹窗
 * 关于弹窗是纯文本，而这一页要有头像、卡片、留白 ——
 * 视觉上是一张「名片」。塞进弹窗会让弹窗变成一堵墙。
 *
 * ## 头像资源
 * `res/drawable-nodpi/avatar_nznmc.jpg` 与 `avatar_kurumi.jpg`。
 *
 * 用 `drawable-nodpi` 而不是 `drawable`：这两个是**照片**，
 * 放进普通 `drawable` 会被 Android 按屏幕密度缩放（mdpi 基准），
 * 在高密度屏上被放大成模糊的马赛克。`nodpi` 表示"原样使用，
 * 不做密度缩放"，照片类资源必须这样放。
 */
@Composable
fun DeveloperScreen(onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().background(pageBackground)) {
        LazyColumn(
            state = rememberLazyListState(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = scrollTitleTopPadding(),
                bottom = com.galstruo.app.ui.components.contentBottomInset(),
            ),
        ) {
            // ---- 两位开发者 ----
            item { com.galstruo.app.ui.kit.ScrollTitle("开发者", onBack = onBack) }
            item(key = "nznmc") {
                DeveloperCard(
                    avatarRes = R.drawable.avatar_nznmc,
                    name = "NZNMC",
                    role = "主要开发者",
                    desc = "应用架构 · UI/UX · 引擎移植 · 网盘解析 · 数据层",
                    links = listOf(
                        "GitHub" to "github.com/NZNMC",
                        "邮箱" to "3835738392@qq.com",
                    ),
                )
            }

            item(key = "kurumi") {
                Spacer(Modifier.height(Sp.section))
                DeveloperCard(
                    avatarRes = R.drawable.avatar_kurumi,
                    name = "KurumiEstrella",
                    role = "开发者",
                    desc = "协助开发 · 测试反馈",
                    links = emptyList(),
                )
            }

            // ---- 应用信息 ----
            item(key = "app_info") {
                Spacer(Modifier.height(Sp.chunk))
                InfoCard(
                    title = "应用信息",
                    rows = listOf(
                        "名称" to "GalAether",
                        "版本" to "${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）",
                        "包名" to BuildConfig.APPLICATION_ID,
                        "系统要求" to "Android 8.0+ · arm64-v8a",
                    ),
                )
            }

            // ---- 技术栈 ----
            item(key = "tech") {
                Spacer(Modifier.height(Sp.section))
                InfoCard(
                    title = "技术栈",
                    rows = listOf(
                        "语言" to "Kotlin 2.4.21",
                        "UI" to "Jetpack Compose · Material 3",
                        "构建" to "AGP 9.3.3 · Gradle 9.5.1",
                        "引擎" to "Tyranor-Next（GPL-2.0 移植）",
                        "网络" to "OkHttp · Gson",
                        "图片" to "Coil",
                    ),
                )
            }

            // ---- 数据来源 ----
            item(key = "sources") {
                Spacer(Modifier.height(Sp.section))
                InfoCard(
                    title = "数据来源",
                    rows = listOf(
                        "游戏资料" to "月幕 Galgame（ymgal.games）",
                        "补充元数据" to "NextMoe（api.nextmoe.dev）",
                        "下载资源" to "真红小站（shinnku.com）",
                        "网盘资源" to "鲲 galgame（kungal.com）",
                        "聚合搜索" to "SearchGal",
                    ),
                )
            }

            // ---- 致谢 ----
            item(key = "thanks") {
                Spacer(Modifier.height(Sp.section))
                Text(
                    "感谢 Tyranor-Next 与所有 upstream 开源项目。\n" +
                        "本应用是空壳工具，不提供任何游戏内容。",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Sp.gutter),
                )
            }
        }

    }
}

/**
 * 开发者名片。
 *
 * ## 布局
 * 头像 72dp 圆形 + 右侧姓名/角色/简介。
 *
 * 为什么头像不做成「居中大头像」那种个人主页样式：
 * 一页里有两个开发者，居中大头像会把页面拉得很长，
 * 而且会让其中一个显得比另一个重要。左对齐小卡片更平等。
 */
@Composable
private fun DeveloperCard(
    avatarRes: Int,
    name: String,
    role: String,
    desc: String,
    links: List<Pair<String, String>>,
) = com.galstruo.app.ui.SizedPart("开发者卡片") {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter),
        verticalAlignment = Alignment.Top,
    ) {
        // 头像：圆形 + 细描边（让浅色背景下也有边界）
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f),
                        )
                    )
                ),
        ) {
            Image(
                painter = painterResource(avatarRes),
                contentDescription = "$name 的头像",
                modifier = Modifier.size(72.dp).clip(CircleShape),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        }

        Spacer(Modifier.size(Sp.item))

        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                role,
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
            Spacer(Modifier.height(Sp.base))
            Text(
                desc,
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (links.isNotEmpty()) {
                Spacer(Modifier.height(Sp.base))
                links.forEach { (label, value) ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label,
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(end = Sp.base),
                        )
                        Text(
                            value,
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 信息卡片。
 *
 * 用「行 + 细分割线」而不是表格：移动端表格在窄屏上必然挤压。
 */
@Composable
private fun InfoCard(title: String, rows: List<Pair<String, String>>) = com.galstruo.app.ui.SizedPart("信息卡片") {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter)
            // Radius 里没有 cardShape 这个 token（只有 badge/chip/thumb/poster/sheet）。
            // 卡片类容器按 Dimens.kt 的定义用 posterShape（14dp 连续曲率）。
            .clip(Radius.posterShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f))
            .padding(Sp.item),
    ) {
        Text(
            title,
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Sp.base))
        rows.forEachIndexed { index, (k, v) ->
            if (index > 0) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                    modifier = Modifier.padding(vertical = Sp.base),
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    k,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    v,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.padding(start = Sp.item),
                )
            }
        }
    }
}
