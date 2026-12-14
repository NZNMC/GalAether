package com.galstruo.app.ui.components

import com.galstruo.app.data.archive.ExtractState
import org.junit.Assert.assertEquals
import org.junit.Test

/** 「解压」按钮上显示的字。用户只看这几个字判断现在在干什么，所以钉死。 */
class ExtractLabelTest {

    @Test
    fun idleShowsExtract() {
        assertEquals("解压", extractLabel(null))
    }

    @Test
    fun queuedPreparingCancelling() {
        assertEquals("排队中", extractLabel(ExtractState.Queued("r")))
        assertEquals("准备中", extractLabel(ExtractState.Preparing("r", "正在合并分卷")))
        assertEquals("正在取消", extractLabel(ExtractState.Cancelling("r")))
    }

    @Test
    fun runningShowsPercent() {
        assertEquals("解压中 50%", extractLabel(ExtractState.Running("r", 50, 100)))
        assertEquals("解压中 33%", extractLabel(ExtractState.Running("r", 1, 3)))
    }

    @Test
    fun runningUnknownTotalShowsZero() {
        assertEquals("解压中 0%", extractLabel(ExtractState.Running("r", 12345, 0)))
    }

    @Test
    fun runningNeverGoesOver100() {
        assertEquals("解压中 100%", extractLabel(ExtractState.Running("r", 300, 100)))
    }

    @Test
    fun hugeSizesDoNotOverflow() {
        val total = 40L * 1024 * 1024 * 1024 // 40 GB
        assertEquals("解压中 50%", extractLabel(ExtractState.Running("r", total / 2, total)))
    }
}
