package ru.bookreceipts.app.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareApplierTest {

    private val local = ShareApplier.LocalState(deleted = false, updatedAt = 2000L, hash = "local-hash")

    @Test
    fun newRecipeIsAdded() {
        assertEquals(
            ShareApplyAction.ADDED,
            ShareApplier.decide(null, incomingUpdatedAt = 1000L, incomingHash = "incoming")
        )
    }

    @Test
    fun sameContentIsSkipped() {
        assertEquals(
            ShareApplyAction.SKIPPED,
            ShareApplier.decide(local, incomingUpdatedAt = 3000L, incomingHash = "local-hash")
        )
    }

    @Test
    fun newerIncomingUpdates() {
        assertEquals(
            ShareApplyAction.UPDATED,
            ShareApplier.decide(local, incomingUpdatedAt = 3000L, incomingHash = "incoming")
        )
    }

    @Test
    fun olderIncomingBecomesConflictCopy() {
        assertEquals(
            ShareApplyAction.CONFLICT,
            ShareApplier.decide(local, incomingUpdatedAt = 1000L, incomingHash = "incoming")
        )
    }

    @Test
    fun sameTimeDifferentContentBecomesConflictCopy() {
        assertEquals(
            ShareApplyAction.CONFLICT,
            ShareApplier.decide(local, incomingUpdatedAt = 2000L, incomingHash = "incoming")
        )
    }

    @Test
    fun deletedLocalRecipeKeepsTombstoneAndIncomingBecomesConflictCopy() {
        val deleted = local.copy(deleted = true)
        assertEquals(
            ShareApplyAction.CONFLICT,
            ShareApplier.decide(deleted, incomingUpdatedAt = 3000L, incomingHash = "incoming")
        )
        assertEquals(
            ShareApplyAction.CONFLICT,
            ShareApplier.decide(deleted, incomingUpdatedAt = 3000L, incomingHash = "local-hash")
        )
    }
}
