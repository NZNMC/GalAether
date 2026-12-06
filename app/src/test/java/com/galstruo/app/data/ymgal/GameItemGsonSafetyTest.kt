package com.galstruo.app.data.ymgal

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * `GameItem.source` / `sourceId` 的 Gson 反序列化守卫。
 *
 * ============================================================
 * 背景：我加了两个字段，必须确认不会让老缓存崩掉
 * ============================================================
 *
 * `GameItem` 是**会落盘**的 —— `YmgalCache.readList` 用
 * `gson.fromJson(f.readText(), Array<GameItem>::class.java)` 读缓存。
 *
 * 这轮给它加了：
 * ```kotlin
 * val source: GameSource = GameSource.YMGAL,
 * val sourceId: String? = null,
 * ```
 *
 * 老版本写的缓存里**没有这两个键**。如果 Gson 走 Unsafe 分支绕过构造函数，
 * `source` 会变成 `null`，而 `openGameRoute` 里 `when (game.source)`
 * 遇到 null 会抛 **NullPointerException** —— 用户点任何卡片都崩。
 *
 * ============================================================
 * 实测结论：安全，但不是因为"Kotlin 默认值"这么简单
 * ============================================================
 *
 * 这个仓库里已经有一条相反的教训（`GsonDataClassSemanticsTest`）：
 * ```kotlin
 * // SeriesGroup: 前两个参数 key/title **没有默认值**
 * // → Kotlin 不生成无参构造器 → Gson 走 Unsafe → 字段是 null
 * data class SeriesGroup(val key: String, val title: String, ...)
 * ```
 *
 * 而 `GameItem` 的**每一个参数都有默认值**（`id: Long = 0`, `gid: Long = 0`,
 * `name: String? = null`, …），所以：
 * - Kotlin 会生成一个**无参构造器**
 * - Gson 优先走「无参构造器 + 逐字段赋值」而不是 Unsafe
 * - Kotlin 构造器里的默认值**生效** → `source` 拿到 `YMGAL`
 *
 * 这条测试把「哪一类 data class 安全、哪一类不安全」钉死，
 * 以后再给任何落盘的 data class 加字段时，先看自己属于哪一类。
 *
 * 详见下面 `GameItem 有全默认值参数所以 Gson 走构造器` 那条。
 */
class GameItemGsonSafetyTest {

    private val gson = Gson()

    // ============================================================
    // 核心：老缓存不含 source 键时不能拿到 null
    // ============================================================

    @Test
    fun `缺少 source 键时走构造器得到默认值而不是 null`() {
        // 复刻老版本写的缓存：没有 source / sourceId 键
        val oldCacheJson = """[{"gid":11843,"name":"命运石之门","mainName":"STEINS;GATE"}]"""

        val items = gson.fromJson(oldCacheJson, Array<GameItem>::class.java)?.toList()
        assertNotNull(items)
        assertEquals(1, items!!.size)

        val item = items[0]

        // ★ 这条是本次排查最重要的断言
        assertNotNull(
            "source 必须是 YMGAL 而不是 null —— 如果这里是 null，" +
                "openGameRoute 的 when(game.source) 会抛 NPE，用户点任何卡片都崩",
            item.source,
        )
        assertEquals(
            "老缓存必须兜底成月幕（那些数据本来就是月幕的，语义正确）",
            GameSource.YMGAL,
            item.source,
        )
        // gid 本身也对（老缓存存的是真月幕 gid）
        assertEquals(11843L, item.gid)
    }

    @Test
    fun `GameItem 的全部参数都有默认值所以 Gson 走构造器`() {
        // 这条记录"为什么 GameItem 安全"的依据 ——
        // 与 SeriesGroup 那类（有必填参数）形成对照。
        //
        // 走构造器的证据：缺键时拿到的是**声明里的默认值**，
        // 而不是 JVM 的 null/false/0。
        val minimal = gson.fromJson("""{"gid":1}""", GameItem::class.java)
        assertNotNull(minimal)

        assertEquals("source 拿到声明的默认值", GameSource.YMGAL, minimal.source)
        assertNull("sourceId 声明的默认值就是 null", minimal.sourceId)
        // 若走 Unsafe，下面这些也会是 JVM 默认值 —— 但因为构造器生效，
        // 它们等于 Kotlin 声明的默认值（false / null），无法区分。
        // 真正的区分靠 source：它声明的是非空枚举，Unsafe 会给出 null。
        assertEquals(
            "source 非空 → 能区分构造器 vs Unsafe。这里证明是构造器",
            GameSource.YMGAL,
            minimal.source,
        )
    }

    // ============================================================
    // 路由行为
    // ============================================================

    @Test
    fun `老缓存条目仍走月幕路由`() {
        val oldCacheJson = """[{"gid":11843,"name":"命运石之门"}]"""
        val item = gson.fromJson(oldCacheJson, Array<GameItem>::class.java)!!.toList()[0]

        assertEquals("game/11843", routeOf(item))
    }

    @Test
    fun `新数据带 source 时正常分流到 nm 路由`() {
        val newJson =
            """[{"gid":123456,"source":"NEXTMOE","sourceId":"21606","name":"Summer Pockets"}]"""
        val item = gson.fromJson(newJson, Array<GameItem>::class.java)!!.toList()[0]

        assertEquals(GameSource.NEXTMOE, item.source)
        assertEquals("21606", item.sourceId)
        assertEquals("nm/21606", routeOf(item))
    }

    @Test
    fun `缺少 sourceId 的 NextMoe 条目路由为空`() {
        // 这是"点卡片没反应"的来源 —— 必须被识别成空路由，
        // 由上层给用户提示（见 navigateToGame 的 Toast），
        // 而不是跳到随机作品。
        val json = """[{"gid":1,"source":"NEXTMOE","name":"x"}]"""
        val item = gson.fromJson(json, Array<GameItem>::class.java)!!.toList()[0]

        assertEquals(GameSource.NEXTMOE, item.source)
        assertNull("没有 sourceId", item.sourceId)
        assertEquals("", routeOf(item))
    }

    @Test
    fun `往返序列化不丢字段`() {
        val original = GameItem(
            gid = 123456,
            name = "test",
            source = GameSource.NEXTMOE,
            sourceId = "21606",
        )
        val json = gson.toJson(listOf(original))
        val back = gson.fromJson(json, Array<GameItem>::class.java)!!.toList()[0]

        assertEquals(GameSource.NEXTMOE, back.source)
        assertEquals("21606", back.sourceId)
        assertEquals(123456L, back.gid)
    }

    /**
     * 与 `GalStoreApp.openGameRoute` 的分支镜像。
     *
     * 注意这里**不做** `?: YMGAL` 兜底 —— 因为测试已经证明
     * `source` 不可能是 null（Gson 走构造器）。如果哪天它变成可空
     * （比如有人给 GameItem 加了必填参数），上面第一条测试会立刻红，
     * 那时再在 openGameRoute 加兜底。
     */
    private fun routeOf(game: GameItem): String = when (game.source) {
        GameSource.NEXTMOE -> {
            val id = game.sourceId
            if (id.isNullOrBlank()) "" else "nm/$id"
        }
        GameSource.YMGAL -> "game/${game.gameId}"
    }
}
