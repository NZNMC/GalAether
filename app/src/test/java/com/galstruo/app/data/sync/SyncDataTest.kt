package com.galstruo.app.data.sync

import com.galstruo.app.data.UiSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 备份数据的版本与隐私约定单测。
 *
 * 这几条都是**会造成真实损失**的约定,不是形式化的 getter 测试:
 * - `updatedAt` 默认值决定了云同步会不会误判"云端更新"然后覆盖本机;
 * - `forBackup()` 的字段清单决定了用户的邮箱/代理地址会不会被上传。
 */
class SyncDataTest {

    @Test
    fun `updatedAt 默认必须是 0 而不是当前时间`() {
        // 曾经写成 System.currentTimeMillis(),于是任何缺这个字段的旧备份
        // 解析出来都是"此刻更新",必然大于本机 lastSyncAt → 每次都覆盖本机。
        val data = BackupData()
        assertEquals(
            "BackupData.updatedAt 默认值必须是 0(表示未知),否则旧备份会被判定为最新",
            0L,
            data.updatedAt,
        )
    }

    @Test
    fun `缺 updatedAt 的 JSON 解析后仍是 0`() {
        // 模拟旧版本写入的 Gist / 被其它工具精简过的 WebDAV 文件
        val json = """{"version":1,"favorites":[],"history":[]}"""
        val data = SyncData.fromJson(json)
        assertNotNull("应能解析缺字段的旧备份", data)
        assertEquals(0L, data!!.updatedAt)
    }

    @Test
    fun `来自更新版本的备份会被拒绝`() {
        val future = BackupData(version = BackupData.CURRENT_VERSION + 1)
        val err = SyncData.checkVersion(future)
        assertNotNull("更新版本的备份必须拒绝导入", err)
        assertTrue("拒绝理由应提到版本", err!!.contains("版本") || err.contains("version"))
    }

    @Test
    fun `当前版本的备份允许导入`() {
        assertNull(SyncData.checkVersion(BackupData(version = BackupData.CURRENT_VERSION)))
    }

    @Test
    fun `旧版本备份允许导入`() {
        // 兼容:老用户手上是 v1 备份,不能因为版本低就拒绝
        assertNull(SyncData.checkVersion(BackupData(version = 1)))
    }

    @Test
    fun `备份不含任何凭据与本机通道配置`() {
        // 这是隐私承诺的核心:白名单里不能出现这些字段的非空值。
        // 用一个"全部字段都填了敏感值"的 UiSettings 来验证白名单确实在过滤。
        val dirty = UiSettings(
            githubToken = "ghp_SECRET_TOKEN",
            githubUser = "user@example.com",
            githubAvatar = "https://avatar.example.com/u.png",
            githubClientId = "Iv1_clientid",
            gistId = "gist123",
            webdavUrl = "https://dav.jianguoyun.com/dav/",
            webdavUser = "me@example.com",
            webdavPassword = "webdav_password",
            proxyHost = "10.0.0.1",
            proxyPort = 7890,
            downloadUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload",
        )
        val exported = dirty.forBackup()

        assertEquals("GitHub 令牌不能进备份", "", exported.githubToken)
        assertEquals("GitHub 用户名(通常是邮箱)不能进备份", "", exported.githubUser)
        assertEquals("Gist ID 不能进备份", "", exported.gistId)
        assertEquals("WebDAV 地址不能进备份", "", exported.webdavUrl)
        assertEquals("WebDAV 账号(通常是邮箱)不能进备份", "", exported.webdavUser)
        assertEquals("WebDAV 密码不能进备份", "", exported.webdavPassword)
        assertEquals("代理出口 IP 不能进备份", "", exported.proxyHost)
        assertEquals("本机目录 URI 不能进备份", "", exported.downloadUri)
    }

    @Test
    fun `备份保留纯偏好字段`() {
        // 反向验证:白名单不能把该同步的也过滤掉,
        // 否则跨设备同步就失去意义(主题/字号/剧透闸门应该跟着走)。
        val s = UiSettings(
            seedHue = 123,
            showNsfw = true,
            showRadarInList = false,
            showJapaneseNames = true,
        )
        val exported = s.forBackup()
        assertEquals(123, exported.seedHue)
        assertTrue(exported.showNsfw)
        assertEquals(false, exported.showRadarInList)
        assertTrue(exported.showJapaneseNames)
    }

    @Test
    fun `onboardingDone 不参与备份`() {
        // 否则跨设备同步会把新设备的新手引导翻回未完成,每次启动都弹引导
        val exported = UiSettings(onboardingDone = true).forBackup()
        assertEquals(
            "onboardingDone 必须是本机状态,不能随备份同步",
            false,
            exported.onboardingDone,
        )
    }
}
