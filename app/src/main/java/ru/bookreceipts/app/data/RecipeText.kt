package ru.bookreceipts.app.data

const val RECIPE_TEXT_SEPARATOR = "\n\n———\n\n"

fun recipesShareText(recipes: List<Recipe>, includeComment: Boolean = true): String =
    recipes.joinToString(RECIPE_TEXT_SEPARATOR) { recipeShareText(it, includeComment) }

fun recipeShareText(recipe: Recipe, includeComment: Boolean = true): String {
    val builder = StringBuilder()
    builder.append(recipe.title.trim()).append('\n')

    val meta = buildList {
        add("${recipe.servings} порц.")
        if (recipe.timeSeconds > 0) add(formatDuration(recipe.timeSeconds))
        if (recipe.category.isNotBlank()) add(recipe.category)
    }
    builder.append(meta.joinToString(" · ")).append('\n')

    val comment = recipe.comment?.trim().orEmpty()
    if (includeComment && comment.isNotEmpty()) {
        builder.append('\n').append("Комментарий: ").append(comment).append('\n')
    }

    val ingredients = generalIngredients(recipe)
    if (ingredients.isNotEmpty()) {
        builder.append('\n').append("Ингредиенты").append('\n')
        ingredients.forEach { ingredient ->
            builder.append("— ").append(ingredient.name)
            val amount = formatQuantity(ingredient.qty, ingredient.unit)
            if (amount.isNotBlank()) builder.append(" — ").append(amount)
            if (ingredient.optional) builder.append(" (по желанию)")
            builder.append('\n')
        }
    }

    if (recipe.steps.isNotEmpty()) {
        builder.append('\n').append("Шаги").append('\n')
        recipe.steps.forEachIndexed { index, step ->
            builder.append(index + 1).append(". ")
            builder.append(step.text.trim().ifEmpty { "Без описания" })
            if (step.durationSec > 0) {
                builder.append(" (").append(formatDuration(step.durationSec)).append(')')
            }
            builder.append('\n')
        }
    }

    return builder.toString().trimEnd()
}

fun recipeFileBase(recipe: Recipe): String {
    val cleaned = recipe.title
        .trim()
        .replace(Regex("""[\\/:*?"<>|\n\r\t]"""), " ")
        .replace(Regex("\\s+"), "-")
        .trim('-')
        .take(60)
    return cleaned.ifBlank { "recipe" }
}
