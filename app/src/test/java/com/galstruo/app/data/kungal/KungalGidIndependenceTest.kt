package com.galstruo.app.data.kungal

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证「NextMoe 页能直接搜到鲲galgame 资源」这个前提成立。
 *
 * ## 为什么要这个测试
 *
 * 用户报的问题是：月幕没收录的 gal，NextMoe 页没有下载入口。
 *
 * 我给的方案是：NextMoe 页直接用**作品名**去鲲galgame 搜，
 * 不依赖月幕 gid。这个方案的**全部前提**是：
 *
 * ```
 * KungalApi.searchResources(keyword)   只按关键词搜，不需要 gid
 * KungalApi.resourceLinks(kungalId)    只要 kungal 自己的资源 id
 * ```
 *
 * 如果哪天有人给这两个函数加上 `gid` 参数（比如"为了缓存"），
 * 整个方案就塌了 —— 而这个测试会立刻失败。
 *
 * ## 测试策略
 *
 * 不测网络（单元测试不该依赖第三方站点可用性）。
 * 测**API 契约**：这两个函数的签名里不能出现 gid 相关参数。
 *
 * 这看起来有点「元」，但它锁住的正是最容易悄悄退化的东西。
 */
class KungalGidIndependenceTest {

    /**
     * `searchResources` 的签名必须只有 keyword + page。
     *
     * 用反射检查参数类型 —— 如果将来加了 `gid: Long`，这里会失败。
     */
    @Test
    fun `searchResources 不依赖月幕 gid`() {
        val methods = KungalApi::class.java.declaredMethods
            .filter { it.name == "searchResources" }

        assertTrue(
            "找不到 searchResources —— 可能被改名了。如果改名，请同步更新本测试",
            methods.isNotEmpty(),
        )

        methods.forEach { m ->
            val params = m.parameterTypes.map { it.simpleName }
            assertTrue(
                "searchResources 的参数是 $params，不该出现 gid / ymgal 相关参数。" +
                    "它的全部意义就是「只按名字搜」，不依赖月幕收录",
                params.none { it.contains("gid", ignoreCase = true) ||
                    it.contains("ymgal", ignoreCase = true) },
            )
        }
    }

    /**
     * `resourceLinks` 必须只接受一个 Long（kungal 自己的资源 id）。
     *
     * ## 注意 suspend 函数的反射形态
     * Kotlin 的 `suspend fun resourceLinks(id: Long)` 在 JVM 上是
     * `resourceLinks(Long, Continuation)` —— 编译器会追加一个
     * `Continuation` 参数。所以不能简单地断言「参数数 == 1」。
     *
     * 这里断言的是：**除了那个 Continuation，只有一个 Long**。
     */
    @Test
    fun `resourceLinks 只接受 kungal 资源 id`() {
        val methods = KungalApi::class.java.declaredMethods
            .filter { it.name == "resourceLinks" }

        assertTrue("找不到 resourceLinks", methods.isNotEmpty())

        methods.forEach { m ->
            // 过滤掉编译器追加的 Continuation（suspend 函数的标志）
            val businessParams = m.parameterTypes.filter {
                !it.simpleName.contains("Continuation")
            }
            assertTrue(
                "resourceLinks 的业务参数应该只有 1 个 Long（kungal 资源 id），" +
                    "实际是：${businessParams.map { it.simpleName }}。" +
                    "如果多了 gid，说明它开始依赖月幕收录了 —— 那 NextMoe 页的" +
                    "「月幕未收录也能看资源」就不成立",
                businessParams.size == 1 &&
                    businessParams[0] == Long::class.javaPrimitiveType,
            )
        }
    }

    /**
     * `KungalResource` 必须自带 `id` 和 `title`。
     *
     * 这两个字段是 NextMoe 页渲染资源列表的全部依据：
     * - `title` 显示给用户
     * - `id` 用来拉链接
     */
    @Test
    fun `KungalResource 自带渲染所需字段`() {
        val fields = KungalResource::class.java.declaredFields.map { it.name }
        assertTrue("KungalResource 缺 id 字段", fields.contains("id"))
        assertTrue("KungalResource 缺 title 字段", fields.contains("title"))
        assertTrue("KungalResource 缺 size 字段（列表要显示大小）", fields.contains("size"))
    }
}
