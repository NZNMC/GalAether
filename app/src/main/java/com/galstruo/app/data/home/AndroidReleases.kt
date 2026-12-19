package com.galstruo.app.data.home

import com.galstruo.app.data.network.NetConfig
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal data class AndroidRelease(
    val id: String,
    val title: String,
    val label: String,
    val url: String,
    val date: String = "",
    val alias: String = "",
    val chinese: Boolean = false,
    val newsOnly: Boolean = false,
    val source: String = "VNDB",
    val fromCatalog: Boolean = false,
)

internal object AndroidReleases {
    // Hand-checked store and developer announcements remain available offline.
    private fun play(id: String, title: String, alias: String, chinese: Boolean = false) = AndroidRelease(
        id, title, if (chinese) "支持中文 · 安卓版" else "日语 · 安卓版", "https://play.google.com/store/apps/details?id=$id",
        alias = alias, chinese = chinese, source = "Google Play",
    )

    val featured = listOf(
        play("com.midnightworks.flowersblooming", "夏末盛开的花", "Flowers Blooming at the End of Summer", chinese = true),
        play("jp.co.prot.clannad", "CLANNAD", "团子大家族"),
        play("com.mages.steinsgate", "STEINS;GATE", "命运石之门"),
        play("com.nomnomnami.starryflowers", "花映繁星", "Starry Flowers", chinese = true),
        play("jp.co.prot.planetarian", "planetarian", "星之梦"),
        AndroidRelease("lap", "Lap of the Gods", "移动版已在 itch.io 上架，开发者公布了安卓版本。",
            "https://mudagames.itch.io/lap-of-the-gods-mobile-edition/devlog", "2026-12-15", source = "Muda Games"),
        AndroidRelease("harlequinade", "Harlequinade", "安卓试玩版 v1.3 上线，包含新美术和界面调整。",
            "https://crystalgameworks.itch.io/harlequinade/devlog/1832358/new-art-improvements-android-demo",
            "2026-12-04", newsOnly = true, source = "Crystal Game Works"),
        AndroidRelease("perfectly", "Perfectly Yours", "开发者发布安卓安装包，仍可在浏览器游玩。",
            "https://zacheryellis252.itch.io/perfectly-yours/devlog/1759574/perfectly-yours-is-now-on-android",
            "2026-11-07", source = "TheKillerRabbit"),
        AndroidRelease("rezero", "Re:Zero IF", "同人视觉小说《暴食线》移植至 Ren’Py，推出安卓构建版。",
            "https://mirroring-foxes-studio.itch.io/rezero-if/devlog/1753403/android-port-lets-gooo",
            "2026-11-04", newsOnly = true, source = "Mirroring Foxes Studio"),
    )

    // Query releases, not VN platform flags. A PC release of a multi-platform work is not an Android release.
    internal fun requestBody(today: LocalDate, page: Int) = """
        {"filters":["and",["platform","=","and"],["released","<=","$today"],
         ["patch","!=",1],["has_ero","!=",1],["official","=",1],["rtype","=","complete"]],
         "fields":"id,title,alttitle,released,platforms,patch,official,has_ero,minage,languages.lang,languages.title,vns.rtype,vns.title,extlinks.url",
         "sort":"released","reverse":true,"page":$page,"results":50}
    """.trimIndent()

    internal fun parse(text: String, today: LocalDate): Pair<List<AndroidRelease>, Boolean> {
        val root = JsonParser.parseString(text).asJsonObject
        val results = root.getAsJsonArray("results") ?: throw IOException("没有发行记录")
        val rows = results.mapNotNull { element ->
            runCatching { parseRelease(element.asJsonObject, today) }.getOrNull()
        }
        return rows to (root.get("more")?.asBoolean == true)
    }

    private fun parseRelease(row: JsonObject, today: LocalDate): AndroidRelease? {
        fun JsonObject.text(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        val id = row.text("id")
        if (!id.matches(Regex("r[0-9]+")) || row.getAsJsonArray("platforms").none { it.asString == "and" } ||
            row.text("patch") != "false" || row.text("official") != "true" || row.text("has_ero") != "false" ||
            (row.text("minage").toIntOrNull() ?: 0) >= 18) return null
        val date = LocalDate.parse(row.text("released"))
        if (date > today) return null
        val vn = row.getAsJsonArray("vns").firstOrNull { it.asJsonObject.text("rtype") == "complete" }
            ?.asJsonObject ?: return null
        val languages = row.getAsJsonArray("languages").map { it.asJsonObject }
        val chinese = languages.firstOrNull { it.text("lang").startsWith("zh") }
        val title = chinese?.text("title").orEmpty().ifBlank { row.text("alttitle") }
            .ifBlank { row.text("title") }.ifBlank { return null }
        val labels = languages.map { lang ->
            when (val code = lang.text("lang")) {
                "zh", "zh-Hans", "zh-Hant" -> "中文"
                "ja" -> "日语"
                "en" -> "英语"
                "ko" -> "韩语"
                else -> code.uppercase()
            }
        }.distinct().joinToString(" / ")
        val store = row.getAsJsonArray("extlinks")?.firstNotNullOfOrNull {
            it.asJsonObject.text("url").takeIf { url -> url.startsWith("https://play.google.com/store/apps/details?") }
        }
        return AndroidRelease(id, title, labels.ifBlank { "安卓正式版" }, store ?: "https://vndb.org/$id",
            date.toString(), vn.text("title").ifBlank { row.text("title") }, chinese != null,
            source = if (store != null) "Google Play" else "VNDB", fromCatalog = true)
    }

    suspend fun fetch(dir: File, page: Int, refresh: Boolean): Pair<List<AndroidRelease>, Boolean> =
        withContext(Dispatchers.IO) {
            val today = LocalDate.now()
            val cache = File(dir, "android-releases-v1-$page.json")
            if (!refresh && cache.exists() && System.currentTimeMillis() - cache.lastModified() in 0..3_600_000L) {
                runCatching { parse(cache.readText(), today) }.getOrNull()?.let { return@withContext it }
            }
            val request = Request.Builder().url("https://api.vndb.org/kana/release")
                .header("User-Agent", "GalAether/Android (https://github.com/NZNMC/GalAether)")
                .post(requestBody(today, page).toRequestBody("application/json".toMediaType())).build()
            val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).also { NetConfig.apply(it) }.build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body?.string() ?: throw IOException("响应为空")
                val parsed = parse(body, today)
                runCatching { cache.writeText(body) }
                parsed
            }
        }

    suspend fun cached(dir: File) = withContext(Dispatchers.IO) {
        runCatching { parse(File(dir, "android-releases-v1-1.json").readText(), LocalDate.now()).first }
            .getOrDefault(emptyList())
    }
}
