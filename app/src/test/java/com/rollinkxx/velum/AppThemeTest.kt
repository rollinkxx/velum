package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Model tema dan penyimpanannya di [Prefs]; berjalan di JVM tanpa Android. */
class AppThemeTest {

    private val storage = FakeSharedPreferences()
    private val prefs = Prefs.forTest(storage)

    @Test
    fun defaultThemeIsHardwareForFreshInstall() {
        assertEquals(AppTheme.HARDWARE, prefs.theme)
        assertEquals(AppTheme.HARDWARE, AppTheme.DEFAULT)
    }

    @Test
    fun themePersistsAcrossPrefsInstances() {
        prefs.theme = AppTheme.OBSIDIAN
        val reopened = Prefs.forTest(storage)
        assertEquals(AppTheme.OBSIDIAN, reopened.theme)
    }

    @Test
    fun unknownStoredValueFallsBackToDefault() {
        storage.edit().putString(Prefs.K_THEME, "prism-legacy").commit()
        assertEquals(AppTheme.HARDWARE, prefs.theme)
    }

    @Test
    fun clearKeepsThemeChoice() {
        prefs.theme = AppTheme.OBSIDIAN
        prefs.clear()
        assertEquals("daftar ulang tidak boleh mengubah tema", AppTheme.OBSIDIAN, prefs.theme)
    }

    @Test
    fun clearAllReturnsToDefaultTheme() {
        prefs.theme = AppTheme.OBSIDIAN
        prefs.clearAll()
        assertEquals(AppTheme.HARDWARE, prefs.theme)
    }

    @Test
    fun keysAreDistinctStableIdentifiers() {
        assertEquals("obsidian", AppTheme.OBSIDIAN.key)
        assertEquals("hardware", AppTheme.HARDWARE.key)
        assertNotEquals(AppTheme.OBSIDIAN.key, AppTheme.HARDWARE.key)
        assertEquals(AppTheme.OBSIDIAN, AppTheme.fromKey("obsidian"))
        assertEquals(AppTheme.HARDWARE, AppTheme.fromKey("hardware"))
    }

    @Test
    fun dialogOrderIsStable() {
        assertTrue(AppTheme.entries.size == 2)
        assertEquals(AppTheme.OBSIDIAN, AppTheme.entries[0])
        assertEquals(AppTheme.HARDWARE, AppTheme.entries[1])
    }
}
