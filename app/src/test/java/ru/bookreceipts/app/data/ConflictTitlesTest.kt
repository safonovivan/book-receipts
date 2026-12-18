package ru.bookreceipts.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.util.Locale
import java.util.TimeZone

class ConflictTitlesTest {

    @Test
    fun formatsFullDate() {
        val now = Instant.parse("2026-12-18T10:15:30Z").toEpochMilli()
        assertEquals(
            "18.12.2026",
            ConflictTitles.formatDate(now, Locale.US, TimeZone.getTimeZone("UTC"))
        )
    }

    @Test
    fun firstConflictGetsNumberOne() {
        assertEquals(
            "Шарлотка (конфликт 18.12.2026 №1)",
            ConflictTitles.nextTitle("Шарлотка", "18.12.2026", emptyList())
        )
    }

    @Test
    fun nextNumberIsMaxPlusOneForSameTitleAndDate() {
        val existing = listOf(
            "Шарлотка (конфликт 18.12.2026 №1)",
            "Шарлотка (конфликт 18.12.2026 №3)",
            "Шарлотка (конфликт 17.12.2026 №9)",
            "Борщ (конфликт 18.12.2026 №5)",
            "Шарлотка (конфликт 18.12)"
        )
        assertEquals(
            "Шарлотка (конфликт 18.12.2026 №4)",
            ConflictTitles.nextTitle("Шарлотка", "18.12.2026", existing)
        )
    }

    @Test
    fun differentTitleStartsFromOne() {
        val existing = listOf("Шарлотка (конфликт 18.12.2026 №2)")
        assertEquals(
            "Борщ (конфликт 18.12.2026 №1)",
            ConflictTitles.nextTitle("Борщ", "18.12.2026", existing)
        )
    }
}
