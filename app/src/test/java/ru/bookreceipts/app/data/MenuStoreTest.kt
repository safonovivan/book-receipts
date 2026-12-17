package ru.bookreceipts.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuStoreTest {

    private fun menu(id: String, title: String, vararg uids: String, updatedAt: Long = 1L) =
        Menu(id = id, title = title, recipeUids = uids.toList(), updatedAt = updatedAt)

    @Test
    fun `create trims title and limits length`() {
        var counter = 0
        val result = MenuOps.create(
            existing = emptyList(),
            rawTitle = "  " + "а".repeat(60) + "  ",
            recipeUids = listOf("r1", "r2"),
            now = 10L,
            newId = { "m${++counter}" }
        )
        assertEquals(1, result.size)
        assertEquals(40, result.first().title.length)
        assertEquals("m1", result.first().id)
        assertEquals(listOf("r1", "r2"), result.first().recipeUids)
    }

    @Test
    fun `create rejects blank title`() {
        val result = MenuOps.create(
            existing = emptyList(),
            rawTitle = "   ",
            recipeUids = listOf("r1"),
            now = 10L,
            newId = { "m1" }
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun `create rejects empty recipe list`() {
        val result = MenuOps.create(
            existing = emptyList(),
            rawTitle = "Праздник",
            recipeUids = emptyList(),
            now = 10L,
            newId = { "m1" }
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun `create deduplicates recipe uids`() {
        val result = MenuOps.create(
            existing = emptyList(),
            rawTitle = "Праздник",
            recipeUids = listOf("r1", "r2", "r1"),
            now = 10L,
            newId = { "m1" }
        )
        assertEquals(listOf("r1", "r2"), result.single().recipeUids)
    }

    @Test
    fun `addRecipes appends only new uids in order`() {
        val existing = listOf(menu("m1", "Праздник", "r1"))
        val result = MenuOps.addRecipes(existing, "m1", listOf("r1", "r2", "r3"), now = 20L)
        assertEquals(listOf("r1", "r2", "r3"), result.single().recipeUids)
        assertEquals(20L, result.single().updatedAt)
    }

    @Test
    fun `addRecipes does not touch updatedAt when nothing new`() {
        val existing = listOf(menu("m1", "Праздник", "r1", updatedAt = 5L))
        val result = MenuOps.addRecipes(existing, "m1", listOf("r1"), now = 20L)
        assertEquals(5L, result.single().updatedAt)
    }

    @Test
    fun `addRecipes to missing menu changes nothing`() {
        val existing = listOf(menu("m1", "Праздник", "r1"))
        val result = MenuOps.addRecipes(existing, "m2", listOf("r2"), now = 20L)
        assertEquals(existing, result)
    }

    @Test
    fun `removeRecipe keeps others and deletes empty menu`() {
        val existing = listOf(
            menu("m1", "Праздник", "r1", "r2"),
            menu("m2", "Один", "r3")
        )
        val afterFirst = MenuOps.removeRecipe(existing, "m1", "r1", now = 30L)
        assertEquals(listOf("r2"), afterFirst.first { it.id == "m1" }.recipeUids)
        val afterSecond = MenuOps.removeRecipe(afterFirst, "m1", "r2", now = 31L)
        assertNull(afterSecond.firstOrNull { it.id == "m1" })
        assertEquals(1, afterSecond.size)
    }

    @Test
    fun `removeRecipe ignores unknown recipe`() {
        val existing = listOf(menu("m1", "Праздник", "r1", updatedAt = 5L))
        val result = MenuOps.removeRecipe(existing, "m1", "r9", now = 30L)
        assertEquals(existing, result)
    }

    @Test
    fun `rename rejects blank and trims valid`() {
        val existing = listOf(menu("m1", "Старое", "r1"))
        assertEquals(existing, MenuOps.rename(existing, "m1", "  ", now = 40L))
        val renamed = MenuOps.rename(existing, "m1", "  Новое  ", now = 40L)
        assertEquals("Новое", renamed.single().title)
        assertEquals(40L, renamed.single().updatedAt)
    }

    @Test
    fun `delete removes menu by id`() {
        val existing = listOf(menu("m1", "А", "r1"), menu("m2", "Б", "r2"))
        val result = MenuOps.delete(existing, "m1")
        assertEquals(listOf("m2"), result.map { it.id })
    }

    @Test
    fun `orderedFor keeps menu order and marks missing recipes`() {
        val menu = menu("m1", "Праздник", "r2", "r9", "r1")
        val r1 = Recipe(uid = "r1", title = "Первый", category = "Готовое", servings = 2, coverPath = null)
        val r2 = Recipe(uid = "r2", title = "Второй", category = "Готовое", servings = 2, coverPath = null)
        val ordered = MenuOps.orderedFor(menu, listOf(r1, r2))
        assertEquals(listOf("r2", "r9", "r1"), ordered.map { it.first })
        assertNotNull(ordered[0].second)
        assertNull(ordered[1].second)
        assertNotNull(ordered[2].second)
    }

    @Test
    fun `codec round trip keeps menus`() {
        val menus = listOf(menu("m1", "Новогодний стол", "r1", "r2", updatedAt = 123L))
        val decoded = MenuCodec.decode(MenuCodec.encode(menus))
        assertEquals(menus, decoded)
    }

    @Test
    fun `codec tolerates broken json`() {
        assertTrue(MenuCodec.decode("not json").isEmpty())
        assertTrue(MenuCodec.decode("").isEmpty())
        assertTrue(MenuCodec.decode("[{\"id\":\"\",\"title\":\"x\"}]").isEmpty())
    }
}
