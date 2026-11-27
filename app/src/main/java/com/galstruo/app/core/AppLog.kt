package com.galstruo.app.core

import android.util.Log

/**
 * 统一日志。生产构建里 `Log.w`/`Log.e` 保留(便于用户报障时抓 logcat),
 * `Log.d` 只在 debug 输出。
 *
 * 为什么需要它:原代码里大量 `runCatching { ... }` **完全吞掉异常**,
 * 磁盘满/权限/JSON 损坏全部变成"数据静默丢失"。日志是这类问题的唯一线索。
 */
object AppLog {

    private const val TAG = "GalAether"

    fun d(msg: String) {
        if (com.galstruo.app.BuildConfig.DEBUG) Log.d(TAG, msg)
    }

    fun w(msg: String, t: Throwable? = null) {
        Log.w(TAG, msg, t)
    }

    fun e(msg: String, t: Throwable? = null) {
        Log.e(TAG, msg, t)
    }
}

/**
 * 一次性写入结果 —— 让调用方能判断"内存改了但盘没写成功"。
 *
 * 这是对原设计最重要的修正:`persist()` 之前返回 Unit、异常全吞,
 * 于是用户看到界面变了、重启后数据没了,且没有任何提示。
 */
sealed interface WriteResult {
    data object Ok : WriteResult
    data class Failed(val reason: String) : WriteResult
}

private fun Throwable.describe(): String =
    "${this::class.java.simpleName}: ${message ?: "无详细信息"}"
