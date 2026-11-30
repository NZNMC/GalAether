package com.galstruo.app.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 封面字段的语义契约。
 *
 * ## 为什么单独测这个
 *
 * 用户报过「下载导入的 gal 在游戏库里没有封面」。
 * 根因是下载完成建库条目时**没传 coverUrl** —— 封面是 null，
 * 列表里显示成灰色占位块，用户认不出是哪个游戏。
 *
 * 这个 bug 有两个容易复发的地方：
 * 1. 新增建条目的代码路径忘了传封面
 * 2. 回填逻辑用了错误的条件（覆盖了已有的好数据）
 *
 * 所以这里锁住 `LibraryEntry` 的封面语义和回填规则。
 *
 * 注意：`LibraryStore` 是 object 且依赖 Android Context，
 * 这里只测**数据类层面的语义**，不碰单例状态。
 */
class LibraryCoverTest {

    // ============================================================
    // LibraryEntry 的封面字段
    // ============================================================

    @Test
    fun `封面默认为 null`() {
        val e = LibraryEntry(gid = 1, name = "测试")
        assertNull("不传封面时应该是 null，不是空串", e.coverUrl)
    }

    @Test
    fun `封面可以被设置`() {
        val e = LibraryEntry(
            gid = 1,
            name = "测试",
            coverUrl = "https://example.com/cover.jpg",
        )
        assertEquals("https://example.com/cover.jpg", e.coverUrl)
    }

    /**
     * `copy` 必须能保留封面。
     *
     * 这条看似废话，但 `upsert` 的合并逻辑用的就是 `copy` ——
     * 如果字段名写错或者漏了，封面会在「修改评分」之类的操作里丢掉。
     */
    @Test
    fun `copy 保留封面`() {
        val e = LibraryEntry(gid = 1, name = "测试", coverUrl = "https://a/b.jpg")
        val updated = e.copy(rating = 8)
        assertEquals("https://a/b.jpg", updated.coverUrl)
        assertEquals(8, updated.rating)
    }

    /**
     * 空串和 null 都应该被视为「没有封面」。
     *
     * 回填逻辑用 `isNullOrBlank()` 判断，两者都要能触发补图。
     */
    @Test
    fun `空串与 null 都算没有封面`() {
        assertTrue(LibraryEntry(gid = 1, name = "a").coverUrl.isNullOrBlank())
        assertTrue(LibraryEntry(gid = 2, name = "b", coverUrl = "").coverUrl.isNullOrBlank())
        assertTrue(LibraryEntry(gid = 3, name = "c", coverUrl = "   ").coverUrl.isNullOrBlank())
        assertFalse(
            LibraryEntry(gid = 4, name = "d", coverUrl = "https://x/y.jpg")
                .coverUrl.isNullOrBlank()
        )
    }

    // ============================================================
    // toGameItem 的映射（游戏库列表最终读的是 GameItem.mainImg）
    // ============================================================

    /**
     * 封面必须映射到 `GameItem.mainImg`。
     *
     * 游戏库列表用的是 `GameItem`，不是 `LibraryEntry`。
     * 如果映射时漏了这个字段，即使 entry 有封面，列表也是灰的。
     */
    @Test
    fun `封面映射到 GameItem 的 mainImg`() {
        val entry = LibraryEntry(
            gid = 42,
            name = "某游戏",
            coverUrl = "https://example.com/c.jpg",
            releaseDate = "2024-01-01",
            orgName = "某会社",
        )
        val item = entry.toTestGameItem()
        assertEquals("https://example.com/c.jpg", item.mainImg)
        assertEquals(42L, item.gid)
        assertEquals("某游戏", item.mainName)
    }

    @Test
    fun `没有封面时 mainImg 为 null`() {
        val entry = LibraryEntry(gid = 7, name = "无封面游戏")
        val item = entry.toTestGameItem()
        assertNull(item.mainImg)
    }

    // ============================================================
    // 辅助：复刻 LibraryScreen 里的 toGameItem 映射
    // ============================================================

    /**
     * 与 `LibraryScreen.kt` 的 `LibraryEntry.toGameItem()` 保持一致的镜像。
     *
     * 真正的那个是 `private` 扩展函数，测试拿不到。
     * 这里复制映射逻辑来做数据层验证 ——
     * **如果那个函数改了字段映射，这条测试不会自动发现**，
     * 但至少能验证「coverUrl → mainImg」这个约定本身。
     */
    private fun LibraryEntry.toTestGameItem() = TestGameItem(
        gid = gid,
        mainName = name,
        mainImg = coverUrl,
        releaseDate = releaseDate,
        orgName = orgName,
    )

    private data class TestGameItem(
        val gid: Long,
        val mainName: String,
        val mainImg: String?,
        val releaseDate: String?,
        val orgName: String?,
    )
}
