package com.galstruo.app.engine

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

/** One local database per game, shared by engine processes and excluded from system backup. */
internal class TranslationMemory(context: Context, id: String) {
    private val file = File(context.noBackupFilesDir,"dialogue-$id.db")
    private fun open() = SQLiteDatabase.openOrCreateDatabase(file,null).apply {
        execSQL("CREATE TABLE IF NOT EXISTS lines (source TEXT PRIMARY KEY, zh TEXT NOT NULL)")
    }

    @Synchronized
    fun find(lines: List<String>): Map<String,String> {
        if (lines.isEmpty() || !file.exists()) return emptyMap()
        return open().use { db ->
            val args = lines.joinToString(",") { "?" }
            db.rawQuery("SELECT source,zh FROM lines WHERE source IN ($args)",lines.toTypedArray()).use {
                buildMap { while (it.moveToNext()) put(it.getString(0),it.getString(1)) }
            }
        }
    }

    @Synchronized
    fun store(pairs: List<Pair<String,String>>, isCurrent: () -> Boolean = { true }) {
        // 与 clear 串行，迟到的上一轮响应不能把已经清掉的译文写回去。
        if (!isCurrent()) return
        open().use { db ->
            db.beginTransaction()
            try {
                pairs.forEach { (k,v) ->
                    db.execSQL("INSERT OR REPLACE INTO lines(source,zh) VALUES(?,?)",arrayOf(k,v))
                }
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
    }

    @Synchronized
    fun clear() {
        if (file.exists()) open().use { it.delete("lines",null,null) }
    }
}
