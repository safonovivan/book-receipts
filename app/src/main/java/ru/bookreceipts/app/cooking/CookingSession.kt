package ru.bookreceipts.app.cooking

import org.json.JSONObject

data class CookingRun(
    val id: Long,
    val recipeId: Long,
    val recipeTitle: String,
    val stepIndex: Int,
    val stepCount: Int,
    val timer: CookingTimer
) {
    val hasValidShape: Boolean
        get() = id > 0L &&
            recipeId > 0L &&
            stepCount > 0 &&
            stepIndex in 0 until stepCount &&
            timer.hasDuration &&
            timer.remainingSec in 0..timer.totalSec

    fun isFinishedAt(nowMs: Long): Boolean {
        if (!timer.hasDuration) return false
        return if (timer.running) timer.remainingAt(nowMs) <= 0 else timer.remainingSec <= 0
    }

    fun deadlineElapsedMs(): Long? =
        if (timer.running && timer.hasDuration) {
            timer.anchorMs + timer.remainingSec * 1000L
        } else {
            null
        }

    fun finishAt(nowMs: Long): CookingRun {
        val updated = if (timer.running) timer.tick(nowMs) else timer
        return copy(timer = updated.copy(remainingSec = 0, running = false))
    }

    fun pauseAt(nowMs: Long): CookingRun = copy(timer = timer.pause(nowMs))
}

object CookingNotification {
    fun title(run: CookingRun): String = run.recipeTitle.trim().ifEmpty { "Готовка" }

    fun stepLabel(run: CookingRun): String = "Шаг ${run.stepIndex + 1} из ${run.stepCount}"

    fun text(run: CookingRun, nowMs: Long): String {
        val step = stepLabel(run)
        return when {
            run.isFinishedAt(nowMs) -> "$step · время вышло"
            run.timer.running -> "$step · осталось ${formatTimerClock(run.timer.remainingAt(nowMs))}"
            else -> "$step · ${formatTimerClock(run.timer.remainingSec.coerceAtLeast(0))}"
        }
    }
}

object CookingAlarmPolicy {
    const val BURST_COUNT = 6
    const val REPEAT_INTERVAL_MS = 10_000L

    fun burstOffsetsMs(): List<Long> =
        List(BURST_COUNT) { index -> index * REPEAT_INTERVAL_MS }

    fun wakelockWindowMs(): Long = BURST_COUNT * REPEAT_INTERVAL_MS + 30_000L
}

object CookingSnapshotCodec {
    private const val VERSION = 1

    fun encode(run: CookingRun): String = JSONObject().apply {
        put("v", VERSION)
        put("id", run.id)
        put("recipeId", run.recipeId)
        put("title", run.recipeTitle)
        put("stepIndex", run.stepIndex)
        put("stepCount", run.stepCount)
        put("total", run.timer.totalSec)
        put("remaining", run.timer.remainingSec)
        put("running", run.timer.running)
        put("anchor", run.timer.anchorMs)
        put("timerStep", run.timer.stepIndex)
    }.toString()

    fun decode(raw: String?): CookingRun? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val json = JSONObject(raw)
            if (json.optInt("v", 0) != VERSION) return null
            val run = CookingRun(
                id = json.getLong("id"),
                recipeId = json.getLong("recipeId"),
                recipeTitle = json.optString("title", ""),
                stepIndex = json.getInt("stepIndex"),
                stepCount = json.getInt("stepCount"),
                timer = CookingTimer(
                    stepIndex = json.optInt("timerStep", json.getInt("stepIndex")),
                    totalSec = json.getInt("total"),
                    remainingSec = json.getInt("remaining"),
                    running = json.getBoolean("running"),
                    anchorMs = json.getLong("anchor")
                )
            )
            if (run.hasValidShape) run else null
        }.getOrNull()
    }
}
