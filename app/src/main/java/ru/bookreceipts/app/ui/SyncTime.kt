package ru.bookreceipts.app.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dayFormat = DateTimeFormatter.ofPattern("d MMMM", Locale("ru"))
private val fullFormat = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru"))

fun formatSyncTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    if (millis <= 0L) return "ещё не было"
    val moment = Instant.ofEpochMilli(millis).atZone(zone)
    val date = moment.toLocalDate()
    val today = LocalDate.now(zone)
    val day = when {
        date == today -> "сегодня"
        date == today.minusDays(1) -> "вчера"
        date.year == today.year -> dayFormat.format(date)
        else -> fullFormat.format(date)
    }
    return "$day, ${timeFormat.format(moment)}"
}
