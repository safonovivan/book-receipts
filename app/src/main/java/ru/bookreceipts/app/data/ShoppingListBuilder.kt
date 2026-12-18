package ru.bookreceipts.app.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

data class RecipePortion(
    val recipe: Recipe,
    val servings: Int
)

data class ShoppingLine(
    val name: String,
    val qty: Double?,
    val unit: String?,
    val group: ShoppingGroup,
    val source: String?,
    val note: String?
)

fun buildShoppingLines(portions: List<RecipePortion>): List<ShoppingLine> {
    val numeric = LinkedHashMap<String, ShoppingLine>()
    val plain = mutableListOf<ShoppingLine>()

    portions.forEach { portion ->
        val recipe = portion.recipe
        val base = if (recipe.servings > 0) recipe.servings else 1
        val factor = portion.servings.coerceAtLeast(1).toDouble() / base

        recipe.ingredients.forEach { ingredient ->
            val name = ingredient.name.trim()
            if (name.isEmpty()) return@forEach
            val amount = normalizeAmount(ingredient.qty, ingredient.unit)
            val note = ingredient.note?.trim()?.ifBlank { null }

            if (amount.qty == null) {
                plain += ShoppingLine(
                    name = name,
                    qty = null,
                    unit = amount.unit,
                    group = groupFor(name),
                    source = recipe.title,
                    note = note
                )
            } else {
                val unit = amount.unit
                val key = ingredientNameKey(name) + "|" + normalizeUnitKey(unit)
                val existing = numeric[key]
                numeric[key] = if (existing == null) {
                    ShoppingLine(
                        name = name,
                        qty = amount.qty * factor,
                        unit = unit,
                        group = groupFor(name),
                        source = recipe.title,
                        note = note
                    )
                } else {
                    existing.copy(
                        qty = (existing.qty ?: 0.0) + amount.qty * factor,
                        note = ShoppingNotes.merge(existing.note, note)
                    )
                }
            }
        }
    }

    return (numeric.values + plain).sortedWith(
        compareBy<ShoppingLine> { ShoppingGroup.ordered.indexOf(it.group) }
            .thenBy { it.name.lowercase() }
    )
}

fun formatQuantity(qty: Double?, unit: String?): String {
    if (qty == null) return unit.orEmpty()
    val text = if (abs(qty - round(qty)) < 0.05) {
        round(qty).toInt().toString()
    } else {
        String.format(Locale("ru"), "%.1f", qty).trimEnd('0').trimEnd('.')
    }
    return if (unit.isNullOrBlank()) text else "$text $unit"
}

fun shareText(items: List<ShoppingItem>): String {
    val builder = StringBuilder("Закупка\n")
    ShoppingGroup.ordered.forEach { group ->
        val lines = items.filter { it.group == group.title && !it.checked }
        if (lines.isEmpty()) return@forEach
        builder.append('\n').append(group.title).append('\n')
        lines.forEach { item ->
            builder.append("— ").append(item.name)
            val amount = formatQuantity(item.qty, item.unit)
            if (amount.isNotBlank()) builder.append(" — ").append(amount)
            builder.append('\n')
        }
    }
    return builder.toString().trimEnd()
}
