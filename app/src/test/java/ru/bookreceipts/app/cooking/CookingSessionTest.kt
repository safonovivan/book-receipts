package ru.bookreceipts.app.cooking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CookingSessionTest {

    private fun run(
        timer: CookingTimer = CookingTimer(stepIndex = 2, totalSec = 300, remainingSec = 300),
        title: String = "Паста",
        steps: Int = 6
    ): CookingRun = CookingRun(
        id = 101L,
        recipeId = 7L,
        recipeTitle = title,
        stepIndex = 2,
        stepCount = steps,
        timer = timer
    )

    @Test
    fun `running run finishes at exact deadline`() {
        val started = run(timer = CookingTimer(2, 300, 300).start(1_000))
        val deadline = started.deadlineElapsedMs()

        assertEquals(301_000L, deadline)
        assertFalse(started.isFinishedAt(300_999))
        assertTrue(started.isFinishedAt(301_000))
    }

    @Test
    fun `finish at turns timer into finished`() {
        val started = run(timer = CookingTimer(2, 300, 300).start(1_000))
        val finished = started.finishAt(305_000)

        assertFalse(finished.timer.running)
        assertEquals(0, finished.timer.remainingSec)
        assertTrue(finished.timer.isFinished)
        assertNull(finished.deadlineElapsedMs())
        assertTrue(finished.isFinishedAt(400_000))
    }

    @Test
    fun `pause keeps remaining and stops deadline`() {
        val started = run(timer = CookingTimer(2, 300, 300).start(1_000))
        val paused = started.pauseAt(11_000)

        assertFalse(paused.timer.running)
        assertEquals(290, paused.timer.remainingSec)
        assertNull(paused.deadlineElapsedMs())
        assertFalse(paused.isFinishedAt(999_999))
    }

    @Test
    fun `paused timer at zero counts as finished`() {
        val paused = run(timer = CookingTimer(2, 10, 0, running = false))

        assertTrue(paused.isFinishedAt(0))
    }

    @Test
    fun `notification text shows step and remaining`() {
        val started = run(timer = CookingTimer(2, 300, 300).start(1_000))

        assertEquals("Паста", CookingNotification.title(started))
        assertEquals("Шаг 3 из 6", CookingNotification.stepLabel(started))
        assertEquals("Шаг 3 из 6 · осталось 04:58", CookingNotification.text(started, 3_001))
        assertEquals("Шаг 3 из 6 · осталось 00:01", CookingNotification.text(started, 300_999))
        assertEquals("Шаг 3 из 6 · время вышло", CookingNotification.text(started, 301_000))
        assertEquals("Шаг 3 из 6 · время вышло", CookingNotification.text(started.finishAt(301_000), 301_000))
    }

    @Test
    fun `notification title falls back when recipe title is blank`() {
        val blank = run(title = "   ")

        assertEquals("Готовка", CookingNotification.title(blank))
    }

    @Test
    fun `notification text shows paused remaining`() {
        val paused = run(timer = CookingTimer(2, 300, 125, running = false))

        assertEquals("Шаг 3 из 6 · 02:05", CookingNotification.text(paused, 99_999))
    }

    @Test
    fun `alarm bursts repeat every ten seconds six times`() {
        val offsets = CookingAlarmPolicy.burstOffsetsMs()

        assertEquals(6, offsets.size)
        assertEquals(0L, offsets.first())
        assertEquals(50_000L, offsets.last())
        assertEquals(listOf(0L, 10_000L, 20_000L, 30_000L, 40_000L, 50_000L), offsets)
        assertTrue(CookingAlarmPolicy.wakelockWindowMs() >= 80_000L)
    }

    @Test
    fun `snapshot round trip keeps running timer`() {
        val original = run(timer = CookingTimer(2, 450, 321, running = true, anchorMs = 9_000))
        val decoded = CookingSnapshotCodec.decode(CookingSnapshotCodec.encode(original))

        assertEquals(original, decoded)
    }

    @Test
    fun `snapshot round trip keeps finished timer`() {
        val original = run(timer = CookingTimer(2, 450, 0, running = false, anchorMs = 9_000))
        val encoded = CookingSnapshotCodec.encode(original)

        assertEquals(original, CookingSnapshotCodec.decode(encoded))
    }

    @Test
    fun `snapshot decode rejects broken or invalid data`() {
        assertNull(CookingSnapshotCodec.decode(null))
        assertNull(CookingSnapshotCodec.decode(""))
        assertNull(CookingSnapshotCodec.decode("not json"))
        assertNull(CookingSnapshotCodec.decode("""{"v":2,"id":1}"""))
        assertNull(
            CookingSnapshotCodec.decode(
                """{"v":1,"id":1,"recipeId":2,"title":"x","stepIndex":5,"stepCount":3,"total":10,"remaining":10,"running":false,"anchor":0}"""
            )
        )
        assertNull(
            CookingSnapshotCodec.decode(
                """{"v":1,"id":1,"recipeId":2,"title":"x","stepIndex":0,"stepCount":1,"total":0,"remaining":0,"running":false,"anchor":0}"""
            )
        )
    }

    @Test
    fun `snapshot decode accepts zero remaining running timer`() {
        val raw =
            """{"v":1,"id":5,"recipeId":9,"title":"Суп","stepIndex":0,"stepCount":2,"total":60,"remaining":0,"running":true,"anchor":1000,"timerStep":0}"""
        val decoded = CookingSnapshotCodec.decode(raw)

        assertNotNull(decoded)
        assertEquals(5L, decoded!!.id)
        assertEquals("Суп", decoded.recipeTitle)
        assertEquals(0, decoded.timer.remainingSec)
        assertTrue(decoded.timer.running)
    }

    @Test
    fun `unknown extra keys do not break decode`() {
        val raw =
            """{"v":1,"id":5,"recipeId":9,"title":"Суп","stepIndex":1,"stepCount":2,"total":60,"remaining":30,"running":true,"anchor":1000,"future":true}"""
        val decoded = CookingSnapshotCodec.decode(raw)

        assertNotNull(decoded)
        assertEquals(1, decoded!!.stepIndex)
        assertEquals(30, decoded.timer.remainingAt(1_000))
        assertTrue(decoded.hasValidShape)
    }
}
