package ru.bookreceipts.app.cooking

import java.util.Locale

data class CookingTimer(
    val stepIndex: Int = 0,
    val totalSec: Int = 0,
    val remainingSec: Int = 0,
    val running: Boolean = false,
    val anchorMs: Long = 0L
) {
    val hasDuration: Boolean get() = totalSec > 0

    val isFinished: Boolean get() = hasDuration && !running && remainingSec <= 0

    fun remainingAt(nowMs: Long): Int {
        if (!hasDuration) return 0
        if (!running) return remainingSec.coerceIn(0, totalSec)
        val elapsedMs = (nowMs - anchorMs).coerceAtLeast(0L)
        val leftMs = remainingSec * 1000L - elapsedMs
        if (leftMs <= 0L) return 0
        return ((leftMs + 999L) / 1000L).toInt().coerceIn(0, totalSec)
    }

    fun start(nowMs: Long): CookingTimer {
        if (!hasDuration) return this
        val base = if (remainingSec <= 0) totalSec else remainingSec
        return copy(remainingSec = base, running = true, anchorMs = nowMs)
    }

    fun pause(nowMs: Long): CookingTimer {
        val left = remainingAt(nowMs)
        return copy(remainingSec = left, running = false)
    }

    fun reset(): CookingTimer = copy(remainingSec = totalSec, running = false, anchorMs = 0L)

    fun tick(nowMs: Long): CookingTimer {
        if (!running) return this
        val left = remainingAt(nowMs)
        return if (left <= 0) copy(remainingSec = 0, running = false) else this
    }

    fun bindToStep(index: Int, durationSec: Int): CookingTimer {
        val safe = durationSec.coerceAtLeast(0)
        return if (index == stepIndex && safe == totalSec) {
            this
        } else {
            CookingTimer(stepIndex = index, totalSec = safe, remainingSec = safe)
        }
    }
}

fun formatTimerClock(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val secs = safe % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, secs)
    }
}
