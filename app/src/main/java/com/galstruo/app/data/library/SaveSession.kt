package com.galstruo.app.data.library

import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.galstruo.app.engine.GameScanner
import kotlinx.coroutines.*
import java.io.File

internal fun LibraryEntry.saveRoot(): File {
    val dir = File(requireNotNull(localPath))
    if (runMode == RunMode.PC) return dir
    if (runMode == RunMode.ANDROID && krXp3 != null)
        return GameScanner.selectedLaunchFile(dir, krXp3, "xp3")?.parentFile ?: dir
    val (base, scan) = GameScanner.locate(dir)
    return if (scan.engine == com.galstruo.app.engine.EngineType.PC) dir else base
}

// 每次回到主界面扫描未结算会话。进程被回收或游戏仍在后台时，磁盘标记会保留到下次重试。
internal fun ComponentActivity.resumeSaveSessions() {
    lifecycleScope.launch {
        val result = withContext(Dispatchers.IO) {
            val base = File(noBackupFilesDir, "time-machine")
            var saved = 0
            var relay: String? = null
            var pending = 0
            for (folder in base.listFiles().orEmpty()) {
                val marker = File(folder,"session")
                if (!marker.isFile) continue
                try {
                    val v = SaveVault.forGame(applicationContext,marker.readText())
                    if (v.folder != folder) continue
                    var waiting = 0
                    while (v.inUse() && waiting++ < 6) delay(400)
                    if (v.inUse()) { pending++; continue }
                    if (v.finishPending() != null) saved++
                    com.galstruo.app.data.sync.WebDavSync.automatic(applicationContext,v,true)?.let { relay = it }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { pending++ }
            }
            when {
                pending > 0 -> "有游戏尚未完成备份，退出后回到游戏空间重试"
                relay != null -> relay
                saved > 0 -> "进度已备份到游戏空间"
                else -> null
            }
        }
        if (result != null) Toast.makeText(this@resumeSaveSessions,result,Toast.LENGTH_SHORT).show()
    }
}
