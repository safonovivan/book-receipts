package ru.bookreceipts.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyMigrationTest {

    @Test
    fun `legacy amount becomes quantity and unit`() {
        assertEquals(
            Ingredient("Спагетти", 200.0, "г"),
            legacyIngredient("Спагетти", "200 г")
        )
        assertEquals(
            Ingredient("Сахар", 150.0, "г"),
            legacyIngredient("Сахар", "150 г")
        )
    }

    @Test
    fun `legacy kilograms are normalized to grams`() {
        assertEquals(
            Ingredient("Рис", 1000.0, "г"),
            legacyIngredient("Рис", "1 кг")
        )
    }

    @Test
    fun `legacy qualitative amount keeps unit text`() {
        assertEquals(
            Ingredient("Соль", null, "по вкусу"),
            legacyIngredient("Соль", "по вкусу")
        )
        assertEquals(
            Ingredient("Чеснок", 2.0, "зубч."),
            legacyIngredient("Чеснок", "2 зубчика")
        )
    }

    @Test
    fun `legacy empty amount becomes empty ingredient`() {
        assertEquals(
            Ingredient("Перец", null, null),
            legacyIngredient("Перец", "")
        )
    }

    @Test
    fun `legacy time becomes first step duration`() {
        assertEquals(1500, legacyStepDurationSec(25))
        assertEquals(0, legacyStepDurationSec(-5))
    }

    @Test
    fun `legacy step is created only when needed`() {
        assertTrue(needsLegacyStep(hasSteps = false, hasIngredients = true, timeMinutes = 0))
        assertTrue(needsLegacyStep(hasSteps = false, hasIngredients = false, timeMinutes = 25))
        assertFalse(needsLegacyStep(hasSteps = true, hasIngredients = true, timeMinutes = 25))
        assertFalse(needsLegacyStep(hasSteps = false, hasIngredients = false, timeMinutes = 0))
    }
}
