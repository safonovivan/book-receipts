package ru.bookreceipts.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ShoppingTest {

    private fun item(name: String, qty: Double? = null, unit: String? = null) =
        Ingredient(name, qty, unit)

    private fun recipe(
        title: String,
        servings: Int,
        vararg items: Ingredient
    ) = Recipe(
        title = title,
        category = "Готовое",
        servings = servings,
        coverPath = null,
        steps = listOf(RecipeStep(text = "Шаг", durationSec = 60, ingredients = items.toList()))
    )

    @Test
    fun `parses grams and kilograms`() {
        assertEquals(Amount(200.0, "г"), parseAmount("200 г"))
        assertEquals(Amount(1000.0, "г"), parseAmount("1 кг"))
        assertEquals(Amount(1500.0, "г"), parseAmount("1,5 кг"))
    }

    @Test
    fun `parses milliliters and liters`() {
        assertEquals(Amount(200.0, "мл"), parseAmount("200 мл"))
        assertEquals(Amount(500.0, "мл"), parseAmount("0,5 л"))
    }

    @Test
    fun `parses spoons pieces and cloves`() {
        assertEquals(Amount(2.0, "ст. л."), parseAmount("2 ст. л."))
        assertEquals(Amount(1.0, "ч. л."), parseAmount("1 ч. л."))
        assertEquals(Amount(1.0, "шт"), parseAmount("1 шт"))
        assertEquals(Amount(3.0, "зубч."), parseAmount("3 зубчика"))
    }

    @Test
    fun `non numeric amounts stay as text`() {
        assertEquals(Amount(null, "по вкусу"), parseAmount("по вкусу"))
        assertEquals(Amount(null, "немного"), parseAmount("немного"))
        assertEquals(Amount(null, null), parseAmount(""))
    }

    @Test
    fun `normalizes stored quantity and unit`() {
        assertEquals(Amount(1000.0, "г"), normalizeAmount(1.0, "кг"))
        assertEquals(Amount(500.0, "мл"), normalizeAmount(0.5, "л"))
        assertEquals(Amount(2.0, "зубч."), normalizeAmount(2.0, "зубчика"))
        assertEquals(Amount(null, "по вкусу"), normalizeAmount(null, "по вкусу"))
        assertEquals(Amount(null, null), normalizeAmount(null, "  "))
    }

    @Test
    fun `sums compatible units with portions`() {
        val a = recipe("Салат", 2, item("Помидоры", 200.0, "г"))
        val b = recipe("Суп", 3, item("Помидоры", 300.0, "г"))

        val lines = buildShoppingLines(
            listOf(RecipePortion(a, 4), RecipePortion(b, 3))
        )

        val tomatoes = lines.single { it.name == "Помидоры" }
        assertEquals(700.0, tomatoes.qty ?: 0.0, 0.001)
        assertEquals("г", tomatoes.unit)
    }

    @Test
    fun `collects ingredients from every step`() {
        val recipe = Recipe(
            title = "Паста",
            category = "Горячее",
            servings = 2,
            coverPath = null,
            steps = listOf(
                RecipeStep("Варим", 600, listOf(item("Спагетти", 200.0, "г"))),
                RecipeStep("Соус", 480, listOf(item("Помидоры", 250.0, "г"))),
                RecipeStep("Подача", 420, listOf(item("Пармезан", 40.0, "г")))
            )
        )

        val lines = buildShoppingLines(listOf(RecipePortion(recipe, 2)))

        assertEquals(3, lines.size)
        assertEquals(200.0, lines.single { it.name == "Спагетти" }.qty ?: 0.0, 0.001)
        assertEquals(40.0, lines.single { it.name == "Пармезан" }.qty ?: 0.0, 0.001)
    }

    @Test
    fun `same ingredient in two steps is summed`() {
        val recipe = Recipe(
            title = "Суп",
            category = "Супы",
            servings = 2,
            coverPath = null,
            steps = listOf(
                RecipeStep("Обжарка", 300, listOf(item("Масло сливочное", 20.0, "г"))),
                RecipeStep("Подача", 300, listOf(item("Масло сливочное", 10.0, "г")))
            )
        )

        val lines = buildShoppingLines(listOf(RecipePortion(recipe, 2)))

        val butter = lines.single { it.name == "Масло сливочное" }
        assertEquals(30.0, butter.qty ?: 0.0, 0.001)
    }

    @Test
    fun `kilograms become grams in the list`() {
        val recipe = recipe("Плов", 2, item("Рис", 0.5, "кг"))

        val lines = buildShoppingLines(listOf(RecipePortion(recipe, 2)))

        val rice = lines.single { it.name == "Рис" }
        assertEquals(500.0, rice.qty ?: 0.0, 0.001)
        assertEquals("г", rice.unit)
    }

    @Test
    fun `ingredient note travels to the list`() {
        val recipe = recipe(
            "Шарлотка",
            8,
            Ingredient("Масло сливочное", 10.0, "г", "для формы", optional = true)
        )

        val lines = buildShoppingLines(listOf(RecipePortion(recipe, 8)))

        assertEquals("для формы", lines.single().note)
    }

    @Test
    fun `same ingredient notes from two recipes are merged`() {
        val cake = recipe(
            "Шарлотка",
            8,
            Ingredient("Масло сливочное", 10.0, "г", "для формы")
        )
        val cookies = recipe(
            "Печенье",
            4,
            Ingredient("Масло сливочное", 20.0, "г", "для теста")
        )

        val lines = buildShoppingLines(
            listOf(RecipePortion(cake, 8), RecipePortion(cookies, 4))
        )

        val butter = lines.single { it.name == "Масло сливочное" }
        assertEquals(30.0, butter.qty ?: 0.0, 0.001)
        assertEquals("для формы · для теста", butter.note)
    }

    @Test
    fun `same note from two recipes is not duplicated`() {
        val first = recipe("Шарлотка", 8, Ingredient("Масло сливочное", 10.0, "г", "для формы"))
        val second = recipe("Кекс", 8, Ingredient("Масло сливочное", 20.0, "г", " Для формы "))

        val lines = buildShoppingLines(
            listOf(RecipePortion(first, 8), RecipePortion(second, 8))
        )

        assertEquals("для формы", lines.single().note)
    }

    @Test
    fun `incompatible units are separate lines`() {
        val a = recipe("Салат", 2, item("Лук", 1.0, "шт"))
        val b = recipe("Суп", 3, item("Лук", 2.0, "луковицы"))

        val lines = buildShoppingLines(listOf(RecipePortion(a, 2), RecipePortion(b, 3)))
        val onion = lines.filter { it.name == "Лук" }

        assertEquals(2, onion.size)
    }

    @Test
    fun `qualitative amounts are not merged`() {
        val a = recipe("Салат", 2, item("Соль", null, "по вкусу"))
        val b = recipe("Суп", 3, item("Соль", null, "по вкусу"))

        val lines = buildShoppingLines(listOf(RecipePortion(a, 2), RecipePortion(b, 3)))
        val salt = lines.filter { it.name == "Соль" }

        assertEquals(2, salt.size)
    }

    @Test
    fun `groups are detected by name`() {
        assertEquals(ShoppingGroup.VEGETABLES, groupFor("Помидоры черри"))
        assertEquals(ShoppingGroup.MEAT, groupFor("Куриное филе"))
        assertEquals(ShoppingGroup.DAIRY, groupFor("Молоко 3,2%"))
        assertEquals(ShoppingGroup.GROCERY, groupFor("Мука пшеничная"))
        assertEquals(ShoppingGroup.OTHER, groupFor("Салфетки"))
    }

    @Test
    fun `creamy words are dairy and plums are vegetables`() {
        assertEquals(ShoppingGroup.DAIRY, groupFor("Сливки 20%"))
        assertEquals(ShoppingGroup.DAIRY, groupFor("Масло сливочное"))
        assertEquals(ShoppingGroup.VEGETABLES, groupFor("Слива"))
        assertEquals(ShoppingGroup.GROCERY, groupFor("Оливковое масло"))
        assertEquals(ShoppingGroup.GROCERY, groupFor("Перец черный"))
        assertEquals(ShoppingGroup.VEGETABLES, groupFor("Перец болгарский"))
    }

    @Test
    fun `lines are sorted by group order`() {
        val recipe = recipe(
            "Всё",
            2,
            item("Салфетки", 1.0, "шт"),
            item("Мука", 100.0, "г"),
            item("Молоко", 100.0, "мл"),
            item("Курица", 300.0, "г"),
            item("Помидоры", 2.0, "шт")
        )

        val groups = buildShoppingLines(listOf(RecipePortion(recipe, 2))).map { it.group }

        assertEquals(
            listOf(
                ShoppingGroup.VEGETABLES,
                ShoppingGroup.MEAT,
                ShoppingGroup.DAIRY,
                ShoppingGroup.GROCERY,
                ShoppingGroup.OTHER
            ),
            groups
        )
    }

    @Test
    fun `quantity formatting uses russian comma`() {
        assertEquals("0,5 кг", formatQuantity(0.5, "кг"))
        assertEquals("2 шт", formatQuantity(2.0, "шт"))
        assertEquals("1500 г", formatQuantity(1500.0, "г"))
        assertEquals("по вкусу", formatQuantity(null, "по вкусу"))
    }

    @Test
    fun `share text skips checked items`() {
        val items = listOf(
            ShoppingItem(uid = "1", name = "Помидоры", qty = 500.0, unit = "г", group = ShoppingGroup.VEGETABLES.title),
            ShoppingItem(uid = "2", name = "Сыр", qty = 200.0, unit = "г", group = ShoppingGroup.DAIRY.title, checked = true)
        )

        val text = shareText(items)

        assertEquals(true, text.contains("Помидоры — 500 г"))
        assertEquals(false, text.contains("Сыр"))
        assertEquals(true, text.contains("Овощи и фрукты"))
    }

    @Test
    fun `match key ignores source for numeric items`() {
        val fromSalad = ShoppingItem(
            name = "Помидоры",
            qty = 500.0,
            unit = "г",
            group = ShoppingGroup.VEGETABLES.title,
            source = "Салат"
        )
        val fromSoup = fromSalad.copy(source = "Суп")

        assertEquals(shoppingMatchKey(fromSalad), shoppingMatchKey(fromSoup))
    }

    @Test
    fun `match key keeps source for qualitative items`() {
        val fromSalad = ShoppingItem(
            name = "Соль",
            qty = null,
            unit = "по вкусу",
            group = ShoppingGroup.GROCERY.title,
            source = "Салат"
        )
        val fromSoup = fromSalad.copy(source = "Суп")

        assertEquals(false, shoppingMatchKey(fromSalad) == shoppingMatchKey(fromSoup))
    }

    @Test
    fun `match key normalizes case and whitespace`() {
        val first = ShoppingItem(
            name = " Помидоры ",
            qty = 500.0,
            unit = " Г ",
            group = ShoppingGroup.VEGETABLES.title,
            source = "Салат"
        )
        val second = ShoppingItem(
            name = "помидоры",
            qty = 500.0,
            unit = "г",
            group = ShoppingGroup.VEGETABLES.title,
            source = "суп"
        )

        assertEquals(shoppingMatchKey(first), shoppingMatchKey(second))
    }

    @Test
    fun `match key separates unit and group`() {
        val grams = ShoppingItem(
            name = "Помидоры",
            qty = 500.0,
            unit = "г",
            group = ShoppingGroup.VEGETABLES.title
        )

        assertEquals(false, shoppingMatchKey(grams) == shoppingMatchKey(grams.copy(unit = "шт")))
        assertEquals(false, shoppingMatchKey(grams) == shoppingMatchKey(grams.copy(group = ShoppingGroup.OTHER.title)))
    }
}
