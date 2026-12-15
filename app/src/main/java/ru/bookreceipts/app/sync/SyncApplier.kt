package ru.bookreceipts.app.sync

import ru.bookreceipts.app.data.PhotoIndex
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeDb

object SyncEntries {

    fun of(recipe: Recipe, photos: PhotoIndex): SyncEntry {
        val coverSha = photos.sha256(recipe.coverPath)
        return of(recipe, coverSha)
    }

    fun of(recipe: Recipe, coverSha: String?): SyncEntry = SyncEntry(
        uid = recipe.uid,
        updatedAt = recipe.updatedAt,
        updatedBy = recipe.updatedBy,
        deletedAt = recipe.deletedAt,
        hash = ContentHash.of(recipe, coverSha),
        coverSha = coverSha
    )
}

object SyncApplier {

    data class Outcome(
        val result: String,
        val conflictUid: String?
    )

    fun apply(
        db: RecipeDb,
        photos: PhotoIndex,
        incoming: Recipe,
        incomingCoverSha: String?,
        peerDeviceId: String
    ): Outcome {
        val remoteEntry = SyncEntries.of(incoming, incomingCoverSha)
        val local = db.byUid(incoming.uid)

        if (local == null) {
            db.upsertByUid(incoming)
            return Outcome("applied", null)
        }

        val localEntry = SyncEntries.of(local, photos)
        if (RecipeMerger.compare(localEntry, remoteEntry) == 0) {
            return Outcome("duplicate", null)
        }

        val marks = PeerState.get(db, peerDeviceId)
        val bothEdited = localEntry.updatedAt > marks.lastSyncLocal &&
            remoteEntry.updatedAt > marks.syncedUptoPeer

        val decision = RecipeMerger.decide(localEntry, remoteEntry, bothEdited)
        if (decision.applyRemote) {
            var copyUid: String? = null
            if (decision.copyLocal) {
                val copyId = db.saveConflictCopy(local)
                copyUid = db.byId(copyId)?.uid
            }
            db.upsertByUid(incoming)
            return Outcome("applied", copyUid)
        }

        if (decision.copyRemote) {
            val copyId = db.saveConflictCopy(incoming)
            return Outcome("stale", db.byId(copyId)?.uid)
        }

        return Outcome("stale", null)
    }
}