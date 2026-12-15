package ru.bookreceipts.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RecipeCategoriesTest {

    private fun recipe(title: String, category: String) = Recipe(
        title = title,
        category = category,
        servings = 2,
        coverPath = null
    )

    @Test
    fun emptyBookHasNoCategories() {
        assertEquals(emptyList<String>(), recipeCategories(emptyList()))
    }

    @Test
    fun categoriesAreTrimmedDeduplicatedAndKeepFirstOrder() {
        val recipes = listOf(
            recipe("Суп", " Супы "),
            recipe("Салат", "Салаты"),
            recipe("Пирог", ""),
            recipe("Ещё суп", "Супы"),
            recipe("Без категории", "   ")
        )
        assertEquals(listOf("Супы", "Салаты"), recipeCategories(recipes))
    }

    @Test
    fun newCategoryAppearsAfterRecipeIsAdded() {
        val before = listOf(recipe("Суп", "Супы"))
        val after = before + recipe("Закуска", "Закуски")
        assertEquals(listOf("Супы", "Закуски"), recipeCategories(after))
    }
}
