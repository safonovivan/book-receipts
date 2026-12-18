package ru.bookreceipts.app.data

import java.util.Locale

fun recipeCategories(recipes: List<Recipe>): List<String> =
    recipes.map { it.category.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

fun filterCategoryChips(categories: List<String>, query: String): List<String> {
    val normalized = normalizeCategoryQuery(query)
    if (normalized.length < 3) return categories
    return categories.filter { normalizeCategoryQuery(it).contains(normalized) }
}

private fun normalizeCategoryQuery(value: String): String =
    value.trim().lowercase(Locale.ROOT).replace('ё', 'е')
