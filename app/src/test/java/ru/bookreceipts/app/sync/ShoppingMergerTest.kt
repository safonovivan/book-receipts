package ru.bookreceipts.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingMergerTest {

    private fun entry(
        uid: String = "s1",
        updatedAt: Long = 1000L,
        deletedAt: Long? = null,
        hash: String = "hash-a"
    ) = ShoppingEntry(uid, updatedAt, deletedAt, hash)

    @Test
    fun newerItemWins() {
        assertTrue(ShoppingMerger.compare(entry(updatedAt = 1000L), entry(updatedAt = 2000L)) < 0)
        assertTrue(ShoppingMerger.compare(entry(updatedAt = 2000L), entry(updatedAt = 1000L)) > 0)
    }

    @Test
    fun sameItemIsEqual() {
        val same = entry()
        assertEquals(0, ShoppingMerger.compare(same, same))
    }

    @Test
    fun deletedWinsAtSameTimestamp() {
        val alive = entry(updatedAt = 1000L, hash = "h1")
        val dead = entry(updatedAt = 1000L, deletedAt = 1000L, hash = "h2")
        assertTrue(ShoppingMerger.compare(dead, alive) > 0)
        assertTrue(ShoppingMerger.compare(alive, dead) < 0)
    }

    @Test
    fun newerEditResurrectsDeletedItem() {
        val dead = entry(updatedAt = 1000L, deletedAt = 1000L)
        val edited = entry(updatedAt = 2000L)
        assertTrue(ShoppingMerger.compare(edited, dead) > 0)
    }

    @Test
    fun hashBreaksFullTieDeterministically() {
        val a = entry(updatedAt = 1000L, hash = "aaa")
        val b = entry(updatedAt = 1000L, hash = "bbb")
        assertTrue(ShoppingMerger.compare(a, b) < 0)
        assertTrue(ShoppingMerger.compare(b, a) > 0)
        assertEquals(0, ShoppingMerger.compare(a, a))
    }

    @Test
    fun bothDeletedAndDifferentHashStillConverges() {
        val a = entry(updatedAt = 1000L, deletedAt = 1000L, hash = "aaa")
        val b = entry(updatedAt = 1000L, deletedAt = 1000L, hash = "bbb")
        assertTrue(ShoppingMerger.compare(a, b) < 0)
        assertTrue(ShoppingMerger.compare(b, a) > 0)
    }
}
