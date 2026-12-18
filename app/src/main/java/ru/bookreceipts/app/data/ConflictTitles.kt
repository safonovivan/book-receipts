package ru.bookreceipts.app.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object ConflictTitles {

    fun formatDate(
        now: Long,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val format = SimpleDateFormat("dd.MM.yyyy", locale)
        format.timeZone = timeZone
        return format.format(Date(now))
    }

    fun nextTitle(
        baseTitle: String,
        stamp: String,
        existingTitles: Collection<String>
    ): String {
        val prefix = "$baseTitle (конфликт $stamp №"
        var max = 0
        existingTitles.forEach { existing ->
            if (existing.startsWith(prefix) && existing.endsWith(")")) {
                val number = existing.substring(prefix.length, existing.length - 1).toIntOrNull()
                if (number != null && number > max) max = number
            }
        }
        return "$prefix${max + 1})"
    }
}
