package com.galstruo.app.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 「同会社作品」独立区块。
 *
 * ## 为什么从 InfoSection 里拆出来（用户报的 bug）
 * > 同会社作品按钮展开后出现的是简介 制作人员和相关链接 没有同会社作品
 *
 * 查下来：`InfoSection` 是一个"大杂烩" —— 它依次渲染
 * 简介 → 制作人员 → 相关链接 → 同会社作品。
 *
 * 详情页的「更多」里那行写的是"同会社作品"，展开后调的是
 * `InfoSection(...)` 整个组件。于是用户展开后**先看到简介和制作人员**
 * （那一段很长，简介可能几百字 + staff 列表），
 * 必须往下滚很久才到真正的「同会社作品」。
 *
 * 用户的理解完全合理：我点的"同会社作品"，展开就该看到同会社作品。
 * 展开后是一整页简介，当然会认为"里面没有同会社作品"。
 *
 * ## 拆分方案
 * - 本组件：只做同会社作品（横向海报列表）
 * - `InfoSection`：只管简介 + 制作人员 + 相关链接，
 *   在「更多」里改成标题「简介与制作人员」
 *
 * 这样每个折叠项的标题都**如实描述**展开后的内容 ——
 * 这是「少即是多 + 藏功能」能成立的前提。
 * 标题和内容不对应，折叠就变成了欺骗。
 */
@Composable
fun SameCompanySection(
    orgName: String?,
    orgGames: List<GameItem>,
    onOpenGame: (GameItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        if (orgGames.isEmpty()) {
            Text(
                "这个会社暂时没有其他作品可显示",
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }

        // 会社名作为小标题（不是 SectionHeader，因为外层折叠行已经有标题了）
        if (!orgName.isNullOrBlank()) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    orgName,
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(Sp.base))
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 0.dp),
            horizontalArrangement = Arrangement.spacedBy(Sp.item),
        ) {
            items(orgGames, key = { it.gameId }) { game ->
                Column(
                    Modifier
                        .width(96.dp)
                        .clickable { onOpenGame(game) },
                ) {
                    AsyncImage(
                        model = game.coverUrl,
                        contentDescription = game.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(128.dp)
                            .clip(Radius.posterShape),
                    )
                    Spacer(Modifier.height(Sp.snug))
                    Text(
                        game.displayName,
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.height(32.dp),
                    )
                }
            }
        }
    }
}
