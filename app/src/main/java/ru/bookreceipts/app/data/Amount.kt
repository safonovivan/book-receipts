package ru.bookreceipts.app.data

data class Amount(
    val qty: Double?,
    val unit: String?
)

private val numberPattern = Regex("^([0-9]+(?:[.,][0-9]+)?)\\s*(.*)$")

fun parseAmount(raw: String): Amount {
    val text = raw.trim().lowercase().replace('ё', 'е')
    if (text.isEmpty()) return Amount(null, null)
    if (text.contains("вкус")) return Amount(null, "по вкусу")

    val match = numberPattern.find(text) ?: return Amount(null, text)
    val qty = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return Amount(null, text)
    val rest = match.groupValues[2].trim().trimEnd('.').trim()
    return normalize(qty, rest)
}

fun normalizeAmount(qty: Double?, unit: String?): Amount {
    val text = unit?.trim()?.lowercase()?.replace('ё', 'е').orEmpty().trimEnd('.').trim()
    if (qty == null) return Amount(null, text.ifBlank { null })
    if (text.contains("вкус")) return Amount(null, "по вкусу")
    return normalize(qty, text)
}

private fun normalize(qty: Double, unit: String): Amount = when {
    unit.isEmpty() -> Amount(qty, null)
    unit in setOf("г", "гр", "грамм", "грамма", "граммов", "g") -> Amount(qty, "г")
    unit in setOf("кг", "килограмм", "килограмма", "килограммов", "kg") -> Amount(qty * 1000, "г")
    unit in setOf("мл", "миллилитр", "миллилитра", "миллилитров", "ml") -> Amount(qty, "мл")
    unit in setOf("л", "литр", "литра", "литров", "l") -> Amount(qty * 1000, "мл")
    unit.startsWith("шт") || unit.startsWith("штук") -> Amount(qty, "шт")
    unit.startsWith("ст") && unit.contains("л") -> Amount(qty, "ст. л.")
    unit.startsWith("ч") && unit.contains("л") -> Amount(qty, "ч. л.")
    unit.startsWith("зубч") || unit.startsWith("зубчик") -> Amount(qty, "зубч.")
    unit.startsWith("пуч") -> Amount(qty, "пучок")
    unit.startsWith("щепот") -> Amount(qty, "щепотка")
    unit.startsWith("стакан") -> Amount(qty, "стакан")
    else -> Amount(qty, unit)
}
