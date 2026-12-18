package ru.bookreceipts.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeDraftTest {

    private fun draft(
        title: String = "Паста",
        servings: String = "2",
        comment: String = "",
        steps: List<StepDraft> = emptyList()
    ) = RecipeDraft(title = title, servings = servings, comment = comment, steps = steps)

    private fun step(
        key: Long = 1L,
        text: String = "",
        minutes: String = "",
        seconds: String = "",
        ingredients: List<IngredientDraft> = emptyList()
    ) = StepDraft(key, text, minutes, seconds, ingredients)

    private fun ingredient(
        key: Long = 100L,
        name: String = "",
        qty: String = "",
        unit: String = "",
        note: String = "",
        optional: Boolean = false
    ) = IngredientDraft(key, name, qty, unit, note, optional)

    @Test
    fun `empty title is an error`() {
        val errors = validateDraft(draft(title = "   "))
        assertFalse(errors.isValid)
        assertEquals("Введите название", errors.title)
    }

    @Test
    fun `too long title is an error`() {
        val errors = validateDraft(draft(title = "я".repeat(MAX_TITLE_LENGTH + 1)))
        assertEquals("Не длиннее $MAX_TITLE_LENGTH символов", errors.title)
    }

    @Test
    fun `valid draft passes`() {
        val errors = validateDraft(draft())
        assertTrue(errors.isValid)
        assertNull(errors.title)
        assertNull(errors.servings)
        assertNull(errors.totalTime)
    }

    @Test
    fun `zero servings is an error`() {
        val errors = validateDraft(draft(servings = "0"))
        assertFalse(errors.isValid)
        assertEquals("Хотя бы одна порция", errors.servings)
    }

    @Test
    fun `empty servings defaults to one`() {
        assertTrue(validateDraft(draft(servings = "")).isValid)
    }

    @Test
    fun `too long comment is an error`() {
        val errors = validateDraft(draft(comment = "я".repeat(MAX_COMMENT_LENGTH + 1)))
        assertEquals("Не длиннее $MAX_COMMENT_LENGTH символов", errors.comment)
    }

    @Test
    fun `total time is the sum of steps`() {
        val value = draft(
            steps = listOf(
                step(key = 1, minutes = "10"),
                step(key = 2, minutes = "5", seconds = "30")
            )
        )
        assertEquals(930, draftTotalSeconds(value))
    }

    @Test
    fun `seconds are clamped to fifty nine`() {
        assertEquals(119, stepSeconds(step(minutes = "1", seconds = "75")))
    }

    @Test
    fun `minutes are clamped to the step limit`() {
        assertEquals(MAX_STEP_MINUTES * 60, stepSeconds(step(minutes = "999")))
    }

    @Test
    fun `too long total time is an error`() {
        val value = draft(
            steps = listOf(
                step(key = 1, minutes = "599"),
                step(key = 2, minutes = "599")
            )
        )
        assertFalse(validateDraft(value).isValid)
        assertEquals("Общее время не больше 10 часов", validateDraft(value).totalTime)
    }

    @Test
    fun `draft builds recipe with parsed steps and ingredients`() {
        val value = draft(
            title = "  Паста  ",
            comment = "  Не кипятить  ",
            steps = listOf(
                step(
                    key = 1,
                    text = " Варим ",
                    minutes = "10",
                    seconds = "30",
                    ingredients = listOf(
                        ingredient(key = 11, name = " Спагетти ", qty = "200", unit = " г "),
                        ingredient(key = 12, name = "   ", qty = "1"),
                        ingredient(key = 13, name = "Масло", note = " для формы ", optional = true)
                    )
                ),
                step(key = 2, text = "   ")
            )
        ).let { it.copy(category = " ") }

        val recipe = value.toRecipe(base = null, coverPath = "photo_1.jpg")

        assertEquals("Паста", recipe.title)
        assertEquals("Без категории", recipe.category)
        assertEquals("Не кипятить", recipe.comment)
        assertEquals("photo_1.jpg", recipe.coverPath)
        assertEquals(1, recipe.steps.size)
        val onlyStep = recipe.steps.single()
        assertEquals("Варим", onlyStep.text)
        assertEquals(630, onlyStep.durationSec)
        assertEquals(2, onlyStep.ingredients.size)
        assertEquals(Ingredient("Спагетти", 200.0, "г"), onlyStep.ingredients[0])
        assertEquals(Ingredient("Масло", null, null, "для формы", true), onlyStep.ingredients[1])
    }

    @Test
    fun `recipe totals come from steps`() {
        val recipe = Recipe(
            title = "Суп",
            category = "Супы",
            servings = 4,
            coverPath = null,
            steps = listOf(
                RecipeStep("Раз", 600),
                RecipeStep("Два", 1200)
            )
        )

        assertEquals(1800, recipe.timeSeconds)
        assertEquals(30, recipe.timeMinutes)
    }

    @Test
    fun `time minutes round up`() {
        val recipe = Recipe(
            title = "Чай",
            category = "Напитки",
            servings = 1,
            coverPath = null,
            steps = listOf(RecipeStep("Заварить", 90))
        )

        assertEquals(2, recipe.timeMinutes)
    }

    @Test
    fun `recipe to draft keeps steps ingredients and time`() {
        val recipe = Recipe(
            id = 3L,
            uid = "uid-3",
            title = "Салат",
            category = "Салаты",
            servings = 2,
            coverPath = "photo.jpg",
            comment = "Сразу подавать",
            steps = listOf(
                RecipeStep(
                    "Нарезать",
                    930,
                    listOf(Ingredient("Авокадо", 1.0, "шт"), Ingredient("Соль", null, "по вкусу"))
                ),
                RecipeStep("Смешать", 60)
            ),
            updatedAt = 5L,
            updatedBy = "device"
        )

        val keys = DraftKeys()
        val value = recipe.toDraft(keys)

        assertEquals("Салат", value.title)
        assertEquals("2", value.servings)
        assertEquals("Сразу подавать", value.comment)
        assertEquals(2, value.steps.size)
        assertEquals("15", value.steps[0].minutes)
        assertEquals("30", value.steps[0].seconds)
        assertEquals("1", value.steps[1].minutes)
        assertEquals("", value.steps[1].seconds)
        assertEquals("1", value.steps[0].ingredients[0].qty)
        assertEquals("по вкусу", value.steps[0].ingredients[1].unit)
        assertEquals(930 + 60, draftTotalSeconds(value))

        val restored = value.toRecipe(recipe, coverPath = "photo.jpg")
        assertEquals(3L, restored.id)
        assertEquals("uid-3", restored.uid)
        assertEquals(5L, restored.updatedAt)
        assertEquals("device", restored.updatedBy)
        assertEquals(recipe.steps, restored.steps)
        assertEquals("Сразу подавать", restored.comment)
    }

    @Test
    fun `qty input accepts comma and rejects negatives`() {
        assertEquals(1.5, parseQtyInput("1,5"))
        assertEquals(200.0, parseQtyInput(" 200 "))
        assertEquals(0.0, parseQtyInput("0"))
        assertNull(parseQtyInput(""))
        assertNull(parseQtyInput("-5"))
        assertNull(parseQtyInput("много"))
    }

    @Test
    fun `qty output uses russian comma and no trailing zeros`() {
        assertEquals("200", formatQtyInput(200.0))
        assertEquals("1,5", formatQtyInput(1.5))
        assertEquals("", formatQtyInput(null))
    }

    @Test
    fun `general list merges same name and unit`() {
        val recipe = Recipe(
            title = "Паста",
            category = "Горячее",
            servings = 2,
            coverPath = null,
            steps = listOf(
                RecipeStep(
                    "Соус",
                    600,
                    listOf(
                        Ingredient("Помидоры", 200.0, "г"),
                        Ingredient("Соль", null, "по вкусу")
                    )
                ),
                RecipeStep(
                    "Подача",
                    600,
                    listOf(
                        Ingredient("Помидоры", 300.0, "г"),
                        Ingredient("Базилик", null, "по вкусу")
                    )
                )
            )
        )

        val listed = generalIngredients(recipe)

        assertEquals(3, listed.size)
        val tomatoes = listed.single { it.name == "Помидоры" }
        assertEquals(500.0, tomatoes.qty ?: 0.0, 0.001)
        assertEquals("г", tomatoes.unit)
        assertEquals(2, listed.count { it.qty == null })
    }

    @Test
    fun `general list converts kilograms to grams`() {
        val recipe = Recipe(
            title = "Плов",
            category = "Горячее",
            servings = 2,
            coverPath = null,
            steps = listOf(
                RecipeStep("Раз", 300, listOf(Ingredient("Рис", 0.5, "кг"))),
                RecipeStep("Два", 300, listOf(Ingredient("Рис", 200.0, "г")))
            )
        )

        val rice = generalIngredients(recipe).single { it.name == "Рис" }
        assertEquals(700.0, rice.qty ?: 0.0, 0.001)
        assertEquals("г", rice.unit)
    }

    @Test
    fun `general list keeps optional only when all entries are optional`() {
        val recipe = Recipe(
            title = "Салат",
            category = "Салаты",
            servings = 2,
            coverPath = null,
            steps = listOf(
                RecipeStep("Раз", 300, listOf(Ingredient("Орехи", 10.0, "г", optional = true))),
                RecipeStep("Два", 300, listOf(Ingredient("Орехи", 20.0, "г", optional = false)))
            )
        )

        val nuts = generalIngredients(recipe).single { it.name == "Орехи" }
        assertEquals(30.0, nuts.qty ?: 0.0, 0.001)
        assertFalse(nuts.optional)
    }

    @Test
    fun `new draft starts with one empty step`() {
        val keys = DraftKeys()
        val value = newDraft(keys)
        assertEquals(1, value.steps.size)
        assertEquals("", value.steps.single().text)
        assertEquals(0, draftTotalSeconds(value))
        assertEquals("", value.category)
    }
}
