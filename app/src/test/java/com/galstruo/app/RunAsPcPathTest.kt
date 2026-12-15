package com.galstruo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 1.7.6 引擎失败页「用电脑模式运行」→ MainActivity 收到的路径校验（纯函数）。
 * MainActivity 对外公开，所以必须只接受：绝对路径、不带 ..、在游戏库里、真实文件夹、里面有 .exe。
 */
class RunAsPcPathTest {

    private val game = "/storage/emulated/0/Games/MyGame"

    private fun check(
        raw: String?,
        lib: Set<String> = setOf(game),
        dirs: Set<String> = setOf(game),
        exes: Set<String> = setOf(game),
    ): String? = resolveRunAsPcPath(
        raw = raw,
        inLibrary = { it in lib },
        isDirectory = { it in dirs },
        hasPcExe = { it in exes },
    )

    @Test
    fun validPath_isAccepted() {
        assertEquals(game, check(game))
    }

    @Test
    fun trailingSlash_isNormalized() {
        assertEquals(game, check("$game/"))
        assertEquals(game, check("  $game  "))
    }

    @Test
    fun nullOrBlank_isRejected() {
        assertNull(check(null))
        assertNull(check(""))
        assertNull(check("   "))
        assertNull(check("/"))
    }

    @Test
    fun relativePath_isRejected() {
        assertNull(check("Games/MyGame", lib = setOf("Games/MyGame"), dirs = setOf("Games/MyGame"), exes = setOf("Games/MyGame")))
    }

    @Test
    fun dotDot_isRejected() {
        val sneaky = "/storage/emulated/0/Games/../../data/data/x"
        assertNull(check(sneaky, lib = setOf(sneaky), dirs = setOf(sneaky), exes = setOf(sneaky)))
    }

    @Test
    fun notInLibrary_isRejected() {
        assertNull(check(game, lib = emptySet()))
    }

    @Test
    fun notADirectory_isRejected() {
        assertNull(check(game, dirs = emptySet()))
    }

    @Test
    fun noExe_isRejected() {
        assertNull(check(game, exes = emptySet()))
    }

    @Test
    fun fileUri_isRejected() {
        // 只收普通绝对路径；file: 前缀由引擎那边先转换好再发过来
        assertNull(check("file://$game"))
    }
}