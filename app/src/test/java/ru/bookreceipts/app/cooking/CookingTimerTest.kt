package ru.bookreceipts.app.cooking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookingTimerTest {

    private fun timer(totalSec: Int, stepIndex: Int = 0): CookingTimer =
        CookingTimer(stepIndex = stepIndex, totalSec = totalSec, remainingSec = totalSec)

    @Test
    fun `bound step starts full and stopped`() {
        val timer = CookingTimer().bindToStep(2, 480)

        assertEquals(2, timer.stepIndex)
        assertEquals(480, timer.totalSec)
        assertEquals(480, timer.remainingSec)
        assertFalse(timer.running)
        assertTrue(timer.hasDuration)
        assertFalse(timer.isFinished)
    }

    @Test
    fun `start keeps full remaining`() {
        val timer = timer(480).start(1_000)

        assertTrue(timer.running)
        assertEquals(480, timer.remainingAt(1_000))
    }

    @Test
    fun `remaining counts down from anchor`() {
        val timer = timer(480).start(1_000)

        assertEquals(475, timer.remainingAt(6_000))
    }

    @Test
    fun `first second still shows total`() {
        val timer = timer(480).start(1_000)

        assertEquals(480, timer.remainingAt(1_001))
        assertEquals(479, timer.remainingAt(2_000))
    }

    @Test
    fun `pause freezes remaining`() {
        val timer = timer(480).start(1_000).pause(6_400)

        assertEquals(475, timer.remainingSec)
        assertFalse(timer.running)
        assertEquals(475, timer.remainingAt(60_000))
    }

    @Test
    fun `resume continues from paused value`() {
        val paused = timer(480).start(1_000).pause(6_000)
        val resumed = paused.start(100_000)

        assertTrue(resumed.running)
        assertEquals(475, resumed.remainingAt(100_000))
        assertEquals(470, resumed.remainingAt(105_000))
    }

    @Test
    fun `tick before zero keeps running`() {
        val timer = timer(10).start(0).tick(4_000)

        assertTrue(timer.running)
        assertEquals(6, timer.remainingAt(4_000))
    }

    @Test
    fun `tick at zero stops and finishes`() {
        val timer = timer(10).start(0).tick(10_000)

        assertFalse(timer.running)
        assertEquals(0, timer.remainingAt(10_000))
        assertEquals(0, timer.remainingSec)
        assertTrue(timer.isFinished)
    }

    @Test
    fun `remaining never negative`() {
        val timer = timer(10).start(0)

        assertEquals(0, timer.remainingAt(60_000))
    }

    @Test
    fun `start after finish restarts from total`() {
        val finished = timer(10).start(0).tick(10_001)
        val again = finished.start(20_000)

        assertTrue(again.running)
        assertEquals(10, again.remainingSec)
        assertEquals(10, again.remainingAt(20_000))
    }

    @Test
    fun `reset stops and restores total`() {
        val timer = timer(300).start(0).tick(120_000).reset()

        assertEquals(300, timer.remainingSec)
        assertFalse(timer.running)
        assertEquals(300, timer.remainingAt(999_999))
    }

    @Test
    fun `step without duration has no timer`() {
        val timer = CookingTimer().bindToStep(0, 0)

        assertFalse(timer.hasDuration)
        assertFalse(timer.start(5_000).running)
        assertEquals(0, timer.remainingAt(5_000))
        assertFalse(timer.isFinished)
    }

    @Test
    fun `bind to another step resets timer`() {
        val running = timer(480, stepIndex = 0).start(0).tick(60_000)
        val moved = running.bindToStep(1, 300)

        assertEquals(1, moved.stepIndex)
        assertEquals(300, moved.totalSec)
        assertEquals(300, moved.remainingSec)
        assertFalse(moved.running)
    }

    @Test
    fun `bind to same step keeps running timer`() {
        val running = timer(480, stepIndex = 2).start(0)

        assertEquals(running, running.bindToStep(2, 480))
    }

    @Test
    fun `clock format`() {
        assertEquals("00:00", formatTimerClock(0))
        assertEquals("00:59", formatTimerClock(59))
        assertEquals("08:00", formatTimerClock(480))
        assertEquals("59:59", formatTimerClock(3_599))
        assertEquals("1:01:01", formatTimerClock(3_661))
        assertEquals("9:59:59", formatTimerClock(35_999))
        assertEquals("00:00", formatTimerClock(-5))
    }
}
