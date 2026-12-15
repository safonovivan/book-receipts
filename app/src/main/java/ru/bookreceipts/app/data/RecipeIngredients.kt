package ru.bookreceipts.app.data

data class ListedIngredient(
    val name: String,
    val qty: Double?,
    val unit: String?,
    val note: String?,
    val optional: Boolean
)

fun generalIngredients(recipe: Recipe): List<ListedIngredient> {
    val numeric = LinkedHashMap<String, ListedIngredient>()
    val plain = mutableListOf<ListedIngredient>()

    recipe.steps.forEach { step ->
        step.ingredients.forEach { ingredient ->
            val name = ingredient.name.trim()
            if (name.isEmpty()) return@forEach
            val amount = normalizeAmount(ingredient.qty, ingredient.unit)
            val note = ingredient.note?.trim()?.ifBlank { null }

            if (amount.qty == null) {
                plain += ListedIngredient(
                    name = name,
                    qty = null,
                    unit = amount.unit,
                    note = note,
                    optional = ingredient.optional
                )
                return@forEach
            }

            val key = name.lowercase() + "|" + (amount.unit ?: "")
            val existing = numeric[key]
            numeric[key] = if (existing == null) {
                ListedIngredient(
                    name = name,
                    qty = amount.qty,
                    unit = amount.unit,
                    note = note,
                    optional = ingredient.optional
                )
            } else {
                existing.copy(
                    qty = (existing.qty ?: 0.0) + amount.qty,
                    note = existing.note ?: note,
                    optional = existing.optional && ingredient.optional
                )
            }
        }
    }

    return numeric.values.toList() + plain
}
