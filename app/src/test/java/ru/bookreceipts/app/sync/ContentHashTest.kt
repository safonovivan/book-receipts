package ru.bookreceipts.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import ru.bookreceipts.app.data.Ingredient
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeStep
import ru.bookreceipts.app.data.ShoppingItem

class ContentHashTest {

    private fun step(
        text: String = "Варить",
        durationSec: Int = 1500,
        ingredients: List<Ingredient> = listOf(Ingredient("Спагетти", 200.0, "г"))
    ) = RecipeStep(text = text, durationSec = durationSec, ingredients = ingredients)

    private fun recipe(
        uid: String = "uid-1",
        title: String = "Паста",
        category: String = "Горячее",
        servings: Int = 2,
        coverPath: String? = null,
        comment: String? = null,
        steps: List<RecipeStep> = listOf(step()),
        updatedAt: Long = 1L,
        updatedBy: String? = "device-a"
    ) = Recipe(
        uid = uid,
        title = title,
        category = category,
        servings = servings,
        coverPath = coverPath,
        comment = comment,
        steps = steps,
        updatedAt = updatedAt,
        updatedBy = updatedBy
    )

    @Test
    fun sameContentProducesSameHash() {
        assertEquals(ContentHash.of(recipe(), null), ContentHash.of(recipe(), null))
    }

    @Test
    fun titleChangeChangesHash() {
        assertNotEquals(
            ContentHash.of(recipe(), null),
            ContentHash.of(recipe(title = "Паста 2"), null)
        )
    }

    @Test
    fun servingsChangeChangesHash() {
        assertNotEquals(
            ContentHash.of(recipe(), null),
            ContentHash.of(recipe(servings = 4), null)
        )
    }

    @Test
    fun commentChangesHash() {
        assertNotEquals(
            ContentHash.of(recipe(), null),
            ContentHash.of(recipe(comment = "Не кипятить"), null)
        )
    }

    @Test
    fun blankCommentIsSameAsNull() {
        assertEquals(
            ContentHash.of(recipe(comment = null), null),
            ContentHash.of(recipe(comment = "   "), null)
        )
    }

    @Test
    fun stepDurationChangesHash() {
        assertNotEquals(
            ContentHash.of(recipe(), null),
            ContentHash.of(recipe(steps = listOf(step(durationSec = 1501))), null)
        )
    }

    @Test
    fun ingredientBoundaryIsUnambiguous() {
        val first = recipe(steps = listOf(step(ingredients = listOf(Ingredient("ab", null, "c")))))
        val second = recipe(steps = listOf(step(ingredients = listOf(Ingredient("a", null, "bc")))))
        assertNotEquals(ContentHash.of(first, null), ContentHash.of(second, null))
    }

    @Test
    fun stepOrderMatters() {
        val first = recipe(steps = listOf(step(text = "Раз"), step(text = "Два")))
        val second = recipe(steps = listOf(step(text = "Два"), step(text = "Раз")))
        assertNotEquals(ContentHash.of(first, null), ContentHash.of(second, null))
    }

    @Test
    fun stepCountMatters() {
        val first = recipe(steps = listOf(step(text = "Раз")))
        val second = recipe(steps = listOf(step(text = "Раз"), step(text = "")))
        assertNotEquals(ContentHash.of(first, null), ContentHash.of(second, null))
    }

    @Test
    fun ingredientBelongsToItsStep() {
        val first = recipe(
            steps = listOf(
                step(text = "Раз", ingredients = listOf(Ingredient("Соль", null, "по вкусу"))),
                step(text = "Два", ingredients = emptyList())
            )
        )
        val second = recipe(
            steps = listOf(
                step(text = "Раз", ingredients = emptyList()),
                step(text = "Два", ingredients = listOf(Ingredient("Соль", null, "по вкусу")))
            )
        )
        assertNotEquals(ContentHash.of(first, null), ContentHash.of(second, null))
    }

    @Test
    fun ingredientFieldsChangeHash() {
        val base = recipe()
        assertNotEquals(
            base.let { ContentHash.of(it, null) },
            ContentHash.of(recipe(steps = listOf(step(ingredients = listOf(Ingredient("Спагетти", 250.0, "г"))))), null)
        )
        assertNotEquals(
            base.let { ContentHash.of(it, null) },
            ContentHash.of(recipe(steps = listOf(step(ingredients = listOf(Ingredient("Спагетти", 200.0, "кг"))))), null)
        )
        assertNotEquals(
            base.let { ContentHash.of(it, null) },
            ContentHash.of(recipe(steps = listOf(step(ingredients = listOf(Ingredient("Спагетти", 200.0, "г", "тонкие"))))), null)
        )
        assertNotEquals(
            base.let { ContentHash.of(it, null) },
            ContentHash.of(recipe(steps = listOf(step(ingredients = listOf(Ingredient("Спагетти", 200.0, "г", null, true))))), null)
        )
    }

    @Test
    fun nullQuantityDiffersFromZero() {
        val noQty = recipe(steps = listOf(step(ingredients = listOf(Ingredient("Соль", null, "по вкусу")))))
        val zero = recipe(steps = listOf(step(ingredients = listOf(Ingredient("Соль", 0.0, "по вкусу")))))
        assertNotEquals(ContentHash.of(noQty, null), ContentHash.of(zero, null))
    }

    @Test
    fun quantityIsRoundedToMilli() {
        val exact = recipe(steps = listOf(step(ingredients = listOf(Ingredient("Спагетти", 200.0, "г")))))
        val noisy = recipe(steps = listOf(step(ingredients = listOf(Ingredient("Спагетти", 200.0004, "г")))))
        assertEquals(ContentHash.of(exact, null), ContentHash.of(noisy, null))
    }

    @Test
    fun unitCaseAndYoAreIgnored() {
        val lower = recipe(steps = listOf(step(ingredients = listOf(Ingredient("Свекла", 1.0, "шт")))))
        val upper = recipe(steps = listOf(step(ingredients = listOf(Ingredient("Свекла", 1.0, " ШТ ")))))
        assertEquals(ContentHash.of(lower, null), ContentHash.of(upper, null))
    }

    @Test
    fun coverChangesHash() {
        assertNotEquals(ContentHash.of(recipe(), null), ContentHash.of(recipe(), "abc123"))
    }

    @Test
    fun coverPathNameDoesNotAffectHash() {
        val first = recipe(coverPath = "sample_pasta.jpg")
        val second = recipe(coverPath = "photo_123.jpg")
        assertEquals(ContentHash.of(first, "same-sha"), ContentHash.of(second, "same-sha"))
    }

    @Test
    fun syncFieldsDoNotAffectHash() {
        val first = recipe(updatedAt = 1L, updatedBy = "a")
        val second = recipe(updatedAt = 999999L, updatedBy = "b", uid = "other-uid")
        assertEquals(ContentHash.of(first, null), ContentHash.of(second, null))
    }

    @Test
    fun hashIsHexSha256() {
        val hash = ContentHash.of(recipe(), null)
        assertEquals(64, hash.length)
        assertEquals(hash.lowercase(), hash)
    }

    private fun shoppingItem(
        uid: String = "s1",
        name: String = "Помидоры",
        qty: Double? = 500.0,
        unit: String? = "г",
        group: String = "Овощи и фрукты",
        checked: Boolean = false,
        source: String? = "Салат",
        note: String? = null,
        sort: Int = 0,
        updatedAt: Long = 1L,
        deletedAt: Long? = null
    ) = ShoppingItem(
        uid = uid,
        name = name,
        qty = qty,
        unit = unit,
        group = group,
        checked = checked,
        source = source,
        note = note,
        sort = sort,
        updatedAt = updatedAt,
        deletedAt = deletedAt
    )

    @Test
    fun sameShoppingContentProducesSameHash() {
        assertEquals(ContentHash.of(shoppingItem()), ContentHash.of(shoppingItem()))
    }

    @Test
    fun shoppingFieldsChangeHash() {
        val base = ContentHash.of(shoppingItem())
        assertNotEquals(base, ContentHash.of(shoppingItem(name = "Огурцы")))
        assertNotEquals(base, ContentHash.of(shoppingItem(qty = 400.0)))
        assertNotEquals(base, ContentHash.of(shoppingItem(unit = "кг")))
        assertNotEquals(base, ContentHash.of(shoppingItem(group = "Прочее")))
        assertNotEquals(base, ContentHash.of(shoppingItem(checked = true)))
        assertNotEquals(base, ContentHash.of(shoppingItem(source = "Суп")))
        assertNotEquals(base, ContentHash.of(shoppingItem(note = "спелые")))
        assertNotEquals(base, ContentHash.of(shoppingItem(sort = 3)))
    }

    @Test
    fun shoppingSyncFieldsDoNotAffectHash() {
        val first = shoppingItem(uid = "a", updatedAt = 1L, deletedAt = null)
        val second = shoppingItem(uid = "b", updatedAt = 999L, deletedAt = 999L)
        assertEquals(ContentHash.of(first), ContentHash.of(second))
    }

    @Test
    fun blankTextIsSameAsNull() {
        val withNulls = shoppingItem(unit = null, source = null, note = null)
        val withBlanks = shoppingItem(unit = "  ", source = "", note = " ")
        assertEquals(ContentHash.of(withNulls), ContentHash.of(withBlanks))
    }

    @Test
    fun nullQuantityDiffersFromZeroForShopping() {
        assertNotEquals(
            ContentHash.of(shoppingItem(qty = null, unit = "по вкусу")),
            ContentHash.of(shoppingItem(qty = 0.0, unit = "по вкусу"))
        )
    }

    @Test
    fun shoppingHashIsHexSha256() {
        val hash = ContentHash.of(shoppingItem())
        assertEquals(64, hash.length)
        assertEquals(hash.lowercase(), hash)
    }
}
