package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UpdateFileStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun dirDibuatDanBeradaDiBawahCache() {
        val cache = folder.newFolder("cache")
        val dir = UpdateFileStore.dir(cache)
        assertTrue(dir.isDirectory)
        assertEquals(File(cache, "updates").absolutePath, dir.absolutePath)
    }

    @Test
    fun clearMenghapusSemuaBerkasUnduhan() {
        val cache = folder.newFolder("cache")
        val dir = UpdateFileStore.dir(cache)
        File(dir, "a.apk").writeText("a")
        File(dir, "b.apk").writeText("b")

        UpdateFileStore.clear(cache)

        assertEquals(0, dir.listFiles()?.size ?: 0)
    }

    @Test
    fun clearAmanSaatDirektoriBelumAda() {
        val cache = folder.newFolder("cache")
        UpdateFileStore.clear(cache)
        assertTrue(UpdateFileStore.dir(cache).isDirectory)
    }

    @Test
    fun deleteTidakMelemparUntukBerkasHilang() {
        val hilang = File(folder.root, "tidak-ada.apk")
        assertFalse(hilang.exists())
        UpdateFileStore.delete(hilang)
    }
}
