package com.galstruo.app.data.archive

import com.galstruo.archive7z.NativeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * describeFailure 把 7-Zip 的错误代码翻译成普通人看得懂的中文。
 * 这里钉死：每个已知代码都有专门的话，不会退回到「错误代码 N」。
 */
class ExtractFailureTextTest {

    private val knownCodes = listOf(
        NativeResult.NEED_PASSWORD,
        NativeResult.WRONG_PASSWORD,
        NativeResult.MISSING_VOLUME,
        NativeResult.NOT_ARCHIVE,
        NativeResult.CORRUPT,
        NativeResult.UNSUPPORTED_METHOD,
        NativeResult.CANCELLED,
        NativeResult.IO_ERROR,
        NativeResult.DISK_FULL,
        NativeResult.OPEN_FAILED,
        NativeResult.OUT_OF_MEMORY,
    )

    @Test
    fun everyKnownCodeHasItsOwnPlainText() {
        val texts = knownCodes.map { describeFailure(it, null) }
        texts.forEach {
            assertTrue("不能是空的", it.isNotBlank())
            assertFalse("已知代码不该显示数字代码：" + it, it.contains("错误代码"))
        }
        assertEquals("每个代码的提示都应该不同", texts.size, texts.toSet().size)
    }

    @Test
    fun unknownCodeShowsTheNumber() {
        val s = describeFailure(-98765, null)
        assertTrue(s, s.contains("错误代码"))
        assertTrue(s, s.contains("-98765"))
    }

    @Test
    fun missingVolumeNamesTheFile() {
        val s = describeFailure(NativeResult.MISSING_VOLUME, "游戏.part2.rar")
        assertTrue(s, s.contains("「游戏.part2.rar」"))
        assertTrue(s, s.contains("分卷"))
    }

    @Test
    fun missingVolumeWithoutNameHasNoEmptyBrackets() {
        val s = describeFailure(NativeResult.MISSING_VOLUME, null)
        assertFalse(s, s.contains("「」"))
        assertTrue(s, s.startsWith("缺少分卷。"))
    }

    @Test
    fun needAndWrongAreDifferentMessages() {
        assertNotEquals(
            describeFailure(NativeResult.NEED_PASSWORD, null),
            describeFailure(NativeResult.WRONG_PASSWORD, null),
        )
    }
}
