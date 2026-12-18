package ru.bookreceipts.app.sync

import ru.bookreceipts.app.data.PhotoIndex
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.RecipeDb

enum class ShareApplyAction {
    ADDED,
    UPDATED,
    SKIPPED,
    CONFLICT
}

object ShareApplier {

    data class LocalState(
        val deleted: Boolean,
        val updatedAt: Long,
        val hash: String
    )

    fun decide(
        local: LocalState?,
        incomingUpdatedAt: Long,
        incomingHash: String
    ): ShareApplyAction = when {
        local == null -> ShareApplyAction.ADDED
        local.deleted -> ShareApplyAction.CONFLICT
        local.hash == incomingHash -> ShareApplyAction.SKIPPED
        incomingUpdatedAt > local.updatedAt -> ShareApplyAction.UPDATED
        else -> ShareApplyAction.CONFLICT
    }

    fun apply(
        db: RecipeDb,
        photos: PhotoIndex,
        incoming: Recipe,
        incomingCoverSha: String?
    ): ShareApplyAction {
        if (incoming.deletedAt != null) return ShareApplyAction.SKIPPED
        val local = db.byUid(incoming.uid)
        val localState = local?.let {
            LocalState(
                deleted = it.deletedAt != null,
                updatedAt = it.updatedAt,
                hash = ContentHash.of(it, photos.sha256(it.coverPath))
            )
        }
        val incomingHash = ContentHash.of(incoming, incomingCoverSha)
        val action = decide(localState, incoming.updatedAt, incomingHash)
        when (action) {
            ShareApplyAction.ADDED,
            ShareApplyAction.UPDATED -> db.upsertByUid(incoming)
            ShareApplyAction.CONFLICT -> db.saveConflictCopy(incoming)
            ShareApplyAction.SKIPPED -> Unit
        }
        return action
    }
}
