package com.galstruo.app.data.library

import com.galstruo.app.engine.GameCheck
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SaveVaultTest {
    @get:Rule val temp = TemporaryFolder()
    private fun make(root: File): SaveVault {
        val game = File(root,"Summer").apply { mkdirs() }
        File(game,"Game.exe").writeText("game-code")
        File(game,"data.xp3").writeText("sample-resource")
        return SaveVault(game,File(root,"private"),mapOf("save" to File(game,"save"), "slots" to game))
    }
    @Test fun rewindProtectsCurrentAndBranchesWithoutErasingOtherSlots() {
        val root = temp.newFolder().canonicalFile
        val v = make(root)
        val slot = File(root,"Summer/save/line/slot1.sav")
        slot.parentFile!!.mkdirs()
        slot.writeText("A")
        val a = v.capture("first")!!
        assertNull(v.capture("unchanged",true))
        slot.writeText("B")
        val extra = File(slot.parentFile,"slot2.sav").apply { writeText("extra") }
        v.restore(a.id)
        assertEquals("A",slot.readText())
        assertEquals("extra",extra.readText())
        val undo = v.moments().single { it.id != a.id }
        slot.writeText("C")
        assertEquals(a.id,v.capture("branch")!!.parent)
        v.restore(undo.id)
        assertEquals("B",slot.readText())
    }
    @Test fun transferIsStagedAndCorruptOrUntrustedArchivesCannotWriteIntoGame() {
        val root = temp.newFolder().canonicalFile
        val one = make(root)
        File(root,"Summer/save1.dat").writeText("source")
        val original = one.capture("original")!!
        val other = temp.newFolder().canonicalFile
        val two = make(other)
        val slot = File(other,"Summer/save1.dat").apply { writeText("local") }
        val received = one.archive(original.id).inputStream().use { two.receive(it) }
        assertEquals("local",slot.readText())
        val bad = ByteArrayOutputStream().also { b ->
            ZipOutputStream(b).use { z ->
                z.putNextEntry(ZipEntry("save/../save1.dat"))
                z.write("bad".toByteArray())
            }
        }
        assertTrue(runCatching { two.receive(bad.toByteArray().inputStream()) }.isFailure)
        assertEquals("local",slot.readText())
        two.restore(received.id)
        assertEquals("source",slot.readText())
        two.archive(received.id).writeText("invalid")
        assertTrue(runCatching { two.restore(received.id) }.isFailure)
        assertEquals("source",slot.readText())
    }
    @Test fun automaticRetentionDoesNotDeleteManualOrWriteWhilePlaying() {
        val root = temp.newFolder().canonicalFile
        val v = make(root)
        val file = File(root,"Summer/save0.dat").apply { writeText("initial") }
        File(root,"Summer/game.dat").writeText("resource")
        val manual = v.capture("manual")!!
        assertEquals(1,manual.count)
        repeat(8) { file.writeText("point$it"); v.capture("return",true) }
        assertEquals(6,v.moments().count { it.auto })
        v.playLock().use { f ->
            f.channel.lock().use { assertTrue(runCatching { v.restore(manual.id) }.isFailure) }
        }
        assertEquals("point7", file.readText())
        v.restore(manual.id)
        assertEquals("initial", file.readText())
    }
    @Test fun duplicateAndSplitAnalysisUsesActualContent() {
        val dir = temp.newFolder().canonicalFile
        File(dir,"Summer.7z.001").writeText("abc")
        File(dir,"Summer.7z.003").writeText("def")
        assertFalse(GameCheck.files(dir).any { "内容相同" in it })
        File(dir,"copy.zip").writeText("abc")
        val report = GameCheck.files(dir)
        assertTrue(report.any { "Summer.7z.002" in it })
        assertTrue(report.any { "内容相同" in it })
    }
    @Test fun twoGamesWithSameNameCannotMixEngineOrTransferData() {
        val a = temp.newFolder().canonicalFile
        val b = temp.newFolder().canonicalFile
        val v1 = make(a)
        val v2 = make(b)
        val first = File(a,"Summer")
        val other = File(b,"Summer")
        File(other,"Game.exe").writeText("different-game")
        val map = temp.newFolder()
        assertEquals("Summer",SaveIdentity.directory(map,first))
        assertNotEquals("Summer",SaveIdentity.directory(map,other))
        assertEquals("Summer",SaveIdentity.directory(map,first))
        assertNotEquals(v1.relayKey(),v2.relayKey())
        File(first,"save1.dat").writeText("first")
        val m = v1.capture("A")!!
        assertTrue(runCatching { v1.outgoing(m.id).inputStream().use { v2.receive(it) } }.isFailure)
        assertTrue(v2.moments().isEmpty())
    }
    @Test fun interruptedMultiFileOperationIsRecoveredBeforePlaying() {
        val dir = temp.newFolder().canonicalFile
        val v = make(dir)
        val a = File(dir,"Summer/save1.dat").apply { writeText("old") }
        val b = File(dir,"Summer/save2.dat").apply { writeText("old") }
        val initial = v.capture("start")!!
        val stage = File(v.folder,"recovery").apply { mkdirs() }
        a.copyTo(File(stage,"old-0"))
        b.copyTo(File(stage,"old-1"))
        a.writeText("new")
        fun data(path:String,value:String) = SavePart(path,value.length.toLong(),java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray()).joinToString("") { "%02x".format(it) })
        val journal = RestoreJournal(initial.id,(1..2).map {
            val key="slots/save$it.dat"
            RestoreFile(data(key,"old"),data(key,"new"))
        })
        File(v.folder,"pending.json").writeText(com.google.gson.Gson().toJson(journal))
        assertTrue(runCatching { v.beginPlaying().close() }.isFailure)
        v.recover()
        assertEquals("old",a.readText())
        assertEquals("old",b.readText())
        assertFalse(File(v.folder,"pending.json").exists())
        v.playLock().use { operation ->
            operation.channel.lock().use {
                assertTrue(runCatching { v.beginPlaying().close() }.isFailure)
            }
        }
        v.beginPlaying().use {
            b.writeText("playing")
            assertTrue(runCatching { v.restore(initial.id) }.isFailure)
        }
        val restarted = make(dir)
        assertNotNull(restarted.finishPending())
        assertNull(restarted.finishPending())
    }
    @Test fun reverseVisitCannotClaimOldFilesOrCommonRoots() {
        val a = File(temp.newFolder(),"Game").canonicalFile.apply { mkdir() }
        val b = File(temp.newFolder(),"Game").canonicalFile.apply { mkdir() }
        val owners = temp.newFolder()
        val old = temp.newFolder()
        File(old,"slot.sav").writeText("A only")
        assertTrue(runCatching { SaveIdentity.directory(owners,b,listOf(old)) }.exceptionOrNull() is UnassignedSave)
        val isolated = SaveIdentity.directory(owners,b,listOf(old),false)
        assertNotEquals("Game",isolated)
        assertEquals("Game",SaveIdentity.directory(owners,a,listOf(old),true))
        assertEquals(isolated,SaveIdentity.directory(owners,b,listOf(old)))
        assertNotEquals("tyrano",SaveIdentity.directory(owners,File(a,"tyrano")))
        listOf(a,b).forEach {
            File(it,"Game.exe").writeText("shared")
            assertEquals("",SaveIdentity.signature(it))
            File(it,"www/data").mkdirs()
            File(it,"www/data/System.json").writeText(it.absolutePath)
        }
        assertNotEquals(SaveIdentity.signature(a),SaveIdentity.signature(b))
    }
}