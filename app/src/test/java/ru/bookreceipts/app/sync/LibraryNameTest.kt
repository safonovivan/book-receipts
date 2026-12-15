package ru.bookreceipts.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryNameTest {

    @Test
    fun normalizeTrimsSpaces() {
        assertEquals("Наши рецепты", LibraryName.normalize("  Наши рецепты  "))
    }

    @Test
    fun normalizeRejectsBlankNames() {
        assertNull(LibraryName.normalize(""))
        assertNull(LibraryName.normalize("   "))
    }

    @Test
    fun normalizeCapsAtFortyCharacters() {
        val exactlyForty = "а".repeat(40)
        assertEquals(exactlyForty, LibraryName.normalize(exactlyForty))
        assertEquals(exactlyForty, LibraryName.normalize("а".repeat(55)))
    }

    @Test
    fun displayFallsBackToDefault() {
        assertEquals("Наша книга", LibraryName.display(null))
        assertEquals("Наша книга", LibraryName.display(""))
        assertEquals("Наша книга", LibraryName.display("   "))
    }

    @Test
    fun displayTrimsStoredName() {
        assertEquals("Семейная книга", LibraryName.display("  Семейная книга  "))
    }
}
