package ru.bookreceipts.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.bookreceipts.app.data.ShoppingItem

class ShoppingProtocolTest {

    private fun item(
        uid: String = "s1",
        name: String = "Помидоры",
        qty: Double? = 400.0,
        unit: String? = "г",
        group: String = "Овощи и фрукты",
        checked: Boolean = true,
        source: String? = "Салат",
        note: String? = "спелые",
        sort: Int = 3,
        updatedAt: Long = 123L,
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
    fun fullItemRoundTrips() {
        val original = item()
        val parsed = SyncProtocol.shoppingItemFromJson(SyncProtocol.shoppingItemJson(original))
        assertEquals(original, parsed)
    }

    @Test
    fun nullFieldsRoundTrip() {
        val original = item(qty = null, unit = "по вкусу", source = null, note = null)
        val parsed = SyncProtocol.shoppingItemFromJson(SyncProtocol.shoppingItemJson(original))
        assertEquals(original, parsed)
    }

    @Test
    fun tombstoneRoundTrips() {
        val original = item(updatedAt = 10L, deletedAt = 20L)
        val parsed = SyncProtocol.shoppingItemFromJson(SyncProtocol.shoppingItemJson(original))
        assertEquals(20L, parsed.deletedAt)
        assertEquals(10L, parsed.updatedAt)
    }

    @Test
    fun jsonCarriesContentHash() {
        val original = item()
        val json = SyncProtocol.shoppingItemJson(original)
        assertEquals(ContentHash.of(original), json.getString("hash"))
    }

    @Test
    fun blankTextIsParsedAsNull() {
        val original = item(unit = null, source = null, note = null)
        val json = SyncProtocol.shoppingItemJson(original)
        json.put("unit", "")
        json.put("source", "  ")
        json.put("note", "")
        val parsed = SyncProtocol.shoppingItemFromJson(json)
        assertNull(parsed.unit)
        assertNull(parsed.source)
        assertNull(parsed.note)
        assertEquals(ContentHash.of(original), ContentHash.of(parsed))
    }

    @Test
    fun manifestRoundTrips() {
        val entries = listOf(
            ShoppingEntry(uid = "b", updatedAt = 2L, deletedAt = null, hash = "hash-b"),
            ShoppingEntry(uid = "a", updatedAt = 1L, deletedAt = 5L, hash = "hash-a")
        )
        val json = SyncProtocol.shoppingManifestJson(entries, nextCursor = "10", total = 25)

        assertEquals(25, json.getInt("total"))
        assertEquals("10", json.getString("nextCursor"))
        assertEquals(entries, SyncProtocol.shoppingEntriesFromManifest(json))
    }

    @Test
    fun manifestWithoutNextPage() {
        val json = SyncProtocol.shoppingManifestJson(emptyList(), nextCursor = null, total = 0)
        assertEquals(true, json.isNull("nextCursor"))
        assertEquals(emptyList<ShoppingEntry>(), SyncProtocol.shoppingEntriesFromManifest(json))
    }
}
