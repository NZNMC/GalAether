package com.galstruo.app.data.library

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class StoryCheckpointTest {
    @Test fun deletingAnIntermediateSaveKeepsBothBranchesAndOldLibrariesCanLoad() {
        val root = StoryCheckpoint()
        val fork = StoryCheckpoint(parent = root.id)
        val a = StoryCheckpoint(parent = fork.id, route = "A")
        val b = StoryCheckpoint(parent = fork.id, route = "B")
        val list = listOf(a, b, fork, root).withoutCheckpoint(fork.id)
        assertEquals(listOf(root.id, root.id, null), list.map { it.parent })
        val gson = Gson()
        val old = gson.fromJson("""{"gid":42,"name":"test"}""", LibraryEntry::class.java)
        assertTrue(old.checkpoints.isNullOrEmpty())
        assertEquals(list, gson.fromJson(gson.toJson(old.copy(checkpoints = list)), LibraryEntry::class.java).checkpoints)
    }
}
