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

    @Volatile
    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    /**
     * 拿 SharedPreferences，**没 init 过就自己补一次**。
     *
     * ## 旧实现的坑
     * `save` / `load` 都以 `prefs ?: return` 开头。如果 [init] 因为任何原因
     * 没被调用（Application.onCreate 提前 return、进程被前台服务先拉起、
     * 单元测试直接调），那么：
     * - `save()` **静默什么都不做**，不报错、不写日志
     * - `load()` 永远返回 null → 界面显示"未登录"
     *
     * 用户表现就是"我明明登录了，一重启又要重新登录"。
     * 现在惰性自愈：只要 `GalAetherApp.appContext` 有值就补上 init ——
     * Context 由 Application 持有，不依赖 onCreate 的执行顺序。
     */
    private fun p(): android.content.SharedPreferences? {
        prefs?.let { return it }
        val ctx = runCatching { com.galstruo.app.GalAetherApp.appContext }.getOrNull() ?: return null
        init(ctx)
        return prefs
    }

    /**
     * 保存某个网盘的 Cookie。
     *
     * @param panKey 网盘标识（见 [NetdiskLogin.Pan]），用作存储键
     */
    fun save(panKey: String, cookie: String) {
        val p = p() ?: return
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
     * ## 解密失败**不要**删数据
     * 旧实现在解密失败时直接 `p.edit().remove(panKey)`，理由是"退化成未登录，
     * 用户重新登录一次就好"。这个假设是错的：解密失败最常见的来源不是
     * 密文损坏，而是 **Keystore 暂时不可用**（设备首次解锁前、系统升级中、
     * 某些 ROM 的 keystore 服务重启）。那一刻把密文删掉，等系统恢复后
     * 就**真的**只能重新登录了。
     *
     * 现在：解密失败只当作"这次读不到"，**保留密文**。
     * 真正的登出只走 [clear] / [clearAll] —— 那是用户主动动作。
     */
    fun load(panKey: String): String? {
        val p = p() ?: return null
        val blob = p.getString(panKey, null) ?: return null
        return runCatching {
            decrypt(blob)
        }.getOrElse {
            // 保留数据，只记日志。下次 Keystore 可用时还能读出来。
            AppLog.w("$panKey 的 Cookie 解密失败（已保留密文，未删除）", it)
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
        p()?.edit()?.clear()?.apply()
    }

    /** 已登录的网盘 key 集合 */
    fun loggedInPans(): Set<String> {
        val p = p() ?: return emptySet()
        return p.all.keys.filter { key -> !load(key).isNullOrBlank() }.toSet()
    }

    // ============================================================
    // 加解密
    // ============================================================

    @Synchronized
    private fun secretKey(alias: String): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val gen = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore",
        )
        gen.init(
            KeyGenParameterSpec.Builder(
                alias,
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

    /**
     * 加密 → Base64([1 字节 IV 长度][IV][密文])。
     *
     * ## 为什么要把 IV 长度也写进去
     * 旧格式是 `Base64(IV + 密文)`，解密时**硬编码 ivSize = 12**。
     * 但 GCM 的 IV 长度是 provider 相关的 —— Android Keystore 在不同
     * 厂商/系统版本上给的未必是 12 字节。一旦不是 12，解密会切错边界，
     * 要么抛 `IllegalStateException("密文过短")`，要么 GCM tag 校验失败。
     *
     * 现在自己把长度写在最前面，不再依赖任何 provider 默认值。
     */
    internal fun encrypt(plain: String, alias: String = KEY_ALIAS): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(alias))
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + body.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(body, 0, combined, 1 + iv.size, body.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    internal fun decrypt(blob: String, alias: String = KEY_ALIAS): String {
        val combined = Base64.decode(blob, Base64.NO_WRAP)
        if (combined.size < 2) throw IllegalStateException("密文过短")

        // 新格式：第 0 字节是 IV 长度（合理范围 8..32）
        val declared = combined[0].toInt() and 0xFF
        val iv: ByteArray
        val body: ByteArray
        if (declared in 8..32 && combined.size > 1 + declared) {
            iv = combined.copyOfRange(1, 1 + declared)
            body = combined.copyOfRange(1 + declared, combined.size)
        } else {
            // 兼容旧格式：没有长度前缀，按 12 字节切（旧数据只能这么读）
            val legacy = 12
            if (combined.size <= legacy) throw IllegalStateException("密文过短")
            iv = combined.copyOfRange(0, legacy)
            body = combined.copyOfRange(legacy, combined.size)
        }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(alias), GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }
}
