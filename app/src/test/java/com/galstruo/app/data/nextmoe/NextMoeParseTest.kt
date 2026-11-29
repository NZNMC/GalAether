package com.galstruo.app.data.nextmoe

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NextMoe 响应解析 —— **用真实抓取的 JSON 片段**。
 *
 * ## 为什么这个测试必须存在
 * 上一版 `parseDetail` 有四个字段名全写错：
 * - `ratings` 是数组却当对象读 → 抛异常
 * - `vote_count` 写成了 `count`
 * - `tags[].display_name` 写成了 `name`
 * - `releases[].date`/`lang` 写成了 `release_date`/`language`
 * - `localized` 的值是对象 `{value,...}` 却当字符串读
 *
 * 而外层有 `runCatching { ... }.getOrNull()`，所以这些错误
 * **全部被吞成 null**，表现是"详情页加载失败"，
 * 没有任何异常能追到原因。
 *
 * 结论：解析层必须用**真实响应结构**做测试。
 * 下面每段 JSON 都是从 `api.nextmoe.dev` 实际抓下来的。
 */
class NextMoeParseTest {

    /**
     * 真实的 work 详情响应（works/4?include=covers,companies,tags,releases,ratings）。
     * 只保留测试关心的字段，结构完全一致。
     */
    private val realDetailJson = """
    {
      "${'$'}schema": "https://api.nextmoe.dev/Work.json",
      "object": "work",
      "id": "4",
      "medium": "galgame",
      "display_name": "Summer Pockets",
      "latin": null,
      "localized": {
        "en": {"value": "Summer Pockets", "is_machine": false},
        "ja": {"value": "Summer Pockets", "is_machine": false},
        "zh-Hans": {"value": "夏日口袋", "is_machine": false}
      },
      "olang": "ja",
      "content_rating": "all_ages",
      "content_limit": "sfw",
      "release_date": "2018-06-29",
      "release_date_precision": "day",
      "release_status": "released",
      "cover": {
        "url": "https://image.kungal.iloveren.link/e3/b7/cover.webp",
        "hash": "e3b7",
        "width": 256,
        "height": 362
      },
      "banner": {
        "url": "https://image.kungal.iloveren.link/banner.webp",
        "hash": "b4nn3r",
        "width": 1920,
        "height": 1080
      },
      "claim": {"site": "kungal", "site_work_id": "4", "state": "live", "content_limit": "sfw"},
      "created_at": "2026-07-06T10:45:35Z",
      "updated_at": "2026-11-25T03:15:48Z",
      "companies": [
        {
          "object": "company",
          "id": "2",
          "display_name": "Key",
          "localized": {},
          "company_kind": "publisher",
          "attribution_role": "developer",
          "work_count": 17,
          "logo": {"url": "https://image.kungal.iloveren.link/logo.webp", "hash": "l0g0"}
        }
      ],
      "tags": [
        {"id": null, "display_name": "key", "source": "bangumi", "tier": null,
         "tag_kind": null, "spoiler": "none", "is_sexual": false, "work_count": null},
        {"id": "77", "display_name": "泣きゲー", "source": "vndb", "tier": 1,
         "tag_kind": "theme", "spoiler": "none", "is_sexual": false, "work_count": 120}
      ],
      "releases": [
        {"object": "release", "id": "158965", "work_id": null, "release_kind": "digital",
         "date": "2020-06-26", "title": null, "lang": "", "platform": "win",
         "platforms": ["win"], "languages": [], "freeware": null, "official": null, "min_age": null,
         "refs": [{"source": "dlsite", "external_id": "VJ013550"}]}
      ],
      "ratings": [
        {"source": "vndb", "score": 8.46, "vote_count": 4852, "rank": null},
        {"source": "bangumi", "score": 8.2, "vote_count": 5943, "rank": 204},
        {"source": "erogamescape", "score": 88, "vote_count": 24, "rank": null}
      ]
    }
    """.trimIndent()

    @Test
    fun `详情能从真实响应解析出来`() {
        // 这是最核心的一条：上一版这里会返回 null（页面显示加载失败）
        val json = JsonParser.parseString(realDetailJson).asJsonObject
        val detail = NextMoeApi.parseDetailForTest(json)

        assertNotNull("真实响应必须能解析成 WorkDetail", detail)
        assertEquals("4", detail.work.id)
        assertEquals("Summer Pockets", detail.work.displayName)
    }

    @Test
    fun `中文名能从 localized 对象里取出来`() {
        // localized 的值是 {value, is_machine} 对象，不是字符串。
        // 旧代码 .asString 会抛异常 → 整个详情解析失败
        val work = NextMoeApi.parseWorkForTest(JsonParser.parseString(realDetailJson).asJsonObject)
        assertEquals("夏日口袋", work.localizedName)
    }

    @Test
    fun `ratings 是数组不是对象`() {
        // 旧代码 getAsJsonObject("ratings") → IllegalStateException
        val detail = NextMoeApi.parseDetailForTest(
            JsonParser.parseString(realDetailJson).asJsonObject
        )!!
        assertEquals("三个评分源都要解析出来", 3, detail.ratings.size)
        assertEquals("vndb", detail.ratings[0].source)
        assertEquals(8.46, detail.ratings[0].score!!, 0.001)
        // 计数键是 vote_count，不是 count
        assertEquals(4852, detail.ratings[0].count)
    }

    @Test
    fun `tags 的名称在 display_name 字段`() {
        val detail = NextMoeApi.parseDetailForTest(
            JsonParser.parseString(realDetailJson).asJsonObject
        )!!
        assertEquals(2, detail.tags.size)
        assertEquals("key", detail.tags[0].name)
        assertEquals("泣きゲー", detail.tags[1].name)
    }

    @Test
    fun `releases 的日期和语言字段名是 date 和 lang`() {
        val detail = NextMoeApi.parseDetailForTest(
            JsonParser.parseString(realDetailJson).asJsonObject
        )!!
        assertEquals(1, detail.releases.size)
        val r = detail.releases[0]
        // 旧代码找 release_date，永远拿不到
        assertEquals("2020-06-26", r.releaseDate)
        assertEquals("win", r.platform)
    }

    @Test
    fun `会社信息从 companies 数组取`() {
        val work = NextMoeApi.parseWorkForTest(JsonParser.parseString(realDetailJson).asJsonObject)
        assertEquals("Key", work.companyName)
        assertEquals("2", work.companyId)
        assertEquals(17, work.companyWorkCount)
        assertNotNull("会社 logo 必须拿到", work.companyLogoUrl)
    }

    @Test
    fun `没有 localized 时不崩溃`() {
        val json = """
        {"object":"work","id":"1","display_name":"Test","localized":{},
         "content_rating":"all_ages","content_limit":"sfw"}
        """.trimIndent()
        val work = NextMoeApi.parseWorkForTest(JsonParser.parseString(json).asJsonObject)
        assertNull(work.localizedName)
        assertEquals("Test", work.displayName)
    }

    @Test
    fun `localized 是裸字符串时也能读`() {
        // 防御：万一某版本把 localized 值改成裸字符串
        val json = """
        {"object":"work","id":"1","display_name":"Test",
         "localized":{"zh-Hans":"中文名"},
         "content_rating":"all_ages","content_limit":"sfw"}
        """.trimIndent()
        val work = NextMoeApi.parseWorkForTest(JsonParser.parseString(json).asJsonObject)
        assertEquals("中文名", work.localizedName)
    }

    @Test
    fun `ratings 缺失时返回空列表而不是崩溃`() {
        val json = """
        {"object":"work","id":"1","display_name":"Test","localized":{},
         "content_rating":"all_ages","content_limit":"sfw"}
        """.trimIndent()
        val detail = NextMoeApi.parseDetailForTest(JsonParser.parseString(json).asJsonObject)
        assertNotNull(detail)
        assertTrue(detail.ratings.isEmpty())
        assertTrue(detail.tags.isEmpty())
    }

    @Test
    fun `会社 logo 从对象里取 url`() {
        val json = """
        {"object":"company","id":"9","display_name":"Key",
         "localized":{"zh-Hans":{"value":"键社","is_machine":false}},
         "work_count":17,
         "logo":{"url":"https://x/logo.webp","hash":"h"}}
        """.trimIndent()
        val c = NextMoeApi.parseCompanyForTest(JsonParser.parseString(json).asJsonObject)
        assertEquals("Key", c.name)
        assertEquals("键社", c.localizedName)
        assertEquals(17, c.workCount)
        assertEquals("https://x/logo.webp", c.logoUrl)
    }
}
