package com.galstruo.app.data.home

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AndroidReleasesTest {
    @Test fun filtersOnTheReleaseRatherThanTheParentGame() {
        val rows = listOf(
            "and" to "complete", "win" to "complete", "ios" to "complete",
            "and" to "partial", "and" to "trial",
        ).mapIndexed { i, (os, kind) ->
            """{"id":"r$i","title":"Example","released":"2025-04-03","platforms":["$os"],
            "languages":[{"lang":"zh-Hans","title":"示例"}],"official":true,"has_ero":false,
            "minage":12,"patch":false,"vns":[{"rtype":"$kind","title":"Example"}]}"""
        }
        val invalid = listOf(
            rows.first().replace("2025-04-03", "2099-01-01"),
            rows.first().replace("2025-04-03", "2025"),
            rows.first().replace("12,", "18,"),
            rows.first().replace("false", "true"),
            rows.first().replace("true", "false"),
            rows.first().replace(""""has_ero":false""", """"has_ero":true"""),
        )
        val (items, more) = AndroidReleases.parse(
            """{"results":[${(rows + invalid).joinToString()}],"more":true}""", LocalDate.of(2026, 1, 1))
        assertEquals("示例", items.single().title)
        assertTrue(items.single().chinese)
        assertEquals("https://vndb.org/r0", items.single().url)
        assertTrue(more)
    }
}
