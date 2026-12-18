package ru.bookreceipts.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShoppingNotesTest {

    @Test
    fun emptyNotesStayNull() {
        assertNull(ShoppingNotes.merge(null, null))
        assertNull(ShoppingNotes.merge("   ", ""))
        assertNull(ShoppingNotes.merge(" · ", null))
    }

    @Test
    fun mergesDistinctNotesInOrder() {
        assertEquals(
            "для формы · для теста",
            ShoppingNotes.merge("для формы", "для теста")
        )
    }

    @Test
    fun keepsNoteWhenOtherIsMissing() {
        assertEquals("для формы", ShoppingNotes.merge("для формы", null))
        assertEquals("для теста", ShoppingNotes.merge(null, "для теста"))
    }

    @Test
    fun deduplicatesIgnoringCaseAndSpaces() {
        assertEquals(
            "для формы · Для теста · для украшения",
            ShoppingNotes.merge("для формы · Для теста", "  для ФОРМЫ  · для украшения")
        )
    }

    @Test
    fun alreadyCombinedNotesAreMergedWithoutDuplicates() {
        assertEquals(
            "для формы · для теста · для украшения",
            ShoppingNotes.merge("для формы · для теста", "для теста · для украшения")
        )
    }
}
