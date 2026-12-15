package ru.bookreceipts.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeMergerTest {

    private fun entry(
        uid: String = "r1",
        updatedAt: Long = 1000L,
        updatedBy: String? = "device-a",
        deletedAt: Long? = null,
        hash: String = "hash-a",
        coverSha: String? = null
    ) = SyncEntry(uid, updatedAt, updatedBy, deletedAt, hash, coverSha)

    @Test
    fun remoteWinsWhenNewer() {
        val decision = RecipeMerger.decide(entry(updatedAt = 1000L), entry(updatedAt = 2000L, hash = "hash-b"))
        assertEquals(RecipeMerger.Winner.REMOTE, decision.winner)
        assertTrue(decision.applyRemote)
        assertFalse(decision.copyLocal)
        assertFalse(decision.copyRemote)
    }

    @Test
    fun localWinsWhenNewer() {
        val decision = RecipeMerger.decide(entry(updatedAt = 3000L), entry(updatedAt = 2000L, hash = "hash-b"))
        assertEquals(RecipeMerger.Winner.LOCAL, decision.winner)
        assertFalse(decision.applyRemote)
    }

    @Test
    fun identicalEntriesProduceNoWork() {
        val same = entry()
        val decision = RecipeMerger.decide(same, same)
        assertEquals(RecipeMerger.Winner.NONE, decision.winner)
        assertFalse(decision.applyRemote)
        assertFalse(decision.copyLocal)
        assertFalse(decision.copyRemote)
    }

    @Test
    fun unknownRemoteRecipeIsApplied() {
        val decision = RecipeMerger.decide(null, entry())
        assertEquals(RecipeMerger.Winner.REMOTE, decision.winner)
        assertTrue(decision.applyRemote)
    }

    @Test
    fun unknownRemoteTombstoneIsIgnored() {
        val decision = RecipeMerger.decide(null, entry(deletedAt = 1000L))
        assertEquals(RecipeMerger.Winner.NONE, decision.winner)
        assertFalse(decision.applyRemote)
    }

    @Test
    fun newerTombstoneRemovesRecipe() {
        val local = entry(updatedAt = 1000L)
        val remote = entry(updatedAt = 3000L, deletedAt = 3000L, hash = "hash-deleted")
        val decision = RecipeMerger.decide(local, remote)
        assertEquals(RecipeMerger.Winner.REMOTE, decision.winner)
        assertTrue(decision.applyRemote)
        assertFalse(decision.copyLocal)
    }

    @Test
    fun olderTombstoneDoesNotRemoveEditedRecipe() {
        val local = entry(updatedAt = 3000L)
        val remote = entry(updatedAt = 2000L, deletedAt = 2000L, hash = "hash-deleted")
        val decision = RecipeMerger.decide(local, remote)
        assertEquals(RecipeMerger.Winner.LOCAL, decision.winner)
        assertFalse(decision.applyRemote)
        assertFalse(decision.copyRemote)
    }

    @Test
    fun conflictCopyKeptWhenBothEdited() {
        val local = entry(updatedAt = 1000L, hash = "hash-a")
        val remote = entry(updatedAt = 2000L, hash = "hash-b")
        val decision = RecipeMerger.decide(local, remote, bothEdited = true)
        assertEquals(RecipeMerger.Winner.REMOTE, decision.winner)
        assertTrue(decision.applyRemote)
        assertTrue(decision.copyLocal)
    }

    @Test
    fun noConflictCopyWhenPeerIsOnlyStale() {
        val local = entry(updatedAt = 1000L, hash = "hash-a")
        val remote = entry(updatedAt = 2000L, hash = "hash-b")
        val decision = RecipeMerger.decide(local, remote, bothEdited = false)
        assertEquals(RecipeMerger.Winner.REMOTE, decision.winner)
        assertFalse(decision.copyLocal)
    }

    @Test
    fun conflictCopySkippedWhenLocalIsDeleted() {
        val local = entry(updatedAt = 1000L, deletedAt = 1000L, hash = "hash-a")
        val remote = entry(updatedAt = 2000L, hash = "hash-b")
        val decision = RecipeMerger.decide(local, remote, bothEdited = true)
        assertEquals(RecipeMerger.Winner.REMOTE, decision.winner)
        assertFalse(decision.copyLocal)
    }

    @Test
    fun sameContentNewerTimestampIsNotAConflict() {
        val local = entry(updatedAt = 1000L, hash = "hash-a")
        val remote = entry(updatedAt = 2000L, hash = "hash-a")
        val decision = RecipeMerger.decide(local, remote, bothEdited = true)
        assertEquals(RecipeMerger.Winner.REMOTE, decision.winner)
        assertFalse(decision.copyLocal)
    }

    @Test
    fun tieBreaksByDeviceId() {
        val a = entry(updatedAt = 1000L, updatedBy = "aaa", hash = "h1")
        val b = entry(updatedAt = 1000L, updatedBy = "bbb", hash = "h2")
        assertTrue(RecipeMerger.compare(a, b) < 0)
        assertTrue(RecipeMerger.compare(b, a) > 0)
    }

    @Test
    fun deletedWinsAtSameTimestamp() {
        val alive = entry(updatedAt = 1000L, updatedBy = "dev", hash = "h1")
        val dead = entry(updatedAt = 1000L, updatedBy = "dev", hash = "h2", deletedAt = 1000L)
        assertTrue(RecipeMerger.compare(dead, alive) > 0)
    }

    @Test
    fun finalTieBreakIsDeterministic() {
        val a = entry(updatedAt = 1000L, updatedBy = "dev", hash = "aaa")
        val b = entry(updatedAt = 1000L, updatedBy = "dev", hash = "bbb")
        assertTrue(RecipeMerger.compare(a, b) < 0)
        assertTrue(RecipeMerger.compare(b, a) > 0)
        assertEquals(0, RecipeMerger.compare(a, a))
    }
}