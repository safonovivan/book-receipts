package ru.bookreceipts.app.sync

object RecipeMerger {

    enum class Winner { NONE, LOCAL, REMOTE }

    data class Decision(
        val winner: Winner,
        val applyRemote: Boolean,
        val copyLocal: Boolean,
        val copyRemote: Boolean
    )

    fun compare(a: SyncEntry, b: SyncEntry): Int {
        if (a.updatedAt != b.updatedAt) return a.updatedAt.compareTo(b.updatedAt)
        val aDeleted = if (a.deletedAt != null) 1 else 0
        val bDeleted = if (b.deletedAt != null) 1 else 0
        if (aDeleted != bDeleted) return aDeleted.compareTo(bDeleted)
        val byDevice = (a.updatedBy ?: "").compareTo(b.updatedBy ?: "")
        if (byDevice != 0) return byDevice
        return a.hash.compareTo(b.hash)
    }

    fun decide(local: SyncEntry?, remote: SyncEntry, bothEdited: Boolean = false): Decision {
        if (local == null) {
            return if (remote.deletedAt != null) {
                Decision(Winner.NONE, applyRemote = false, copyLocal = false, copyRemote = false)
            } else {
                Decision(Winner.REMOTE, applyRemote = true, copyLocal = false, copyRemote = false)
            }
        }

        val cmp = compare(local, remote)
        if (cmp == 0) {
            return Decision(Winner.NONE, applyRemote = false, copyLocal = false, copyRemote = false)
        }

        return if (cmp < 0) {
            val copyLocal = bothEdited && remote.deletedAt == null && local.deletedAt == null &&
                local.hash != remote.hash
            Decision(
                winner = Winner.REMOTE,
                applyRemote = true,
                copyLocal = copyLocal,
                copyRemote = false
            )
        } else {
            val copyRemote = bothEdited && remote.deletedAt == null && local.deletedAt == null &&
                local.hash != remote.hash
            Decision(
                winner = Winner.LOCAL,
                applyRemote = false,
                copyLocal = false,
                copyRemote = copyRemote
            )
        }
    }
}