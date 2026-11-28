package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.home.HomeChannelBuilder
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.home.HomeViewModel
import com.galstruo.app.ui.kit.navBarTotalHeight
import com.galstruo.app.ui.theme.Sp
import androidx.compose.material3.Text

/**
 * 频道列表页 —— 首页任意区块点「全部」后进入这里。
 *
 * ## 为什么单独做一个页面而不是复用 CategoryScreen
 * [CategoryScreen] 是「按分类浏览」的**入口页**（自己发网络请求、有自己的筛选状态）。
 * 而这里是「我已经选好了一个频道，给我看这个频道的全部」——
 * 数据已经在首页算好了，不需要再请求一次，进来就应该是满的。
 *
 * 复用 CategoryScreen 会带来两个问题：进去先转圈（重新请求）、
 * 而且筛选条件和首页频道的语义对不上（频道是"短篇+全年龄+中文"，不是"某个分类"）。
 *
 * ## 为什么重新算一遍而不是把结果传过来
 * 传 List 走 Compose Navigation 需要序列化，几十条作品的封面 URL 拼进去会撑爆路由。
 * 而且数据在内存里，重算一次是毫秒级的 —— 换来的是路由干净。
 */
@Composable
fun ChannelScreen(
    channelKey: String,
    channelTitle: String,
    onBack: () -> Unit,
    onOpenGame: (GameItem) -> Unit,
    uiSettings: UiSettings,
    homeViewModel: HomeViewModel,
) {
    val latest = if (uiSettings.showNsfw) homeViewModel.latest
    else homeViewModel.latest.filterNot { it.restricted }

    val library by LibraryStore.entries.collectAsStateWithLifecycle()
    val libMap = remember(library) { library.associateBy { it.gid } }

    // 只算这一个频道。build() 是纯函数，重算成本可忽略。
    val games = remember(latest, libMap, uiSettings.showNsfw, channelKey) {
        val all = HomeChannelBuilder.build(latest, libMap, uiSettings.showNsfw)
        all.firstOrNull { it.key == channelKey }
            ?.slides
            ?.flatten()
            ?.mapNotNull { it.payload as? GameItem }
            .orEmpty()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = navBarTotalHeight),
        ) {
            item(key = "bar") {
                com.galstruo.app.ui.components.OverlayTopBarWithBack(
                    title = channelTitle,
                    onBack = onBack,
                )
            }

            if (games.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Rounded.Search,
                        title = "这个频道暂时没有内容",
                        subtitle = "换一批或其他频道看看",
                    )
                }
            } else {
                items(games, key = { "ch_${it.gameId}" }) { game ->
                    GameListRow(
                        item = game,
                        onClick = { onOpenGame(game) },
                        entry = libMap[game.gameId],
                        modifier = Modifier.padding(horizontal = Sp.base),
                    )
                    RowDivider()
                }
            }
        }
    }
}
