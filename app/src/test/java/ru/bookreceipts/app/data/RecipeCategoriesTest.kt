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

    @Test
    fun filterShowsAllChipsForQueryShorterThanThreeChars() {
        val categories = listOf("Выпечка", "Пирожки", "Супы", "Макарошки", "Макароны")
        assertEquals(categories, filterCategoryChips(categories, ""))
        assertEquals(categories, filterCategoryChips(categories, "ма"))
        assertEquals(categories, filterCategoryChips(categories, "  ма  "))
    }

    @Test
    fun filterMatchesSubstringCaseInsensitively() {
        val categories = listOf("Выпечка", "Пирожки", "Супы", "Макарошки", "Макароны")
        assertEquals(
            listOf("Макарошки", "Макароны"),
            filterCategoryChips(categories, "мак")
        )
        assertEquals(
            listOf("Макарошки", "Макароны"),
            filterCategoryChips(categories, "МАК")
        )
    }

    @Test
    fun filterHidesChipsWhenNothingMatches() {
        val categories = listOf("Выпечка", "Пирожки", "Супы", "Макарошки", "Макароны")
        assertEquals(emptyList<String>(), filterCategoryChips(categories, "макс"))
    }

    @Test
    fun filterTreatsYoAndYeAsEqual() {
        val categories = listOf("Тушёное", "Супы")
        assertEquals(listOf("Тушёное"), filterCategoryChips(categories, "тушеное"))
        assertEquals(listOf("Тушёное"), filterCategoryChips(categories, "ТУШЁНОЕ"))
    }

    @Test
    fun filterTrimsQueryAndKeepsCategoryOrder() {
        val categories = listOf("Супы", "Макароны", "Макарошки")
        assertEquals(
            listOf("Макароны", "Макарошки"),
            filterCategoryChips(categories, "  мак  ")
        )
    }
}
