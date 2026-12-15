package ru.bookreceipts.app.data

fun legacyIngredient(name: String, amount: String): Ingredient {
    val parsed = parseAmount(amount)
    return Ingredient(
        name = name.trim(),
        qty = parsed.qty,
        unit = parsed.unit?.trim()?.ifBlank { null },
        note = null,
        optional = false
    )
}

fun legacyStepDurationSec(timeMinutes: Int): Int = timeMinutes.coerceAtLeast(0) * 60

fun needsLegacyStep(hasSteps: Boolean, hasIngredients: Boolean, timeMinutes: Int): Boolean =
    !hasSteps && (hasIngredients || timeMinutes > 0)
