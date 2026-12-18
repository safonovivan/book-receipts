package ru.bookreceipts.app.data

import java.util.Locale

object ShoppingNotes {

    const val SEPARATOR = " · "

    fun merge(existing: String?, incoming: String?): String? {
        val parts = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        fun add(raw: String?) {
            if (raw == null) return
            raw.split('·').forEach { piece ->
                val trimmed = piece.trim()
                if (trimmed.isEmpty()) return@forEach
                val key = trimmed.lowercase(Locale.ROOT)
                if (seen.add(key)) parts += trimmed
            }
        }

        add(existing)
        add(incoming)
        return if (parts.isEmpty()) null else parts.joinToString(SEPARATOR)
    }
}
