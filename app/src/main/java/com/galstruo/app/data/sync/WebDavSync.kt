package com.galstruo.app.data.sync

import com.galstruo.app.data.network.NetConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.RequestBody.Companion.asRequestBody
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.library.SaveVault
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import com.galstruo.app.core.readJson

/**
 * WebDAV 同步:把备份文件上传/下载到任意 WebDAV 网盘(坚果云等)。
 * 通用协议,不绑死某一家服务:
 * - 坚果云:注册 jianguoyun.com → 账户信息 → 安全选项 → 第三方应用管理
 *   → 添加应用密码 → 地址填 https://dav.jianguoyun.com/dav/
 * - 其他任何支持 WebDAV 的网盘同样可用,地址填它的 WebDAV 入口即可。
 */
object WebDavSync {

    /** 云盘里存放备份的文件名(固定,所有设备共用同一份) */
    const val FILE_NAME = "GalAether-backup.json"

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .also { NetConfig.apply(it) }
        .build()

    private var client = buildClient()
    private var clientVersion = NetConfig.version

    private fun currentClient(): OkHttpClient {
        if (clientVersion != NetConfig.version) {
            client = buildClient()
            clientVersion = NetConfig.version
        }
        return client
    }

    /** 地址统一补全:填的是文件夹就拼上文件名,填完整文件路径就直接用 */
    /** 由玩家逐次确认。二进制存档与设置备份分开，拉取只新增快照。 */
    internal fun relay(settings: UiSettings, game: String, vault: SaveVault, upload: String?) {
        val url = fileUrl(settings.webdavUrl).removeSuffix(FILE_NAME)
        require(url.startsWith("https://", true) && settings.webdavUser.isNotBlank()) { "请先在我的页面配置 HTTPS WebDAV" }
        val code = java.util.UUID.nameUUIDFromBytes(game.toByteArray())
        val builder = Request.Builder().url(url + "GalAether-save-$code.zip")
            .header("Authorization", Credentials.basic(settings.webdavUser, settings.webdavPassword))
        val req = if (upload == null) builder.get() else builder.put(vault.outgoing(upload).asRequestBody())
        currentClient().newBuilder().followRedirects(false).followSslRedirects(false).build()
            .newCall(req.build()).execute().use { response ->
                check(response.isSuccessful) { if (response.code == 404) "未找到同名游戏的接力存档" else "接力失败 · HTTP ${response.code}" }
                if (upload == null) vault.receive(checkNotNull(response.body).byteStream())
            }
    }

    private fun binding(settings: UiSettings, vault: SaveVault): String {
        val base = fileUrl(settings.webdavUrl).removeSuffix(FILE_NAME)
        require(base.startsWith("https://", true) && settings.webdavUser.isNotBlank()) {
            "请先配置 HTTPS WebDAV"
        }
        return java.util.UUID.nameUUIDFromBytes(
            listOf(base,settings.webdavUser,vault.relayKey()).joinToString("\n").toByteArray()
        ).toString()
    }

    private fun records(context: android.content.Context, vault: SaveVault) =
        context.getSharedPreferences("relay-" + vault.folder.name, android.content.Context.MODE_PRIVATE)

    internal fun enabled(context: android.content.Context, vault: SaveVault) =
        records(context,vault).contains("binding")

    internal fun setAutomatic(context: android.content.Context, settings: UiSettings, vault: SaveVault, enable: Boolean) {
        val editor = records(context,vault).edit().clear()
        if (enable) editor.putString("binding",binding(settings,vault))
        check(editor.commit()) { "无法保存接力设置" }
    }

    /** Opt-in per game and endpoint. Never PUT an existing file without its strong validator. */
    internal suspend fun automatic(context: android.content.Context, vault: SaveVault, upload: Boolean): String? {
        if (!enabled(context,vault)) return null
        return try {
            val settings = com.galstruo.app.data.SettingsStore(context).uiSettings.first()
            if (!settings.webdavEnabled) null else exchange(context,settings,vault,upload)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { "自动接力未完成，已保留本机进度" }
    }

    @Synchronized
    internal fun exchange(context: android.content.Context, settings: UiSettings, vault: SaveVault, upload: Boolean): String? {
        val prefs = records(context,vault)
        val identity = binding(settings,vault)
        if (prefs.getString("binding",null) != identity) return "游戏版本或云盘账号已变，请重新开启自动接力"
        val code = java.util.UUID.nameUUIDFromBytes(vault.relayKey().toByteArray())
        val request = Request.Builder()
            .url(fileUrl(settings.webdavUrl).removeSuffix(FILE_NAME) + "GalAether-save-$code.zip")
            .header("Authorization", Credentials.basic(settings.webdavUser,settings.webdavPassword))
        val oldTag = prefs.getString("etag",null)
        val base = prefs.getString("base",null)
        val local = vault.localVersion()
        val current = vault.moments().find { it.id == vault.current() }
        val conflictId = prefs.getString("conflict", null)
        if (conflictId != null) {
            val pending = vault.moments().firstOrNull { it.id == conflictId }
            if (pending != null && current?.id == conflictId && pending.fingerprint == local) {
                prefs.edit().putString("etag",prefs.getString("remote",null)).putString("base",local)
                    .remove("conflict").remove("remote").commit()
                return "已选用接力存档"
            }
            if (pending != null) return "两端进度不同。可在时光机恢复「${pending.title}」或手动上传本机进度"
            prefs.edit().remove("conflict").remove("remote").commit()
        }
        if (upload) {
            if (current == null || current.fingerprint != local || local == base) return null
            if (oldTag == null) request.header("If-None-Match","*") else request.header("If-Match",oldTag)
            request.put(vault.outgoing(current.id).asRequestBody())
        } else {
            if (oldTag != null) request.header("If-None-Match",oldTag)
            request.get()
        }
        val http = currentClient().newBuilder().followRedirects(false).followSslRedirects(false)
            .callTimeout(if (upload) 35L else 8L,TimeUnit.SECONDS).build()
        http.newCall(request.build()).execute().use { response ->
            if (prefs.getString("binding",null) != identity) return null
            if (!upload && response.code == 304) return null
            if (!upload && response.code == 404) {
                if (oldTag != null) return "云端存档已移除，已暂停覆盖"
                return null
            }
            if (response.code == 412) return "云端也有新进度，未覆盖。下次启动时会接收"
            check(response.isSuccessful)
            val tag = response.header("ETag")?.takeIf { it.startsWith('"') && it.endsWith('"') && it.length > 2 }
            if (upload) {
                if (tag == null) return "已上传，云盘未返回版本号，下次启动时再核对"
                prefs.edit().putString("etag",tag).putString("base",local).commit()
                return "进度已接力到云盘"
            }
            if (tag == null) return "云盘不支持版本校验，请使用手动接力"
            val incoming = vault.receive(checkNotNull(response.body).byteStream(), reuse = true)
            if (prefs.getString("binding",null) != identity) return null
            val same = incoming.fingerprint == local
            val conflict = !same && vault.inspect().count > 0 && base != local
            if (conflict) {
                prefs.edit().putString("conflict",incoming.id).putString("remote",tag).commit()
                return "两端进度不同，已保留本机。可在时光机恢复「${incoming.title}」"
            }
            if (!same) vault.restore(incoming.id,local)
            prefs.edit().putString("etag",tag).putString("base",vault.localVersion())
                .remove("conflict").remove("remote").commit()
            return if (same) null else "已接收云端进度"
        }
    }

    private fun fileUrl(url: String): String {
        val base = url.trim().trimEnd('/')
        return if (base.endsWith(FILE_NAME)) base else "$base/$FILE_NAME"
    }

    private fun request(url: String, user: String, password: String): Request.Builder =
        Request.Builder()
            .url(fileUrl(url))
            .header("Authorization", Credentials.basic(user, password))
            .header("User-Agent", "GalAether")

    /** 上传备份文件(覆盖式写入) */
    suspend fun push(url: String, user: String, password: String, json: String): Unit =
        withContext(Dispatchers.IO) {
            val req = request(url, user, password)
                .put(json.toRequestBody())
                .build()
            val resp = currentClient().newCall(req).execute()
            if (!resp.isSuccessful) throw IOException("WebDAV 上传失败(状态码 ${resp.code})")
        }

    /** 下载备份内容;云端还没有备份文件(404)时返回 null */
    suspend fun fetch(url: String, user: String, password: String): String? =
        withContext(Dispatchers.IO) {
            val resp = currentClient().newCall(request(url, user, password).build()).execute()
            if (resp.code == 404) return@withContext null
            if (!resp.isSuccessful) return@withContext null
            resp.readJson()
        }

    /** 测试连接:成功返回"连接成功"提示,失败返回原因(不抛异常,给界面弹提示用) */
    suspend fun test(url: String, user: String, password: String): String =
        withContext(Dispatchers.IO) {
            try {
                val req = request(url, user, password)
                    .method("PROPFIND", null)
                    .header("Depth", "0")
                    .build()
                val resp = currentClient().newCall(req).execute()
                when (resp.code) {
                    in 200..299 -> "连接成功,可以开始同步"
                    401 -> "账号或密码不正确"
                    404 -> "服务器地址不对,找不到 WebDAV 目录"
                    else -> "连接失败(状态码 ${resp.code}),请检查地址"
                }
            } catch (e: Exception) {
                "连接失败:${e.message ?: "网络不可用"}"
            }
        }
}
