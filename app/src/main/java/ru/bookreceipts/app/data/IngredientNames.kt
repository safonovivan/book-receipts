package ru.bookreceipts.app.data

import java.util.Locale

private val phraseSynonyms = mapOf(
    "сахарный песок" to "сахар",
    "сахар песок" to "сахар",
    "лук репчатый" to "лук",
    "репчатый лук" to "лук",
    "яйцо куриное" to "яйцо",
    "куриное яйцо" to "яйцо",
    "мука пшеничная" to "мука",
    "пшеничная мука" to "мука"
)

private val stemSynonyms = mapOf(
    "томат" to "помидор",
    "луковиц" to "лук",
    "яиц" to "яйц",
    "огурц" to "огурец",
    "перц" to "перец"
)

private val endings = listOf(
    "иями", "ями", "ами", "ого", "его", "ому", "ему", "ыми", "ими",
    "ой", "ый", "ий", "ая", "яя", "ое", "ее", "ую", "юю", "ые", "ие", "ых", "их",
    "ов", "ев", "ей", "ам", "ям", "ах", "ях", "ом", "ем", "ым", "им",
    "а", "я", "ы", "и", "у", "ю", "е", "о", "ь"
)

fun ingredientNameKey(raw: String): String {
    val normalized = raw
        .lowercase(Locale.ROOT)
        .replace('ё', 'е')
        .replace(Regex("(?<!\\d)[.,]|[.,](?!\\d)"), " ")
        .replace(Regex("[^\\p{L}\\p{N}%.,]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")
    if (normalized.isEmpty()) return ""

    val mappedPhrase = phraseSynonyms[normalized]
    val tokens = (mappedPhrase ?: normalized)
        .split(' ')
        .filter { it.isNotBlank() }
        .map { stemToken(it) }
        .filter { it.isNotBlank() }
        .sorted()

    return tokens.joinToString(" ")
}

fun normalizeUnitKey(unit: String?): String =
    unit
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.replace('ё', 'е')
        ?.trimEnd('.')
        ?.trim()
        .orEmpty()

private fun stemToken(token: String): String {
    if (token.any { it.isDigit() }) return token.replace(',', '.')
    val cleaned = token.trimEnd('.', ',')
    if (cleaned.isEmpty()) return cleaned
    for (ending in endings) {
        if (cleaned.endsWith(ending) && cleaned.length - ending.length >= 3) {
            val stem = cleaned.dropLast(ending.length)
            return stemSynonyms[stem] ?: stem
        }
    }
    return stemSynonyms[cleaned] ?: cleaned
}
