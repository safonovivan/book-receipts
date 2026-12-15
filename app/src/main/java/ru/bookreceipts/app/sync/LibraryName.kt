package ru.bookreceipts.app.sync

object LibraryName {
    const val DEFAULT = "Наша книга"
    const val MAX_LENGTH = 40

    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return trimmed.take(MAX_LENGTH)
    }

    fun display(stored: String?): String =
        stored.orEmpty().trim().ifBlank { DEFAULT }
}
