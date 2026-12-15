package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalRepository
import com.galstruo.app.ui.components.CenteredLoading
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement

/**
 * NextMoe 作品的**入口页** —— 只负责把 NextMoe id 解析成月幕 gid，然后直接打开月幕详情。
 *
 * ## 修了什么（用户报的 bug）
 * > 点击发现页面 点时间轴页面或者随机页面 随便点击一部 gal
 * > 会先跳转 NextMoe 的游戏资源排版然后迅速跳转月幕的游戏资源排版
 * >
 * > 点击会社页面 随便点一个会社 随便点一个 gal
 * > 显示 NextMoe 的游戏资源排版向下滑动后跳转到月幕游戏资源排版
 *
 * 根因：`nm/{id}` 路由打开的是完整的 `NextMoeDetailScreen`（hero / tags /
 * ratings / releases / intro + 资源桥接块）。而资源桥接块会在
 * `LaunchedEffect` 里异步查月幕 gid，查到才 `onOpenYmgalGame(...)` 跳转。
 *
 * 于是用户必然看到**两个页面依次闪过**：
 * 1. NextMoe 详情页完整渲染（有封面、标题、标签、评分…）
 * 2. 查询完成 → 跳月幕详情页，又是另一套版式
 *
 * 从会社页进来更糟：NextMoe 页面数据可能已经在缓存里，瞬间完整显示，
 * 用户会开始往下滑，滑到一半突然被跳走 —— 完全无法预期。
 *
 * ## 为什么不能"把 MoE 的元数据也塞进月幕详情页"
 * 那需要改 `GameDetailScreen` 的数据层（它只认 `GameDetail`），
 * 而 NextMoe 和月幕的字段体系不同（`contentRating` vs `restricted`、
 * `localized` vs `chineseName`…）。为了一致性去合并两套模型，
 * 改动面会扩散到评分/标签/系列/雷达所有模块。
 *
 * ## 现在的做法
 * `nm/{id}` 变成**纯解析页**：
 * - 只显示一个居中的加载动画（和全 App 其他加载态一致）
 * - 解析成功 → 直接 `onResolved(gameItem)` 打开月幕详情，**不再渲染 NextMoe 版式**
 * - 解析失败 → 说明原因 + 提供"仍要查看 NextMoe 页面"的按钮
 *
 * 用户观感：点作品 → 一个 loading → 月幕详情页。
 * **只有一套资源排版，没有闪跳。**
 *
 * ## 为什么保留"查看 NextMoe 页面"这个退路
 * 有些作品月幕确实没收录（新作、同人作）。这时不该只给一句
 * "没找到"就把用户堵死 —— NextMoe 上至少有封面和会社信息，
 * 让用户能自己判断是不是要找的那部。
 */
@Composable
fun NextMoeEntryScreen(
    workId: String,
    onBack: () -> Unit,
    /** 解析成功：打开月幕详情页 */
    onResolved: (GameItem) -> Unit,
    /** 解析失败但用户仍想看 NextMoe 的元数据页 */
    onOpenNextMoeDetail: () -> Unit,
) {
    var state by remember(workId) {
        mutableStateOf<EntryState>(EntryState.Resolving)
    }
    var reloadKey by remember(workId) { mutableStateOf(0) }

    LaunchedEffect(workId, reloadKey) {
        if (workId.isBlank()) {
            state = EntryState.NotFound("作品 id 为空")
            return@LaunchedEffect
        }
        state = EntryState.Resolving

        // ---- 第 1 步：拿 NextMoe 的作品元数据（要标题去搜月幕） ----
        val detail = NextMoeRepository.detail(workId)
        if (detail == null) {
            state = EntryState.NotFound(
                com.galstruo.app.data.nextmoe.NextMoeApi.lastDetailError
                    ?: "NextMoe 上没有这部作品"
            )
            return@LaunchedEffect
        }

        val work = detail.work
        // 中文名优先：月幕收录的是中文语境的名字，用英文原名命中率明显低
        val primary = work.localizedName?.takeIf { it.isNotBlank() } ?: work.displayName
        val fallback = work.displayName

        // ============================================================
        // 第 2 步：去月幕反查 —— **必须用带分数的版本**
        // ============================================================
        //
        // ## 用户报的 bug（这是它的第二个入口，上一轮漏掉了）
        // > 还是老样子 点命运石之门 外面是全年龄 点进去变成STEINS;GATE
        // > 含R18版 而且只有精品galgame区块出问题
        //
        // ## 「只有精品 galgame 出问题」这句话就是定位线索
        // 精品榜走的是 `onOpenNextMoe(NextMoeWork)` → `nm/{id}` → **本页**。
        // 而其他频道走 `onOpenGame(GameItem)` → `gameRoute` ——
        // 那条路上一轮已经修好了（按 source 分流），所以只有这里还错。
        //
        // ## 具体错在哪
        // 旧代码：
        // ```kotlin
        // var list = YmgalRepository.searchExact(primary)   // 模糊搜索
        // list.firstOrNull()                                 // 取第一个
        // ```
        // `searchExact` 只是"名字包含关键词"，然后无条件取第一个。
        // 实测这个案例：
        // ```
        // NextMoe  id=63  STEINS;GATE 線形拘束のフェノグラム  ← PSP 外传, all_ages
        // 月幕搜「STEINS;GATE」→ 命中 gid=11843 命運石之門     ← 正传, 含 R18 版
        // ```
        // 于是用户点了全年龄外传，落到含 R18 的正传 —— 标题变、分级变。
        //
        // ## 修法
        // 用 `searchExactScored`：它给每条候选打匹配分
        // （100=完全相同 / 90=忽略大小写 / 85=忽略空格 / 40 及以下=只是包含）。
        // 只有 ≥ [YmgalRepository.SCORE_SAME_NAME] 才认为"确实是同一部"。
        //
        // 这个函数**早就存在**，它的 KDoc 里甚至写着 id=63 这个案例 ——
        // 说明上一轮修 `YmgalResourceBridge` 时就知道这个坑，
        // 但漏了本文件这条**同样会跳错**的路径。
        val match = runCatching {
            // 局部 suspend 函数：searchExactScored 是挂起的，
            // 写成普通 fun 会报 "Suspension functions can only be called
            // within coroutine body"
            val bestOf: suspend (String) -> com.galstruo.app.data.ymgal.GameItem? = { keyword ->
                YmgalRepository.searchExactScored(keyword)
                    .filter { it.second >= YmgalRepository.SCORE_SAME_NAME }
                    // 同分取第一个（接口已按相关度排序）
                    .maxByOrNull { it.second }
                    ?.first
            }

            bestOf(primary) ?: if (fallback.isNotBlank() && fallback != primary) {
                bestOf(fallback)
            } else {
                null
            }
        }.getOrNull()

        state = if (match != null) {
            EntryState.Resolved(match.copy(mainName = primary)) // v1.7.5：卡片上的名字带进详情页当标题
        } else {
            EntryState.NotFound(
                // 文案要说清「是名字对不上，不是我们没有」——
                // 不再暗示"月幕没收录"（那样用户会以为是数据库缺失，
                // 而实际常常是"收录了另一部同名/近名作品"）
                "月幕上没有与《${work.displayName}》同名的条目（可能是外传、重制版或译名不同），" +
                    "所以先用 NextMoe 的数据展示。"
            )
        }
    }

    // 解析成功立刻切页（不渲染任何 NextMoe 内容，避免"两套排版"）
    LaunchedEffect(state) {
        (state as? EntryState.Resolved)?.let { onResolved(it.game) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        when (val s = state) {
            is EntryState.Resolving -> {
                CenteredLoading(
                    message = "正在打开…",
                    size = 48.dp,
                )
            }

            is EntryState.Resolved -> {
                // 已经在 LaunchedEffect 里跳走了，这里只保留一帧同款 loading，
                // 避免"闪一下空白"
                CenteredLoading(
                    message = "正在打开…",
                    size = 48.dp,
                )
            }

            is EntryState.NotFound -> {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = Sp.section),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Text(
                        "没找到资源页面",
                        style = AppText.section,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(Sp.base))
                    Text(
                        s.reason,
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(Sp.section))

                    // 重试
                    Row2(
                        label = "重试",
                        filled = true,
                        onClick = { reloadKey++ },
                    )
                    Spacer(Modifier.height(Sp.item))
                    // 退路：看 NextMoe 的原始元数据
                    Row2(
                        label = "查看 NextMoe 上的信息",
                        filled = false,
                        onClick = onOpenNextMoeDetail,
                    )
                    Spacer(Modifier.height(Sp.item))
                    Row2(
                        label = "返回",
                        filled = false,
                        onClick = onBack,
                    )
                }
            }
        }
    }
}

/** 解析状态 */
private sealed interface EntryState {
    data object Resolving : EntryState
    data class Resolved(val game: GameItem) : EntryState
    data class NotFound(val reason: String) : EntryState
}

/** 小胶囊按钮（这个页面是纯过渡页，不值得复用主 Button 的厚度） */
@Composable
private fun Row2(
    label: String,
    filled: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (filled) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (filled) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        Modifier
            .clip(
                androidx.compose.foundation.shape.RoundedCornerShape(50)
            )
            .background(bg)
            .springClickable(pressScale = 0.93f, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
    ) {
        Text(label, style = AppText.meta, color = fg)
    }
}
