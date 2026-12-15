package ru.bookreceipts.app.sync

import ru.bookreceipts.app.data.RecipeDb

data class PeerWatermarks(
    val lastSyncLocal: Long,
    val syncedUptoPeer: Long
)

object PeerState {

    fun get(db: RecipeDb, peerId: String): PeerWatermarks = PeerWatermarks(
        lastSyncLocal = db.meta("peer.$peerId.last_sync_local")?.toLongOrNull() ?: 0L,
        syncedUptoPeer = db.meta("peer.$peerId.synced_upto_peer")?.toLongOrNull() ?: 0L
    )

    fun set(db: RecipeDb, peerId: String, lastSyncLocal: Long, syncedUptoPeer: Long) {
        db.putMeta("peer.$peerId.last_sync_local", lastSyncLocal.toString())
        db.putMeta("peer.$peerId.synced_upto_peer", syncedUptoPeer.toString())
    }

    fun getShopping(db: RecipeDb, peerId: String): PeerWatermarks = PeerWatermarks(
        lastSyncLocal = db.meta("peer.$peerId.shopping.last_sync_local")?.toLongOrNull() ?: 0L,
        syncedUptoPeer = db.meta("peer.$peerId.shopping.synced_upto_peer")?.toLongOrNull() ?: 0L
    )

    fun setShopping(db: RecipeDb, peerId: String, lastSyncLocal: Long, syncedUptoPeer: Long) {
        db.putMeta("peer.$peerId.shopping.last_sync_local", lastSyncLocal.toString())
        db.putMeta("peer.$peerId.shopping.synced_upto_peer", syncedUptoPeer.toString())
    }
}