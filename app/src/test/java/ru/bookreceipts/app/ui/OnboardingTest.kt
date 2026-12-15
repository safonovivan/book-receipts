package ru.bookreceipts.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTest {

    @Test
    fun missingFlagMeansNotSeen() {
        assertFalse(OnboardingPrefs.decode(null))
        assertFalse(OnboardingPrefs.decode(false))
    }

    @Test
    fun storedFlagIsDecoded() {
        assertTrue(OnboardingPrefs.decode(true))
    }

    @Test
    fun thereAreThreeNonEmptyPages() {
        assertEquals(3, OnboardingPages.size)
        OnboardingPages.forEach { page ->
            assertTrue(page.title.isNotBlank())
            assertTrue(page.body.isNotBlank())
        }
    }

    @Test
    fun nextStepStopsAtLastPage() {
        assertEquals(1, nextOnboardingStep(0))
        assertEquals(2, nextOnboardingStep(1))
        assertEquals(2, nextOnboardingStep(2))
    }

    @Test
    fun previousStepStopsAtFirstPage() {
        assertEquals(0, previousOnboardingStep(0))
        assertEquals(0, previousOnboardingStep(1))
        assertEquals(1, previousOnboardingStep(2))
    }

    @Test
    fun initialStepIsClamped() {
        assertEquals(0, clampOnboardingStep(-3))
        assertEquals(1, clampOnboardingStep(1))
        assertEquals(2, clampOnboardingStep(9))
    }
}
