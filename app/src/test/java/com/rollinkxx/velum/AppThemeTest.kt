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
    fun everyThemePersistsAcrossPrefsInstances() {
        for (theme in AppTheme.entries) {
            prefs.theme = theme
            assertEquals(theme, Prefs.forTest(storage).theme)
        }
    }

    @Test
    fun unknownStoredValueFallsBackToDefault() {
        storage.edit().putString(Prefs.K_THEME, "prism-legacy").commit()
        assertEquals(AppTheme.HARDWARE, prefs.theme)
    }

    @Test
    fun clearKeepsThemeChoice() {
        prefs.theme = AppTheme.FRONT_DEPTH
        prefs.clear()
        assertEquals("daftar ulang tidak boleh mengubah tema", AppTheme.FRONT_DEPTH, prefs.theme)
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
        assertEquals("front_depth", AppTheme.FRONT_DEPTH.key)
        assertNotEquals(AppTheme.OBSIDIAN.key, AppTheme.HARDWARE.key)
        assertNotEquals(AppTheme.HARDWARE.key, AppTheme.FRONT_DEPTH.key)
        for (theme in AppTheme.entries) {
            assertEquals(theme, AppTheme.fromKey(theme.key))
        }
    }

    @Test
    fun dialogOrderIsStable() {
        assertEquals(3, AppTheme.entries.size)
        assertEquals(AppTheme.OBSIDIAN, AppTheme.entries[0])
        assertEquals(AppTheme.HARDWARE, AppTheme.entries[1])
        assertEquals(AppTheme.FRONT_DEPTH, AppTheme.entries[2])
        assertTrue(AppTheme.entries.map { it.key }.toSet().size == 3)
    }
}
