package ru.bookreceipts.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {

    @Test
    fun systemModeFollowsSystemDark() {
        assertTrue(resolveDark(AppThemeMode.SYSTEM, systemDark = true))
        assertFalse(resolveDark(AppThemeMode.SYSTEM, systemDark = false))
    }

    @Test
    fun lightModeIgnoresSystemDark() {
        assertFalse(resolveDark(AppThemeMode.LIGHT, systemDark = true))
        assertFalse(resolveDark(AppThemeMode.LIGHT, systemDark = false))
    }

    @Test
    fun darkModeIgnoresSystemLight() {
        assertTrue(resolveDark(AppThemeMode.DARK, systemDark = false))
        assertTrue(resolveDark(AppThemeMode.DARK, systemDark = true))
    }

    @Test
    fun missingPreferenceFallsBackToSystem() {
        assertEquals(AppThemeMode.SYSTEM, ThemePrefs.decode(null))
    }

    @Test
    fun storedValuesAreDecoded() {
        assertEquals(AppThemeMode.SYSTEM, ThemePrefs.decode("system"))
        assertEquals(AppThemeMode.LIGHT, ThemePrefs.decode("light"))
        assertEquals(AppThemeMode.DARK, ThemePrefs.decode("dark"))
    }

    @Test
    fun unknownValueFallsBackToSystem() {
        assertEquals(AppThemeMode.SYSTEM, ThemePrefs.decode("sepia"))
        assertEquals(AppThemeMode.SYSTEM, ThemePrefs.decode(""))
    }

    @Test
    fun storageValuesRoundTrip() {
        AppThemeMode.entries.forEach { mode ->
            assertEquals(mode, ThemePrefs.decode(mode.storageValue))
        }
    }
}
