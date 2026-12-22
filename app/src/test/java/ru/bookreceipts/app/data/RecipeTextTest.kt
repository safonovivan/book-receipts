package ru.bookreceipts.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeTextTest {

    private fun recipe(
        title: String = "Паста с томатами",
        category: String = "Горячее",
        servings: Int = 2,
        comment: String? = "Черри можно заменить обычными помидорами.",
        steps: List<RecipeStep> = listOf(
            RecipeStep(
                "Поставьте воду.",
                600,
                listOf(Ingredient("Спагетти", 200.0, "г"), Ingredient("Соль", 1.0, "ч. л."))
            ),
            RecipeStep(
                "Обжарьте чеснок и добавьте черри.",
                480,
                listOf(
                    Ingredient("Чеснок", 2.0, "зубч."),
                    Ingredient("Помидоры черри", 250.0, "г")
                )
            ),
            RecipeStep(
                "Подавайте с базиликом.",
                0,
                listOf(Ingredient("Базилик", null, "по вкусу", optional = true))
            )
        )
    ) = Recipe(
        title = title,
        category = category,
        servings = servings,
        coverPath = null,
        comment = comment,
        steps = steps
    )

    @Test
    fun `text has title meta and sections`() {
        val text = recipeShareText(recipe())

        assertTrue(text.startsWith("Паста с томатами\n"))
        assertTrue(text.contains("2 порц. · 18 мин · Горячее"))
        assertTrue(text.contains("Ингредиенты\n"))
        assertTrue(text.contains("Шаги\n"))
        assertTrue(text.contains("1. Поставьте воду. (10 мин)"))
        assertTrue(text.contains("2. Обжарьте чеснок и добавьте черри. (8 мин)"))
        assertTrue(text.contains("3. Подавайте с базиликом."))
    }

    @Test
    fun `ingredients are aggregated across steps`() {
        val text = recipeShareText(recipe())

        assertTrue(text.contains("— Спагетти — 200 г"))
        assertTrue(text.contains("— Чеснок — 2 зубч."))
        assertTrue(text.contains("— Помидоры черри — 250 г"))
        assertTrue(text.contains("— Базилик — по вкусу (по желанию)"))
    }

    @Test
    fun `comment is included by default`() {
        assertTrue(recipeShareText(recipe()).contains("Комментарий: Черри можно заменить"))
    }

    @Test
    fun `comment can be excluded`() {
        val text = recipeShareText(recipe(), includeComment = false)
        assertFalse(text.contains("Комментарий"))
        assertFalse(text.contains("Черри можно заменить"))
    }

    @Test
    fun `blank comment is skipped`() {
        val text = recipeShareText(recipe(comment = "   "))
        assertFalse(text.contains("Комментарий"))
    }

    @Test
    fun `recipe without steps has no steps section`() {
        val text = recipeShareText(recipe(steps = emptyList()))
        assertFalse(text.contains("Шаги"))
        assertFalse(text.contains("Ингредиенты"))
        assertTrue(text.contains("2 порц. · Горячее"))
    }

    @Test
    fun `recipe without time hides duration`() {
        val text = recipeShareText(
            recipe(steps = listOf(RecipeStep("Подать", 0, emptyList())))
        )
        assertTrue(text.contains("2 порц. · Горячее"))
        assertFalse(text.contains("0 мин"))
    }

    @Test
    fun `step without text gets placeholder`() {
        val text = recipeShareText(
            recipe(steps = listOf(RecipeStep("", 60, listOf(Ingredient("Соль", null, "по вкусу")))))
        )
        assertTrue(text.contains("1. Без описания (1 мин)"))
    }

    @Test
    fun `combined text for single recipe equals plain text`() {
        val recipe = recipe()
        assertEquals(recipeShareText(recipe), recipesShareText(listOf(recipe)))
    }

    @Test
    fun `combined text joins recipes with separator`() {
        val first = recipe(title = "Паста с томатами")
        val second = recipe(title = "Шарлотка с яблоками", comment = null)
        val combined = recipesShareText(listOf(first, second))

        assertEquals(
            recipeShareText(first) + RECIPE_TEXT_SEPARATOR + recipeShareText(second),
            combined
        )
        assertTrue(combined.contains("\n\n———\n\nШарлотка с яблоками\n"))
        assertTrue(combined.contains("Паста с томатами\n"))
    }

    @Test
    fun `combined text applies includeComment to all recipes`() {
        val first = recipe(title = "Первая", comment = "Комментарий 1")
        val second = recipe(title = "Вторая", comment = "Комментарий 2")
        val combined = recipesShareText(listOf(first, second), includeComment = false)

        assertFalse(combined.contains("Комментарий"))
        assertTrue(combined.contains("Первая"))
        assertTrue(combined.contains("Вторая"))
    }

    @Test
    fun `file base replaces forbidden characters`() {
        assertEquals(
            "Паста-с-томатами-и-базиликом",
            recipeFileBase(recipe(title = "Паста с томатами и базиликом"))
        )
        assertEquals(
            "Салат-Оливье",
            recipeFileBase(recipe(title = " Салат / Оливье "))
        )
        assertEquals("recipe", recipeFileBase(recipe(title = "   ")))
    }

    @Test
    fun `file base is limited`() {
        val long = recipe(title = "я".repeat(100))
        assertTrue(recipeFileBase(long).length <= 60)
    }
}
