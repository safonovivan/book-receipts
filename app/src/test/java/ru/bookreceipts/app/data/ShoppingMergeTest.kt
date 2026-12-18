package ru.bookreceipts.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingMergeTest {

    private fun ingredient(name: String, qty: Double?, unit: String?) =
        Ingredient(name, qty, unit)

    private fun recipe(title: String, servings: Int, vararg items: Ingredient) =
        Recipe(
            title = title,
            category = "Готовое",
            servings = servings,
            coverPath = null,
            steps = listOf(RecipeStep(text = "Шаг", durationSec = 60, ingredients = items.toList()))
        )

    private fun line(
        name: String,
        qty: Double?,
        unit: String?,
        source: String? = "Рецепт",
        note: String? = null
    ) = ShoppingLine(
        name = name,
        qty = qty,
        unit = unit,
        group = groupFor(name),
        source = source,
        note = note
    )

    @Test
    fun `matches singular plural and case forms`() {
        assertEquals(ingredientNameKey("Помидоры"), ingredientNameKey("помидор"))
        assertEquals(ingredientNameKey("Помидоры"), ingredientNameKey("помидоров"))
        assertEquals(ingredientNameKey("Яйца"), ingredientNameKey("Яйцо"))
        assertEquals(ingredientNameKey("Яиц"), ingredientNameKey("Яйцо"))
        assertEquals(ingredientNameKey("Огурцы"), ingredientNameKey("Огурец"))
        assertEquals(ingredientNameKey("Перца"), ingredientNameKey("Перец"))
        assertEquals(ingredientNameKey("Соли"), ingredientNameKey("Соль"))
    }

    @Test
    fun `matches synonyms and word order`() {
        assertEquals(ingredientNameKey("Томаты"), ingredientNameKey("Помидоры"))
        assertEquals(ingredientNameKey("Масло сливочное"), ingredientNameKey("Сливочное масло"))
        assertEquals(ingredientNameKey("Сахарный песок"), ingredientNameKey("Сахар"))
        assertEquals(ingredientNameKey("Лук репчатый"), ingredientNameKey("Лук"))
        assertEquals(ingredientNameKey("Луковица"), ingredientNameKey("Лук"))
    }

    @Test
    fun `keeps meaningful qualifiers and different products apart`() {
        assertNotEquals(ingredientNameKey("Сливки"), ingredientNameKey("Слива"))
        assertNotEquals(ingredientNameKey("Молоко 3,2%"), ingredientNameKey("Молоко"))
        assertNotEquals(ingredientNameKey("Помидоры черри"), ingredientNameKey("Помидоры"))
        assertNotEquals(ingredientNameKey("Перец черный"), ingredientNameKey("Перец болгарский"))
        assertTrue(ingredientNameKey("Молоко 3,2%").contains("3.2%"))
    }

    @Test
    fun `build sums smart matches within one batch`() {
        val first = recipe("Салат", 2, ingredient("Помидоры", 200.0, "г"))
        val second = recipe("Суп", 2, ingredient("Томаты", 300.0, "г"))

        val lines = buildShoppingLines(
            listOf(RecipePortion(first, 2), RecipePortion(second, 2))
        )

        val tomatoes = lines.single { ingredientNameKey(it.name) == ingredientNameKey("Помидоры") }
        assertEquals(500.0, tomatoes.qty ?: 0.0, 0.001)
        assertEquals("г", tomatoes.unit)
    }

    @Test
    fun `build sums reordered words`() {
        val first = recipe("Одно", 1, ingredient("Масло сливочное", 20.0, "г"))
        val second = recipe("Другое", 1, ingredient("Сливочное масло", 10.0, "г"))

        val lines = buildShoppingLines(
            listOf(RecipePortion(first, 1), RecipePortion(second, 1))
        )

        val butter = lines.single { ingredientNameKey(it.name) == ingredientNameKey("Масло сливочное") }
        assertEquals(30.0, butter.qty ?: 0.0, 0.001)
    }

    @Test
    fun `merge updates existing item keeps uid and reopens checked`() {
        val existing = ShoppingItem(
            id = 4L,
            uid = "tomatoes-uid",
            name = "Помидоры",
            qty = 150.0,
            unit = "г",
            group = ShoppingGroup.VEGETABLES.title,
            checked = true,
            source = "Старый рецепт",
            sort = 2
        )
        val additions = listOf(line("Томаты", 250.0, "г", "Новый рецепт"))

        val plan = planShoppingMerge(
            existing = listOf(existing),
            additions = additions,
            now = 5_000L,
            nextSort = 3,
            newUid = { "should-not-be-used" }
        )

        assertTrue(plan.inserts.isEmpty())
        val updated = plan.updates.single()
        assertEquals(4L, updated.id)
        assertEquals("tomatoes-uid", updated.uid)
        assertEquals("Помидоры", updated.name)
        assertEquals(400.0, updated.qty ?: 0.0, 0.001)
        assertFalse(updated.checked)
        assertEquals("Старый рецепт", updated.source)
        assertEquals(5_000L, updated.updatedAt)
    }

    @Test
    fun `merge inserts new item with next sort and generated uid`() {
        val existing = ShoppingItem(
            id = 1L,
            uid = "old",
            name = "Сыр",
            qty = 100.0,
            unit = "г",
            group = ShoppingGroup.DAIRY.title,
            sort = 5
        )

        val plan = planShoppingMerge(
            existing = listOf(existing),
            additions = listOf(line("Помидоры", 200.0, "г")),
            now = 9_000L,
            nextSort = 6,
            newUid = { "new-uid" }
        )

        val inserted = plan.inserts.single()
        assertEquals("new-uid", inserted.uid)
        assertEquals("Помидоры", inserted.name)
        assertEquals(200.0, inserted.qty ?: 0.0, 0.001)
        assertEquals(6, inserted.sort)
        assertFalse(inserted.checked)
        assertTrue(plan.updates.isEmpty())
    }

    @Test
    fun `merge does not duplicate qualitative line from same recipe`() {
        val existing = ShoppingItem(
            id = 2L,
            uid = "salt-uid",
            name = "Соль",
            qty = null,
            unit = "по вкусу",
            group = ShoppingGroup.GROCERY.title,
            checked = true,
            source = "Суп",
            sort = 0
        )
        val recipe = recipe("Суп", 2, ingredient("Соль", null, "по вкусу"))
        val additions = buildShoppingLines(listOf(RecipePortion(recipe, 2)))

        val plan = planShoppingMerge(
            existing = listOf(existing),
            additions = additions,
            now = 7_000L,
            nextSort = 1,
            newUid = { "unused" }
        )

        assertTrue(plan.inserts.isEmpty())
        val updated = plan.updates.single()
        assertEquals("salt-uid", updated.uid)
        assertEquals(null, updated.qty)
        assertFalse(updated.checked)
    }

    @Test
    fun `merge keeps qualitative lines from different recipes separate`() {
        val existing = ShoppingItem(
            id = 2L,
            uid = "salt-soup",
            name = "Соль",
            qty = null,
            unit = "по вкусу",
            group = ShoppingGroup.GROCERY.title,
            source = "Суп",
            sort = 0
        )
        val recipe = recipe("Салат", 2, ingredient("Соль", null, "по вкусу"))
        val additions = buildShoppingLines(listOf(RecipePortion(recipe, 2)))

        val plan = planShoppingMerge(
            existing = listOf(existing),
            additions = additions,
            now = 7_000L,
            nextSort = 1,
            newUid = { "new-salt" }
        )

        assertTrue(plan.updates.isEmpty())
        assertEquals("new-salt", plan.inserts.single().uid)
        assertEquals("Салат", plan.inserts.single().source)
    }

    @Test
    fun `merge keeps different units separate`() {
        val existing = ShoppingItem(
            id = 3L,
            uid = "onion-pcs",
            name = "Лук",
            qty = 1.0,
            unit = "шт",
            group = ShoppingGroup.VEGETABLES.title
        )

        val plan = planShoppingMerge(
            existing = listOf(existing),
            additions = listOf(line("Лук", 500.0, "г")),
            now = 1_000L,
            nextSort = 1,
            newUid = { "onion-g" }
        )

        assertTrue(plan.updates.isEmpty())
        assertEquals("onion-g", plan.inserts.single().uid)
    }

    @Test
    fun `merge appends new note to existing note`() {
        val existing = ShoppingItem(
            id = 4L,
            uid = "butter-uid",
            name = "Масло сливочное",
            qty = 10.0,
            unit = "г",
            group = ShoppingGroup.DAIRY.title,
            note = "для формы",
            sort = 1
        )

        val plan = planShoppingMerge(
            existing = listOf(existing),
            additions = listOf(line("Масло сливочное", 20.0, "г", note = "для теста")),
            now = 5_000L,
            nextSort = 2,
            newUid = { "unused" }
        )

        val updated = plan.updates.single()
        assertEquals(30.0, updated.qty ?: 0.0, 0.001)
        assertEquals("для формы · для теста", updated.note)
    }

    @Test
    fun `merge does not duplicate existing note`() {
        val existing = ShoppingItem(
            id = 4L,
            uid = "butter-uid",
            name = "Масло сливочное",
            qty = 10.0,
            unit = "г",
            group = ShoppingGroup.DAIRY.title,
            note = "для формы",
            sort = 1
        )

        val plan = planShoppingMerge(
            existing = listOf(existing),
            additions = listOf(line("Масло сливочное", 20.0, "г", note = " Для формы ")),
            now = 5_000L,
            nextSort = 2,
            newUid = { "unused" }
        )

        assertEquals("для формы", plan.updates.single().note)
    }

    @Test
    fun `merge keeps existing note when addition has none`() {
        val existing = ShoppingItem(
            id = 4L,
            uid = "butter-uid",
            name = "Масло сливочное",
            qty = 10.0,
            unit = "г",
            group = ShoppingGroup.DAIRY.title,
            note = "для формы",
            sort = 1
        )

        val plan = planShoppingMerge(
            existing = listOf(existing),
            additions = listOf(line("Масло сливочное", 20.0, "г")),
            now = 5_000L,
            nextSort = 2,
            newUid = { "unused" }
        )

        assertEquals("для формы", plan.updates.single().note)
    }

    @Test
    fun `merge combines duplicate additions into one insert`() {
        val plan = planShoppingMerge(
            existing = emptyList(),
            additions = listOf(
                line("Соль", null, "по вкусу", "Суп"),
                line("Соль", null, "по вкусу", "Суп")
            ),
            now = 1_000L,
            nextSort = 0,
            newUid = { "salt-uid" }
        )

        assertEquals(1, plan.inserts.size)
        assertEquals("salt-uid", plan.inserts.single().uid)
    }
}
