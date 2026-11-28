package com.galstruo.app.data.netdisk

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.galstruo.app.core.AppLog
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 网盘 Cookie 保险库。
 *
 * ## 为什么要加密
 * 接口文档 §8 踩坑清单第 12 条：
 * > **WebView Cookie 明文存 → 账号被盗 → Keystore 加密**
 *
 * 这里面存的是用户的网盘登录凭据。明文存进 SharedPreferences 意味着：
 * root 设备、备份文件、或者任何能读应用数据目录的东西都能直接拿到，
 * 然后就能完全控制用户的网盘账号。
 *
 * ## 实现方式
 * - Android Keystore 生成一把 AES-256 密钥，**密钥本身永远不出 Keystore**
 *   （存在 TEE / StrongBox 里，连 App 自己都读不出原始字节）
 * - 每次加密用随机 IV，AES/GCM 模式（同时保证机密性和完整性）
 * - 密文 + IV 一起存 SharedPreferences
 *
 * ## 为什么 GCM 而不是 CBC
 * CBC 只能加密，不能防篡改 —— 攻击者可以翻转密文位来改变解密结果。
 * GCM 自带认证标签，密文被改过解密会直接失败，而不是给你一段错误数据。
 *
 * ## 一个必须处理的现实
 * 用户在系统设置里"清除应用数据"、或者恢复备份到新设备时，
 * Keystore 里的密钥不会跟着走。此时旧密文解不开 ——
 * 这是**正确行为**（否则等于密钥没保护），但必须优雅降级为"未登录"，
 * 而不是崩溃。
 */
object NetdiskCookieVault {

    private const val PREFS = "netdisk_cookies"
    private const val KEY_ALIAS = "galstruo_netdisk_cookie_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    /**
     * 保存某个网盘的 Cookie。
     *
     * @param panKey 网盘标识（见 [NetdiskLogin.Pan]），用作存储键
     */
    fun save(panKey: String, cookie: String) {
        val p = prefs ?: return
        if (cookie.isBlank()) return
        runCatching {
            val encrypted = encrypt(cookie)
            p.edit().putString(panKey, encrypted).apply()
        }.onFailure {
            AppLog.w("保存 $panKey 的 Cookie 失败", it)
        }
    }

    /**
     * 读取某个网盘的 Cookie。
     *
     * 解不开（密钥丢失/密文损坏）时返回 null 并清掉那条脏数据 ——
     * 让它退化成"未登录"，用户重新登录一次就好，
     * 而不是每次读取都抛异常。
     */
    fun load(panKey: String): String? {
        val p = prefs ?: return null
        val blob = p.getString(panKey, null) ?: return null
        return runCatching {
            decrypt(blob)
        }.getOrElse {
            AppLog.w("$panKey 的 Cookie 解密失败，按未登录处理", it)
            p.edit().remove(panKey).apply()
            null
        }
    }

    /** 这个网盘是否已登录 */
    fun has(panKey: String): Boolean = !load(panKey).isNullOrBlank()

    /** 清除某个网盘（退出登录） */
    fun clear(panKey: String) {
        prefs?.edit()?.remove(panKey)?.apply()
    }

    /** 清除全部（"退出所有网盘"） */
    fun clearAll() {
        prefs?.edit()?.clear()?.apply()
    }

    /** 已登录的网盘 key 集合 */
    fun loggedInPans(): Set<String> {
        val p = prefs ?: return emptySet()
        return p.all.keys.filter { key -> !load(key).isNullOrBlank() }.toSet()
    }

    // ============================================================
    // 加解密
    // ============================================================

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val gen = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore",
        )
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                // 不需要用户认证：网盘解析是后台行为，
                // 要求指纹的话每次下载都要按一次，不可用
                .setUserAuthenticationRequired(false)
                .build()
        )
        return gen.generateKey()
    }

    /** 加密 → Base64(IV + 密文)。IV 和密文一起存，解密时拆开 */
    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + body.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(body, 0, combined, iv.size, body.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(blob: String): String {
        val combined = Base64.decode(blob, Base64.NO_WRAP)
        // GCM 标准 IV 是 12 字节
        val ivSize = 12
        if (combined.size <= ivSize) throw IllegalStateException("密文过短")
        val iv = combined.copyOfRange(0, ivSize)
        val body = combined.copyOfRange(ivSize, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }
}
