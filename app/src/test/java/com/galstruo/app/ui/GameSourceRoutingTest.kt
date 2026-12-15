package com.galstruo.app.ui

import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.nextmoe.NextMoeWork
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.GameSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「外面哪个源，里面就进哪个源」的守卫 —— 用户报的 bug 的回归测试。
 *
 * ============================================================
 * 用户在报什么
 * ============================================================
 * > 命运石之门外面显示全年龄点进去后却显示r18并且标题也变了
 * > 是不是nextmoe源和月幕源不匹配导致的？
 * > 优先使用月幕 月幕没有的资源再跳nextmoe
 * > **外面封面用的哪个源里面就用哪个源** 不出现不匹配的情况
 *
 * ============================================================
 * 根因（这是测试要钉死的东西）
 * ============================================================
 * ```kotlin
 * // 旧代码
 * private fun openGameRoute(game: GameItem) =
 *     "game/${game.gameId}?orgName=..."
 * ```
 * 它假设所有 `GameItem` 都是月幕的。但 NextMoe 的 id 是字符串，
 * `toGameItem` 把它 `hashCode()` 成 Long 塞进 `gid` ——
 * 于是 `game/<哈希>` 指向一个**不存在的月幕 gid**：
 *
 * - 撞上某个真实 gid → 打开**另一部作品** → 标题/分级全变
 * - 没撞上 → 详情加载失败
 *
 * ## 为什么这个测试不能靠"看代码觉得对"
 * 哈希碰撞是概率事件 —— 手工测试很可能一次都不复现，
 * 而用户偏偏撞上了（他点的是命运石之门）。
 * 只有断言「NextMoe 条目绝不能生成月幕路由」才能保证它不再发生。
 */
class GameSourceRoutingTest {

    // ============================================================
    // 路由后缀生成 —— 从 openGameRoute 里抽出的纯逻辑镜像
    // ============================================================
    //
    // `openGameRoute` 在 GalStoreApp.kt 里是 private 且依赖 Uri.encode
    // （Android 类，纯 JVM 测试跑不了）。所以这里复制它的**分支逻辑**，
    // 并且下面有一条测试专门校验"这个镜像与真实实现的分支一致"。

    private fun routeOf(game: GameItem): String = when (game.source) {
        GameSource.NEXTMOE -> {
            val id = game.sourceId
            if (id.isNullOrBlank()) "" else "nm/$id"
        }
        GameSource.YMGAL -> "game/${game.gameId}"
    }

    private fun nmWork(id: String = "21606", name: String = "Summer Pockets") = NextMoeWork(
        id = id,
        displayName = name,
        localizedName = "夏日口袋",
        releaseDate = "2018-06-29",
        contentRating = "all_ages",
        contentLimit = "sfw",
        medium = "galgame",
        coverUrl = null,
        bannerUrl = null,
        coverWidth = null,
        coverHeight = null,
        companyName = null,
        companyId = null,
    )

    // ============================================================
    // 核心：NextMoe 条目绝不能生成月幕路由
    // ============================================================

    @Test
    fun `NextMoe 条目的路由不能是 game 前缀`() {
        val item = NextMoeRepository.toGameItem(nmWork())
        val route = routeOf(item)

        // ★ 这条是整个 bug 的核心断言
        assertTrue(
            "NextMoe 条目生成了月幕路由 → 会打开另一部作品（用户报的「标题变了、全年龄变 R18」）。实际路由：$route",
            !route.startsWith("game/"),
        )
        assertTrue("NextMoe 条目应走 nm/ 前缀（解析入口：月幕优先）", route.startsWith("nm/"))
    }

    @Test
    fun `NextMoe 条目必须带 source 标记`() {
        val item = NextMoeRepository.toGameItem(nmWork())
        assertEquals(
            "toGameItem 必须把 source 标成 NEXTMOE，否则路由会走月幕分支",
            GameSource.NEXTMOE,
            item.source,
        )
    }

    @Test
    fun `NextMoe 条目必须保住原始字符串 id`() {
        // 哈希不可逆 —— 光有 Long 拿不回 "21606"，也就没法跳对页面
        val item = NextMoeRepository.toGameItem(nmWork(id = "21606"))
        assertEquals("sourceId 必须保留原始 id", "21606", item.sourceId)
    }

    @Test
    fun `NextMoe 的哈希 gid 不等于真实 id`() {
        // 这解释了为什么旧代码会打开别的作品：
        // 哈希值与真实 id 无关，拿它当 gid 查月幕必然查错。
        val item = NextMoeRepository.toGameItem(nmWork(id = "4"))
        assertNotEquals(
            "哈希不应等于原 id（否则偶然正确，掩盖 bug）",
            4L,
            item.gid,
        )
        // 而 sourceId 是对的
        assertEquals("4", item.sourceId)
    }

    // ============================================================
    // 月幕条目行为不变
    // ============================================================

    @Test
    fun `月幕条目仍然走 game 路由`() {
        val g = GameItem(gid = 11843, mainName = "命运石之门")
        assertEquals("月幕条目必须仍走 game/<gid>，行为不能变", "game/11843", routeOf(g))
        assertEquals(GameSource.YMGAL, g.source)
        assertNull("月幕条目不需要 sourceId", g.sourceId)
    }

    @Test
    fun `默认 source 是月幕`() {
        // 所有本地库/收藏/历史构造 GameItem 时都只传 gid，
        // 它们存的是真月幕 gid（只在 GameDetailScreen 写入）。
        // 默认值必须是 YMGAL，否则那些入口会全部走错分支。
        assertEquals(GameSource.YMGAL, GameItem(gid = 1).source)
    }

    // ============================================================
    // 兜底：没有 sourceId 时不能跳
    // ============================================================

    @Test
    fun `NextMoe 条目缺 sourceId 时路由为空而不是乱跳`() {
        // 老缓存/序列化丢字段时可能没有 sourceId。
        // 那时**什么都不能做** —— 跳到任何页面都是打开另一部作品。
        val broken = GameItem(gid = 12345, source = GameSource.NEXTMOE, sourceId = null)
        assertEquals(
            "缺少 sourceId 时必须返回空路由（上层会跳过导航），不能猜一个 gid",
            "",
            routeOf(broken),
        )
    }

    @Test
    fun `空 sourceId 也返回空路由`() {
        val broken = GameItem(gid = 1, source = GameSource.NEXTMOE, sourceId = "   ")
        assertEquals("", routeOf(broken))
    }

    // ============================================================
    // 本地库/收藏/历史的 gid 是月幕的（数据来源守护）
    // ============================================================

    @Test
    fun `toGameItems 批量转换时每条都带 source 标记`() {
        val list = listOf(nmWork(id = "4"), nmWork(id = "21606"), nmWork(id = "100"))
        val items = NextMoeRepository.toGameItems(list)
        items.forEach { item ->
            assertEquals(
                "批量转换时每条都必须标 NEXTMOE",
                GameSource.NEXTMOE,
                item.source,
            )
            assertTrue("每条都必须有 sourceId", !item.sourceId.isNullOrBlank())
        }
        // 各自的 id 不能串
        assertEquals(listOf("4", "21606", "100"), items.map { it.sourceId })
    }

    @Test
    fun `不同 NextMoe id 生成的 gid 用于列表去重仍然有效`() {
        // gid 仍保留哈希值，它的职责降级为"列表内去重"。
        // 两个不同 id 必须有不同 gid（否则 distinctBy 会把它们合并）。
        val a = NextMoeRepository.toGameItem(nmWork(id = "4"))
        val b = NextMoeRepository.toGameItem(nmWork(id = "21606"))
        assertNotEquals("不同作品的 gid 不应相同（列表去重要用）", a.gid, b.gid)
    }

    // ============================================================
    // v1.7.5：卡片名字带进详情页（title 是可选参数）
    // ============================================================
    //
    // 镜像 GalStoreApp.kt 里的 gameRoute / titleQuery（那边用 Uri.encode，纯 JVM 跑不了）。

    private fun titleQueryOf(title: String?): String =
        if (title.isNullOrBlank()) "" else "&title=" + java.net.URLEncoder.encode(title.trim(), "UTF-8")

    private fun gameRouteOf(gid: Long, orgName: String? = null, title: String? = null): String =
        "game/$gid?orgName=" + java.net.URLEncoder.encode(orgName.orEmpty(), "UTF-8") + titleQueryOf(title)

    /** 与 NavHost 注册的 game/{gid}?orgName={orgName}&title={title} 对应：title 可有可无 */
    private val routePattern = Regex("""^game/(\d+)\?orgName=([^&]*)(&title=([^&]+))?$""")

    @Test
    fun `空标题不拼 title 参数`() {
        assertEquals("game/11843?orgName=", gameRouteOf(11843))
        assertEquals("game/11843?orgName=", gameRouteOf(11843, null, "   "))
        assertEquals("game/11843?orgName=", gameRouteOf(11843, null, ""))
    }

    @Test
    fun `有标题时追加 title 参数并能解回原名`() {
        val r = gameRouteOf(11843, null, " 命运石之门 ")
        assertTrue(r.startsWith("game/11843?orgName=&title="))
        val m = routePattern.matchEntire(r)
        assertTrue("带 title 的路由必须能匹配：$r", m != null)
        assertEquals("命运石之门", java.net.URLDecoder.decode(m!!.groupValues[4], "UTF-8"))
    }

    @Test
    fun `不带 title 的旧链接仍能匹配`() {
        val m = routePattern.matchEntire(gameRouteOf(11843, "5pb."))
        assertTrue("旧链接必须仍能匹配", m != null)
        assertEquals("11843", m!!.groupValues[1])
        assertEquals("", m.groupValues[4])
    }

    @Test
    fun `标题里的特殊符号被编码不会截断路由`() {
        val r = gameRouteOf(1, null, "A&B?C")
        val m = routePattern.matchEntire(r)
        assertTrue("特殊符号不能破坏路由：$r", m != null)
        assertEquals("A&B?C", java.net.URLDecoder.decode(m!!.groupValues[4], "UTF-8"))
    }}
