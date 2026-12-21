package com.galstruo.app.engine

import android.content.Context
import android.util.AtomicFile
import com.galstruo.app.data.netdisk.NetdiskCookieVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class TranslationProfile(val address: String = "", val key: String = "",
                                 val text: String = "", val vision: String = "") {
    fun endpoint(models: Boolean = false): HttpUrl {
        require(key.all { it.code in 33..126 }) { "密钥含空格或不可用字符" }
        val url = requireNotNull(address.trim().toHttpUrlOrNull()) { "请填写 HTTPS 接口地址" }
        require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
            url.query == null && url.fragment == null) { "仅支持不含账号、参数的 HTTPS 地址" }
        val root = url.encodedPath.trimEnd('/').removeSuffix("/chat/completions")
            .removeSuffix("/models").ifEmpty { "/v1" }
        return url.newBuilder().encodedPath(root + if (models) "/models" else "/chat/completions").build()
    }
}

internal object TranslationService {
    private const val ALIAS = "galaether_translation_v1"
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir,"translation.cfg"))
    private val http by lazy { OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build() }

    suspend fun load(context: Context): TranslationProfile = withContext(Dispatchers.IO) {
        val source = file(context)
        if (!source.baseFile.exists()) return@withContext TranslationProfile()
        val data = JSONObject(NetdiskCookieVault.decrypt(source.readFully().decodeToString(),ALIAS))
        TranslationProfile(data.getString("address"),data.getString("key"),
            data.getString("text"),data.getString("vision"))
    }

    suspend fun save(context: Context, profile: TranslationProfile?) = withContext(Dispatchers.IO) {
        val f = file(context)
        if (profile == null) {
            f.delete()
            check(!f.baseFile.exists())
            return@withContext
        }
        profile.endpoint()
        require(profile.text.isNotBlank() || profile.vision.isNotBlank()) { "请选择或输入至少一个模型" }
        val data = JSONObject().put("address",profile.address).put("key",profile.key)
            .put("text",profile.text).put("vision",profile.vision)
        val sealed = NetdiskCookieVault.encrypt(data.toString(),ALIAS).encodeToByteArray()
        val out = f.startWrite()
        try {
            out.write(sealed)
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out)
            throw e
        }
        check(f.readFully().contentEquals(sealed))
    }

    private suspend fun request(profile: TranslationProfile, body: JSONObject? = null): JSONObject {
        val request = Request.Builder().url(profile.endpoint(body == null)).apply {
            if (profile.key.isNotBlank()) header("Authorization","Bearer ${profile.key}")
            if (body != null) post(body.toString().toRequestBody("application/json".toMediaType()))
        }.build()
        return suspendCancellableCoroutine { result ->
            val call = http.newCall(request)
            result.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    result.resumeWithException(IOException("连接失败，请检查网络和地址"))
                }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        val parsed = response.use {
                            if (!it.isSuccessful) throw IOException(when(it.code) {
                                401,403 -> "请检查 API Key 或模型权限"
                                404 -> "未找到接口或模型，请核对地址和名称"
                                429 -> "请求过于频繁或余额不足"
                                else -> "请求失败（HTTP ${it.code}）"
                            })
                            val source = checkNotNull(it.body).source()
                            if (source.request(2_097_153)) throw IOException("服务响应过大")
                            JSONObject(source.readUtf8())
                        }
                        result.resume(parsed)
                    } catch (e: Exception) {
                        result.resumeWithException(if (e is IOException) e else IOException("服务返回的格式不兼容"))
                    }
                }
            })
        }
    }

    suspend fun models(profile: TranslationProfile): List<String> {
        val data = request(profile).optJSONArray("data") ?: throw IOException("服务不提供模型列表，可手填名称")
        val ids = (0 until data.length()).mapNotNull { i ->
            data.optJSONObject(i)?.optString("id")?.trim()?.takeIf { it.length in 1..256 }
        }.distinct().sorted()
        if (ids.isEmpty()) throw IOException("没有可用模型，请检查权限或手填名称")
        return ids
    }

    suspend fun answer(profile: TranslationProfile, model: String, instruction: String,
                       input: String, limit: Int): String {
        require(model.isNotBlank()) { "请先选择模型" }
        val messages = JSONArray().put(JSONObject().put("role","system").put("content",instruction))
            .put(JSONObject().put("role","user").put("content",input))
        val data = request(profile,JSONObject().put("model",model).put("messages",messages).put("max_tokens",limit))
        return data.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?.optString("content","")?.takeIf { it.isNotBlank() && it != "null" }?.take(3000)
            ?: throw IOException("模型没有返回文字，请检查接口类型")
    }
}
