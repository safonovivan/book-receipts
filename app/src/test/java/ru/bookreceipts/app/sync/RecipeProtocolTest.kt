package ru.bookreceipts.app.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.bookreceipts.app.data.Ingredient
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeStep

class RecipeProtocolTest {

    private fun sample() = Recipe(
        uid = "uid-1",
        title = "Паста",
        category = "Горячее",
        servings = 2,
        coverPath = "local-name.jpg",
        comment = "Не кипятить",
        steps = listOf(
            RecipeStep(
                text = "Варим",
                durationSec = 600,
                ingredients = listOf(
                    Ingredient("Спагетти", 200.0, "г"),
                    Ingredient("Соль", null, "по вкусу", "крупная", optional = true)
                )
            ),
            RecipeStep(text = "Подаём", durationSec = 60)
        ),
        updatedAt = 1234L,
        updatedBy = "device-a"
    )

    @Test
    fun `json keeps steps and their ingredients`() {
        val json = SyncProtocol.recipeJson(sample(), coverSha = null)
        val restored = SyncProtocol.recipeFromJson(json, coverPath = null)

        assertEquals("uid-1", restored.uid)
        assertEquals("Паста", restored.title)
        assertEquals(2, restored.servings)
        assertEquals("Не кипятить", restored.comment)
        assertEquals(2, restored.steps.size)
        assertEquals("Варим", restored.steps[0].text)
        assertEquals(600, restored.steps[0].durationSec)
        assertEquals(2, restored.steps[0].ingredients.size)
        assertEquals(Ingredient("Спагетти", 200.0, "г"), restored.steps[0].ingredients[0])
        assertEquals(
            Ingredient("Соль", null, "по вкусу", "крупная", optional = true),
            restored.steps[0].ingredients[1]
        )
        assertEquals(0, restored.steps[1].ingredients.size)
        assertNull(restored.coverPath)
    }

    @Test
    fun `json does not carry local cover name`() {
        val json = SyncProtocol.recipeJson(sample(), coverSha = "abc")
        assertFalse(json.has("coverPath"))
        assertEquals("abc", json.getString("coverSha256"))
    }

    @Test
    fun `json timeSec equals sum of steps`() {
        val json = SyncProtocol.recipeJson(sample(), coverSha = null)
        assertEquals(660, json.getInt("timeSec"))
        assertFalse(json.has("timeMinutes"))
    }

    @Test
    fun `json hash matches content hash`() {
        val recipe = sample()
        val json = SyncProtocol.recipeJson(recipe, coverSha = "cover")
        assertEquals(ContentHash.of(recipe, "cover"), json.getString("hash"))
    }

    @Test
    fun `round trip keeps the same hash`() {
        val recipe = sample()
        val json = SyncProtocol.recipeJson(recipe, coverSha = null)
        val restored = SyncProtocol.recipeFromJson(json, coverPath = null)

        assertEquals(ContentHash.of(recipe, null), ContentHash.of(restored, null))
    }

    @Test
    fun `blank comment becomes null`() {
        val json = SyncProtocol.recipeJson(sample().copy(comment = "   "), coverSha = null)
        val restored = SyncProtocol.recipeFromJson(json, coverPath = null)
        assertNull(restored.comment)
    }

    @Test
    fun `deleted recipe keeps mark`() {
        val json = SyncProtocol.recipeJson(sample().copy(deletedAt = 999L), coverSha = null)
        val restored = SyncProtocol.recipeFromJson(json, coverPath = null)
        assertEquals(999L, restored.deletedAt)
    }

    @Test
    fun `negative duration is clamped to zero`() {
        val json = SyncProtocol.recipeJson(sample(), coverSha = null)
        val step = json.getJSONArray("steps").getJSONObject(0)
        step.put("durationSec", -5)

        val restored = SyncProtocol.recipeFromJson(json, coverPath = null)
        assertEquals(0, restored.steps[0].durationSec)
    }

    @Test
    fun `diagnostic state json keeps cover path`() {
        val recipe = sample()
        val json = SyncState.recipeJson(recipe, coverSha = null)
        assertEquals("local-name.jpg", json.getString("coverPath"))

        val restored = SyncState.recipeFromJson(json)
        assertEquals("local-name.jpg", restored.coverPath)
        assertTrue(json.getJSONArray("steps").length() == 2)
    }
}
