package ru.bookreceipts.app.sync

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.bookreceipts.app.data.PhotoIndex
import ru.bookreceipts.app.data.RecipeDb

class SyncEngine(
    private val db: RecipeDb,
    private val photos: PhotoIndex,
    private val client: SyncClient,
    private val host: SyncClient.Hello,
    private val onProgress: suspend (String) -> Unit
) {

    data class Summary(
        val pulled: Int,
        val pushed: Int,
        val photosIn: Int,
        val photosOut: Int,
        val conflicts: Int,
        val converged: Boolean,
        val shoppingSupported: Boolean,
        val shoppingPulled: Int,
        val shoppingPushed: Int,
        val shoppingConverged: Boolean
    )

    private data class ShoppingResult(
        val pulled: Int,
        val pushed: Int,
        val converged: Boolean,
        val maxUpdatedAt: Long
    )

    suspend fun run(): Summary = withContext(Dispatchers.IO) {
        val peerId = host.deviceId
        adoptLibrary(host.libraryId)
        val shoppingSupported = host.features.contains(SyncProtocol.FEATURE_SHOPPING)

        var pulled = 0
        var pushed = 0
        var photosIn = 0
        var photosOut = 0
        var conflicts = 0
        var converged = false
        var round = 0
        var lastRemote: Map<String, SyncEntry> = emptyMap()

        while (round < 3) {
            onProgress("Сверяем состояние…")
            val local = db.syncEntries(photos).associateBy { it.uid }
            val remote = client.manifest()
            lastRemote = remote
            Log.d("SyncEngine", "round $round: local=${local.size} remote=${remote.size}")

            val pullList = remote.values.filter { entry ->
                val mine = local[entry.uid]
                mine == null || RecipeMerger.compare(mine, entry) < 0
            }.sortedBy { it.uid }

            val pushList = local.values.filter { entry ->
                val theirs = remote[entry.uid]
                theirs == null || RecipeMerger.compare(entry, theirs) > 0
            }.sortedBy { it.uid }

            if (pullList.isEmpty() && pushList.isEmpty()) {
                converged = true
                break
            }
            if (round >= 2) break

            photosIn += pullPhotos(remote, photosIn)
            photosOut += pushPhotos(local, remote, photosOut)

            val pullResult = pullRecipes(pullList, peerId, pulled)
            pulled += pullResult.first
            conflicts += pullResult.second

            val pushResult = pushRecipes(pushList, pushed)
            pushed += pushResult.first
            conflicts += pushResult.second

            round++
        }

        var shoppingPulled = 0
        var shoppingPushed = 0
        var shoppingConverged = true
        var shoppingMaxUpdatedAt = 0L
        if (shoppingSupported) {
            val shopping = syncShopping()
            shoppingPulled = shopping.pulled
            shoppingPushed = shopping.pushed
            shoppingConverged = shopping.converged
            shoppingMaxUpdatedAt = shopping.maxUpdatedAt
        }

        val now = System.currentTimeMillis()
        val previous = PeerState.get(db, peerId)
        PeerState.set(
            db = db,
            peerId = peerId,
            lastSyncLocal = now,
            syncedUptoPeer = maxOf(
                previous.syncedUptoPeer,
                lastRemote.values.maxOfOrNull { it.updatedAt } ?: 0L
            )
        )
        if (shoppingSupported) {
            val previousShopping = PeerState.getShopping(db, peerId)
            PeerState.setShopping(
                db = db,
                peerId = peerId,
                lastSyncLocal = now,
                syncedUptoPeer = maxOf(
                    previousShopping.syncedUptoPeer,
                    shoppingMaxUpdatedAt
                )
            )
        }
        db.putMeta("last_sync_at", now.toString())

        Summary(
            pulled = pulled,
            pushed = pushed,
            photosIn = photosIn,
            photosOut = photosOut,
            conflicts = conflicts,
            converged = converged,
            shoppingSupported = shoppingSupported,
            shoppingPulled = shoppingPulled,
            shoppingPushed = shoppingPushed,
            shoppingConverged = shoppingConverged
        )
    }

    private suspend fun pullPhotos(remote: Map<String, SyncEntry>, already: Int): Int {
        val covers = remote.values
            .filter { it.deletedAt == null }
            .mapNotNull { it.coverSha }
            .distinct()
        var count = 0
        for (sha in covers) {
            if (photos.fileBySha(sha) != null) continue
            Log.d("SyncEngine", "pull photo $sha")
            val bytes = client.photo(sha) ?: continue
            Log.d("SyncEngine", "photo $sha received ${bytes.size}")
            if (photos.store(sha, bytes) != null) {
                count++
                onProgress("Фото: ${already + count}")
            }
        }
        return count
    }

    private suspend fun pushPhotos(
        local: Map<String, SyncEntry>,
        remote: Map<String, SyncEntry>,
        already: Int
    ): Int {
        val localCovers = local.values
            .filter { it.deletedAt == null }
            .mapNotNull { it.coverSha }
            .toSet()
        val remoteCovers = remote.values
            .filter { it.deletedAt == null }
            .mapNotNull { it.coverSha }
            .toSet()

        var count = 0
        for (sha in localCovers - remoteCovers) {
            val file = photos.fileBySha(sha) ?: continue
            client.putPhoto(sha, file.readBytes())
            count++
            onProgress("Отправлено фото: ${already + count}")
        }
        return count
    }

    private suspend fun pullRecipes(
        entries: List<SyncEntry>,
        peerId: String,
        already: Int
    ): Pair<Int, Int> {
        if (entries.isEmpty()) return 0 to 0
        var applied = 0
        var conflicts = 0
        entries.forEachIndexed { index, entry ->
            val (recipe, coverSha) = client.recipe(entry.uid)
            val coverPath = coverSha?.let { photos.nameBySha(it) }
            val outcome = SyncApplier.apply(
                db = db,
                photos = photos,
                incoming = recipe.copy(coverPath = coverPath),
                incomingCoverSha = coverSha,
                peerDeviceId = peerId
            )
            if (outcome.result == "applied") applied++
            if (outcome.conflictUid != null) conflicts++
            if (index % 5 == 0 || index == entries.lastIndex) {
                onProgress("Получено: ${already + index + 1} из ${already + entries.size}")
            }
        }
        return applied to conflicts
    }

    private suspend fun pushRecipes(entries: List<SyncEntry>, already: Int): Pair<Int, Int> {
        if (entries.isEmpty()) return 0 to 0
        var sent = 0
        var conflicts = 0
        entries.chunked(SyncProtocol.MAX_BATCH).forEach { chunk ->
            val items = chunk.mapNotNull { entry ->
                db.byUid(entry.uid)?.let { recipe -> recipe to photos.sha256(recipe.coverPath) }
            }
            if (items.isEmpty()) return@forEach
            onProgress("Отправлено: ${already + sent} из ${already + entries.size}")
            val results = client.putRecipes(items)
            sent += results.count { it.outcome == "applied" || it.outcome == "duplicate" }
            conflicts += results.count { it.conflictUid != null }
        }
        return sent to conflicts
    }

    private suspend fun syncShopping(): ShoppingResult {
        var pulled = 0
        var pushed = 0
        var converged = false
        var round = 0
        var lastRemote: Map<String, ShoppingEntry> = emptyMap()

        while (round < 3) {
            onProgress("Сверяем список закупки…")
            val local = db.shoppingSyncEntries().associateBy { it.uid }
            val remote = client.shoppingManifest()
            lastRemote = remote
            Log.d("SyncEngine", "shopping round $round: local=${local.size} remote=${remote.size}")

            val pullList = remote.values.filter { entry ->
                val mine = local[entry.uid]
                mine == null || ShoppingMerger.compare(mine, entry) < 0
            }.sortedBy { it.uid }

            val pushList = local.values.filter { entry ->
                val theirs = remote[entry.uid]
                theirs == null || ShoppingMerger.compare(entry, theirs) > 0
            }.sortedBy { it.uid }

            if (pullList.isEmpty() && pushList.isEmpty()) {
                converged = true
                break
            }
            if (round >= 2) break

            pulled += pullShopping(pullList, pulled)
            pushed += pushShopping(pushList, pushed)
            round++
        }

        return ShoppingResult(
            pulled = pulled,
            pushed = pushed,
            converged = converged,
            maxUpdatedAt = lastRemote.values.maxOfOrNull { it.updatedAt } ?: 0L
        )
    }

    private suspend fun pullShopping(entries: List<ShoppingEntry>, already: Int): Int {
        if (entries.isEmpty()) return 0
        var applied = 0
        entries.forEachIndexed { index, entry ->
            val item = client.shoppingItem(entry.uid)
            val outcome = ShoppingApplier.apply(db, item)
            if (outcome.result == "applied") applied++
            if (index % 10 == 0 || index == entries.lastIndex) {
                onProgress("Закупка: получено ${already + index + 1} из ${already + entries.size}")
            }
        }
        return applied
    }

    private suspend fun pushShopping(entries: List<ShoppingEntry>, already: Int): Int {
        if (entries.isEmpty()) return 0
        var sent = 0
        entries.chunked(SyncProtocol.MAX_SHOPPING_BATCH).forEach { chunk ->
            val items = chunk.mapNotNull { entry -> db.shoppingByUid(entry.uid) }
            if (items.isEmpty()) return@forEach
            onProgress("Закупка: отправлено ${already + sent} из ${already + entries.size}")
            val results = client.putShoppingItems(items)
            sent += results.count { it.outcome == "applied" || it.outcome == "duplicate" }
        }
        return sent
    }

    private fun adoptLibrary(remoteLibraryId: String) {
        if (remoteLibraryId.isBlank()) return
        if (db.meta("library_id") != remoteLibraryId) {
            db.putMeta("library_id", remoteLibraryId)
        }
    }
}