package ru.bookreceipts.app.data

fun recipeCategories(recipes: List<Recipe>): List<String> =
    recipes.map { it.category.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
