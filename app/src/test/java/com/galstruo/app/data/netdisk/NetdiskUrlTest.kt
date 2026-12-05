package com.galstruo.app.data.netdisk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [NetdiskUrl] 的纯逻辑测试：域名识别、提取码、URL 规范化。
 *
 * ## 为什么这一层最值得测
 * 它不碰网络，跑得飞快，但**每一个 bug 都会直接让某家网盘完全不可用**：
 * - 域名认错 → 链接交给错误的解析器 → Referer/Cookie 全错 → 必然失败
 * - 提取码漏抽 → 有码分享永远解析不了（而用户明明填对了码）
 * - 全角/编码没归一 → OkHttp 抛 IllegalArgumentException，用户看到"崩溃"
 *
 * 这几类错误在真机上极难复现（要看具体一条资源链接长什么样），
 * 所以必须在这里用穷举的 URL 变体钉死。
 */
class NetdiskUrlTest {

    // ============================================================
    // hostOf：一切识别的前提
    // ============================================================

    @Test
    fun `hostOf 处理各种协议与格式变体`() {
        val cases = mapOf(
            "https://pan.quark.cn/s/abc" to "pan.quark.cn",
            "http://pan.quark.cn/s/abc" to "pan.quark.cn",
            // 大写协议名 —— 旧 LanzouResolver 就栽在这里（lowercase 在 removePrefix 之后）
            "HTTPS://PAN.QUARK.CN/S/ABC" to "pan.quark.cn",
            // 协议相对
            "//pan.quark.cn/s/abc" to "pan.quark.cn",
            // 剪掉协议（资源站常见）
            "pan.quark.cn/s/abc" to "pan.quark.cn",
            // 带端口
            "https://pan.quark.cn:443/s/abc" to "pan.quark.cn",
            // 末尾 FQDN 点
            "https://pan.quark.cn./s/abc" to "pan.quark.cn",
            // 前后被中文标点包住（从 QQ/微信复制）
            "「https://pan.quark.cn/s/abc」" to "pan.quark.cn",
            // 带 userinfo 的伪装
            "https://user:pass@pan.quark.cn/s/abc" to "pan.quark.cn",
            // 空白
            "  https://pan.quark.cn/s/abc  " to "pan.quark.cn",
        )
        cases.forEach { (input, expected) ->
            assertEquals("hostOf($input)", expected, NetdiskUrl.hostOf(input))
        }
    }

    @Test
    fun `hostOf 对垃圾输入返回空串而不是猜一个`() {
        assertEquals("", NetdiskUrl.hostOf(""))
        assertEquals("", NetdiskUrl.hostOf("   "))
        // 纯路径没有 host
        assertEquals("", NetdiskUrl.hostOf("/s/abc"))
    }

    /**
     * 后缀匹配必须卡 `.` 边界。
     *
     * 这一条锁的是**安全相关**的行为：域名判定写宽了，
     * 解析器会把用户的登录 Cookie 发到一个攻击者控制的主机。
     */
    @Test
    fun `hostMatches 卡点边界 不会被子域串或假域骗过`() {
        val suffixes = listOf("lanzou.com", "quark.cn")

        // 正例
        assertTrue(NetdiskUrl.hostMatches("lanzou.com", suffixes))
        assertTrue(NetdiskUrl.hostMatches("wwi.lanzoup.com".replace("lanzoup", "lanzou"), suffixes))
        assertTrue(NetdiskUrl.hostMatches("pan.quark.cn", suffixes))
        assertTrue(NetdiskUrl.hostMatches("m.pan.quark.cn", suffixes))

        // 反例：假域名
        assertFalse("notlanzou.com 不是 lanzou.com", NetdiskUrl.hostMatches("notlanzou.com", suffixes))
        assertFalse(
            "lanzou.com.attacker.io 不是 lanzou.com",
            NetdiskUrl.hostMatches("lanzou.com.attacker.io", suffixes),
        )
        assertFalse(
            "quark.cn.evil.com 不是 quark.cn",
            NetdiskUrl.hostMatches("quark.cn.evil.com", suffixes),
        )
        assertFalse(NetdiskUrl.hostMatches("", suffixes))
    }

    // ============================================================
    // 全角 / 编码归一
    // ============================================================

    @Test
    fun `toHalfWidth 处理全角字符与零宽字符`() {
        // 用户从微信复制：全角冒号、全角斜杠、全角问号等号、全角数字
        val input = "https：//pan.quark.cn/s/abc１２３４？pwd＝１２３４"
        val out = NetdiskUrl.toHalfWidth(input)
        assertEquals("https://pan.quark.cn/s/abc1234?pwd=1234", out)

        // 全角空格 U+3000
        assertEquals("a b", NetdiskUrl.toHalfWidth("a\u3000b"))
        // 零宽空格 / ZWJ / BOM
        assertEquals("ab", NetdiskUrl.toHalfWidth("a\u200Bb\uFEFF"))
        // 中文正文字符本身不受影响（中文句号 U+3002 / 顿号 U+3001 不在转换区）
        assertEquals("大小。一、二", NetdiskUrl.toHalfWidth("大小。一、二"))
        // 但全角冒号（U+FF1A）在 ASCII 转换区，会变成半角 `:` —— 这是**想要的**，
        // 否则 `？pwd＝` 这类性质的全角语法符号永远匹配不到
        assertEquals("提取码:1234", NetdiskUrl.toHalfWidth("提取码：1234"))
    }

    @Test
    fun `sanitize 去掉空白让链接能直接发给 OkHttp`() {
        assertEquals(
            "https://pan.quark.cn/s/abc",
            NetdiskUrl.sanitize("  https://pan.quark.cn/s/abc \n\t"),
        )
        // 全角转半角 + 去空白组合
        assertEquals(
            "https://pan.quark.cn/s/abc?pwd=1234",
            NetdiskUrl.sanitize("https：//pan.quark.cn/s/abc？pwd＝1234"),
        )
    }

    @Test
    fun `decodePercentTwice 处理双重编码`() {
        // 一次编码
        assertEquals(
            "https://pan.quark.cn/s/abc?pwd=1234",
            NetdiskUrl.decodePercentTwice("https%3A%2F%2Fpan.quark.cn%2Fs%2Fabc%3Fpwd%3D1234"),
        )
        // 两次编码（资源站塞进自己的查询参数时会发生）
        assertEquals(
            "https://pan.quark.cn/s/abc?pwd=1234",
            NetdiskUrl.decodePercentTwice("https%253A%252F%252Fpan.quark.cn%252Fs%252Fabc%253Fpwd%253D1234"),
        )
        // 非法百分号序列不能抛异常（这层不能成为失败点）
        assertEquals("100% pure", NetdiskUrl.decodePercentTwice("100% pure"))
        // 截断的多字节序列：URLDecoder 会解成 U+FFFD 替换字符而不是抛异常 ——
        // 那会**静默损坏** URL，所以要保留原文
        assertEquals("https://a.com/%E4%B8", NetdiskUrl.decodePercentTwice("https://a.com/%E4%B8"))
    }

    @Test
    fun `normalize 补协议并去掉尾部斜杠`() {
        assertEquals("https://pan.quark.cn/s/abc", NetdiskUrl.normalize("pan.quark.cn/s/abc/"))
        assertEquals("https://pan.quark.cn/s/abc", NetdiskUrl.normalize("https://pan.quark.cn/s/abc///"))
        assertEquals("https://pan.quark.cn/s/abc?pwd=1", NetdiskUrl.normalize("https://pan.quark.cn/s/abc?pwd=1"))
    }

    // ============================================================
    // 域名识别：每家网盘的全部变体
    // ============================================================

    /**
     * 用户点名要覆盖的**全部域名变体**。
     *
     * 这张表就是"哪些链接算能解析"的规格说明，测试直接跑它。
     */
    @Test
    fun `夸克的全部域名变体`() {
        listOf(
            "https://pan.quark.cn/s/abc123",
            "https://m.pan.quark.cn/s/abc123",
            "https://pan.quark.cn/s/abc123#/list",
            "https://PAN.QUARK.CN/s/abc123",
            "pan.quark.cn/s/abc123",
            "https://pan.quark.cn/s/abc123?entry=share_minoh5&pwd=4f2a",
        ).forEach {
            assertEquals("夸克变体: $it", NetdiskResolver.Pan.QUARK, NetdiskResolver.Pan.of(it))
        }
    }

    @Test
    fun `UC 的全部域名变体`() {
        listOf(
            "https://drive.uc.cn/s/abc123",
            "https://fast.uc.cn/s/abc123",
            "https://drive.uc.cn/s/abc123?pwd=4f2a",
            "drive.uc.cn/s/abc123#/list",
        ).forEach {
            assertEquals("UC变体: $it", NetdiskResolver.Pan.UC, NetdiskResolver.Pan.of(it))
        }
    }

    @Test
    fun `天翼的全部域名变体`() {
        listOf(
            "https://cloud.189.cn/t/AbCdEf123",
            "https://h5.cloud.189.cn/share.html#/t/AbCdEf123",
            "https://cloud.189.cn/web/share?code=AbCdEf123",
            "https://cloud.189.cn/t/AbCdEf123?pwd=1234",
        ).forEach {
            assertEquals("天翼变体: $it", NetdiskResolver.Pan.TIANYI, NetdiskResolver.Pan.of(it))
        }
    }

    @Test
    fun `移动云盘与彩云必须区分开`() {
        // 移动云盘
        listOf(
            "https://yun.139.com/shareweb/#/w/i/abc123",
            "https://yun.139.com/w/i/abc123",
            "https://mcloud.139.com/x",
        ).forEach {
            assertEquals("移动变体: $it", NetdiskResolver.Pan.YIDONG, NetdiskResolver.Pan.of(it))
        }
        // 彩云（个人云）—— 不能和移动混淆
        listOf(
            "https://caiyun.139.com/m/i?abc123",
            "https://caiyun.139.com/w/i/abc123",
        ).forEach {
            assertEquals("彩云变体: $it", NetdiskResolver.Pan.CAIYUN, NetdiskResolver.Pan.of(it))
        }
    }

    @Test
    fun `迅雷的域名变体`() {
        listOf(
            "https://pan.xunlei.com/s/abc123",
            "https://pan.xunlei.com/s/abc123?pwd=abcd",
            "https://pan.xunlei.com/s/abc123#",
        ).forEach {
            assertEquals("迅雷变体: $it", NetdiskResolver.Pan.XUNLEI, NetdiskResolver.Pan.of(it))
        }
    }

    @Test
    fun `百度的三个域名都要认 含企业盘`() {
        listOf(
            "https://pan.baidu.com/s/1AbCdEf",
            "https://yun.baidu.com/s/1AbCdEf",
            // ★ 企业盘 —— 旧 isBaidu / panOfUrl 都漏了它
            "https://eyun.baidu.com/s/1AbCdEf",
            "https://pan.baidu.com/share/init?surl=1AbCdEf",
            "https://pan.baidu.com/s/1AbCdEf#list/path=%2F",
        ).forEach {
            assertEquals("百度变体: $it", NetdiskResolver.Pan.BAIDU, NetdiskResolver.Pan.of(it))
        }
    }

    @Test
    fun `阿里的新旧域名都要认`() {
        listOf(
            "https://www.aliyundrive.com/s/abc123",
            "https://aliyundrive.com/s/abc123",
            "https://www.alipan.com/s/abc123",
            "https://alipan.com/s/abc123",
            "https://www.alipan.com/s/abc123?pwd=abcd",
        ).forEach {
            assertEquals("阿里变体: $it", NetdiskResolver.Pan.ALIYUN, NetdiskResolver.Pan.of(it))
        }
    }

    @Test
    fun `蓝奏的全部镜像域`() {
        listOf(
            "https://wwi.lanzoup.com/b00vbmf4d",
            "https://xxx.lanzoux.com/iabc123",
            "https://pan.lanzou.com/abc",
            "https://xx.lanzoui.com/xyz",
            "https://a.lanzouw.com/b00",
            "https://b.lanzoub.com/c00",
            "https://c.lanzoue.com/d00",
            "https://d.lanzouy.com/e00",
            // 无 lanzou 前缀的独立短域（用户明确点名要覆盖）
            "https://www.lanzn.com/b00abc",
            "https://lanzn.com/b00abc",
        ).forEach {
            assertEquals("蓝奏变体: $it", NetdiskResolver.Pan.LANZOU, NetdiskResolver.Pan.of(it))
        }
    }

    @Test
    fun `蓝奏优享和蓝奏云不能互相吞掉`() {
        // ilanzou.com 不是 lanzou.com 的后缀 —— 这两个必须分开
        assertEquals(
            NetdiskResolver.Pan.I_LANZOU,
            NetdiskResolver.Pan.of("https://www.ilanzou.com/s/abc"),
        )
        assertEquals(
            NetdiskResolver.Pan.LANZOU,
            NetdiskResolver.Pan.of("https://www.lanzou.com/s/abc"),
        )
    }

    @Test
    fun `123 的全部域名变体`() {
        listOf(
            "https://www.123pan.com/s/abc-def",
            "https://123pan.com/s/abc-def",
            "https://www.123684.com/s/abc-def",
            "https://www.123865.com/s/abc-def",
            "https://www.123912.com/s/abc-def",
            "https://www.123pan.cn/s/abc-def",
            "https://123952.com/s/abc-def",
        ).forEach {
            assertEquals("123变体: $it", NetdiskResolver.Pan.PAN123, NetdiskResolver.Pan.of(it))
        }
    }

    @Test
    fun `光亚的域名变体`() {
        listOf(
            "https://www.guangyapan.com/s/abc123",
            "https://share.guangyapan.com/s/abc123",
            "https://guangyapan.com/s/abc123",
            "https://www.gypan.com/s/abc123",
        ).forEach {
            assertEquals("光亚变体: $it", NetdiskResolver.Pan.GUANGYA, NetdiskResolver.Pan.of(it))
        }
    }

    @Test
    fun `无解析器的网盘仍然能被认出来 只是 canResolve 为 false`() {
        // 认出网盘（界面能显示正确名字）和"能解析"是**两件事**。
        // 这条锁的是"认出"这一半。
        val cases = mapOf(
            "https://feijipan.com/s/abc" to NetdiskResolver.Pan.FEIJI,
            "https://pan.wo.cn/s/abc" to NetdiskResolver.Pan.LIANTONG,
            "https://1drv.ms/u/s!abc" to NetdiskResolver.Pan.ONEDRIVE,
            "https://drive.google.com/file/d/abc" to NetdiskResolver.Pan.GDRIVE,
            "https://url97.ctfile.com/f/abc-123" to NetdiskResolver.Pan.CTFILE,
            "https://mega.nz/file/abc" to NetdiskResolver.Pan.MEGA,
            "https://share.nekogal.top/x/abc" to NetdiskResolver.Pan.NEKOGAL,
        )
        cases.forEach { (url, pan) ->
            assertEquals("认出: $url", pan, NetdiskResolver.Pan.of(url))
        }
    }

    // ============================================================
    // 假域名不能骗过识别（安全相关）
    // ============================================================

    @Test
    fun `假域名与查询参数注入都不能骗过域名识别`() {
        val attacks = listOf(
            // 查询参数里冒充
            "https://evil.example/?u=pan.quark.cn/s/abc",
            "https://evil.example/?redirect=https://pan.baidu.com/s/1abc",
            // 子域名后缀冒充
            "https://pan.quark.cn.attacker.io/s/abc",
            "https://cloud.189.cn.evil.com/t/abc",
            "https://notlanzou.com/b00",
            "https://guangyapan.com.evil.io/s/abc",
            "https://123pan.com.evil.io/s/abc",
            // userinfo 冒充
            "https://pan.quark.cn@evil.io/s/abc",
        )
        attacks.forEach { url ->
            assertEquals(
                "不该被认成真实网盘: $url",
                NetdiskResolver.Pan.OTHER,
                NetdiskResolver.Pan.of(url),
            )
        }
    }

    // ============================================================
    // 提取码
    // ============================================================

    @Test
    fun `提取码覆盖各种参数名`() {
        val cases = mapOf(
            "https://pan.quark.cn/s/abc?pwd=4f2a" to "4f2a",
            "https://pan.quark.cn/s/abc?password=abcd" to "abcd",
            "https://pan.quark.cn/s/abc?passcode=xy12" to "xy12",
            "https://cloud.189.cn/t/abc?code=8899" to "8899",
            "https://pan.baidu.com/s/1abc?extract_code=zz11" to "zz11",
            "https://pan.baidu.com/s/1abc?sharepwd=qq22" to "qq22",
            // & 形式（不是第一个参数）
            "https://pan.quark.cn/s/abc?entry=share&pwd=1234" to "1234",
            // 大小写不敏感
            "https://pan.quark.cn/s/abc?PWD=1A2B" to "1A2B",
            "https://pan.quark.cn/s/abc?Pwd=1a2b" to "1a2b",
        )
        cases.forEach { (url, expected) ->
            assertEquals("提取码: $url", expected, NetdiskUrl.extractPassword(url))
        }
    }

    @Test
    fun `提取码覆盖 hash 片段形态`() {
        // SPA 路由把码放在 # 后面
        assertEquals("1234", NetdiskUrl.extractPassword("https://pan.quark.cn/s/abc#pwd=1234"))
        assertEquals("abcd", NetdiskUrl.extractPassword("https://pan.quark.cn/s/abc#/list?pwd=abcd"))
    }

    @Test
    fun `提取码覆盖 URL 编码形态`() {
        // 参数值本身被编码
        assertEquals("1234", NetdiskUrl.extractPassword("https://x.com/s/a?pwd=%31%32%33%34"))
        // 整个链接被编码一次（解一次能拿到 ?pwd=）
        assertEquals(
            "1234",
            NetdiskUrl.extractPassword("https://x.com/s/a%3Fpwd%3D1234"),
        )
        // 整个链接被编码两次 —— 旧正则在这里 100% 拿不到码
        assertEquals(
            "1234",
            NetdiskUrl.extractPassword("https://x.com/s/a%253Fpwd%253D1234"),
        )
    }

    @Test
    fun `提取码覆盖全角字符形态`() {
        // 从微信复制后标点变全角
        assertEquals("1234", NetdiskUrl.extractPassword("https://x.com/s/a？pwd＝1234"))
        assertEquals("abcd", NetdiskUrl.extractPassword("https://x.com/s/a？pwd＝abcd"))
    }

    @Test
    fun `提取码覆盖中文说明文字`() {
        val cases = mapOf(
            "https://pan.quark.cn/s/abc 提取码：4f2a" to "4f2a",
            "https://pan.quark.cn/s/abc 提取码:4f2a" to "4f2a",
            "https://pan.quark.cn/s/abc 提取码 4f2a" to "4f2a",
            "链接 https://pan.quark.cn/s/abc 密码：abcd" to "abcd",
            "https://pan.quark.cn/s/abc [4f2a]" to "4f2a",
            "https://pan.quark.cn/s/abc 【4f2a】" to "4f2a",
        )
        cases.forEach { (text, expected) ->
            assertEquals("说明文字: $text", expected, NetdiskUrl.extractPassword(text))
        }
    }

    @Test
    fun `没有提取码时返回 null 而不是空串`() {
        // ★ 这条很关键：返回空串会被解析器当成"有密码但为空"，
        // 反而把**无密码**分享也搞失败（各解析器里 password.isNullOrBlank() 的分支）
        assertNull(NetdiskUrl.extractPassword("https://pan.quark.cn/s/abc"))
        assertNull(NetdiskUrl.extractPassword(null))
        assertNull(NetdiskUrl.extractPassword(""))
        assertNull(NetdiskUrl.extractPassword("   "))
        // 参数存在但值为空
        assertNull(NetdiskUrl.extractPassword("https://pan.quark.cn/s/abc?pwd="))
    }

    @Test
    fun `不会把无关数字误当提取码`() {
        // 版本号、日期、容量 —— 这些都不该被当成码。
        // 猜裸数字的代价是把所有无码分享都变成"提取码错误"。
        assertNull(NetdiskUrl.extractPassword("https://pan.quark.cn/s/GameName2024Version1"))
        assertNull(NetdiskUrl.extractPassword("大小：1234567890 字节"))
        assertNull(NetdiskUrl.extractPassword("https://a.com/s/x?entry=share_minoh5"))
    }

    @Test
    fun `长的参数值不会被误当作提取码`() {
        // 超过 12 位的通常是 token / id，不是提取码
        assertNull(NetdiskUrl.extractPassword("https://a.com/s/x?pwd=abcdefghijklmnopqrstuvwxyz"))
    }

    // ============================================================
    // 短链
    // ============================================================

    @Test
    fun `短链域名能被认出`() {
        listOf(
            "https://1drv.ms/u/s!abc",
            "https://t.cn/abc",
            "https://url.cn/abc",
            "https://dwz.cn/abc",
        ).forEach {
            assertTrue("短链: $it", NetdiskUrl.isShortLink(it))
        }
        assertFalse(NetdiskUrl.isShortLink("https://pan.quark.cn/s/abc"))
        assertFalse(NetdiskUrl.isShortLink(""))
    }

    @Test
    fun `短链缓存能写入和读取`() {
        NetdiskUrl.clearShortLinkCache()
        val short = "https://1drv.ms/u/s!cachetest"
        assertNull(NetdiskUrl.cachedShortLink(short))
        NetdiskUrl.cacheShortLink(short, "https://onedrive.live.com/x")
        assertEquals("https://onedrive.live.com/x", NetdiskUrl.cachedShortLink(short))
        NetdiskUrl.clearShortLinkCache()
        assertNull(NetdiskUrl.cachedShortLink(short))
    }

    // ============================================================
    // parse：一次性拿到网盘 + 码
    // ============================================================

    @Test
    fun `parse 一次性给出网盘与提取码`() {
        val p = NetdiskUrl.parse("https://pan.quark.cn/s/abc123?pwd=4f2a")
        assertEquals(NetdiskResolver.Pan.QUARK, p.pan)
        assertEquals("4f2a", p.password)
        assertTrue(p.normalized.startsWith("https://pan.quark.cn/s/abc123"))
    }

    @Test
    fun `parse 对全角链接也能正确拆解`() {
        val p = NetdiskUrl.parse("https：//pan.quark.cn/s/abc１２３？pwd＝4f2a")
        assertEquals(NetdiskResolver.Pan.QUARK, p.pan)
        assertEquals("4f2a", p.password)
    }
}
