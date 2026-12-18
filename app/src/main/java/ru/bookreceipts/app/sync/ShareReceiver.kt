package ru.bookreceipts.app.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.bookreceipts.app.data.PhotoIndex
import ru.bookreceipts.app.data.RecipeDb

object ShareReceiver {

    data class Summary(
        val total: Int,
        val added: Int,
        val updated: Int,
        val skipped: Int,
        val conflicts: Int
    ) {
        fun describe(): String {
            val parts = mutableListOf<String>()
            parts += "Добавлено: $added"
            parts += "обновлено: $updated"
            if (conflicts > 0) parts += "конфликтных копий: $conflicts"
            if (skipped > 0) parts += "без изменений: $skipped"
            return "Получено рецептов: $total\n" +
                parts.joinToString(", ").replaceFirstChar { it.uppercase() }
        }
    }

    suspend fun receive(
        db: RecipeDb,
        photos: PhotoIndex,
        client: SyncClient,
        onProgress: (String) -> Unit
    ): Summary = withContext(Dispatchers.IO) {
        val entries = client.manifest().values
            .filter { it.deletedAt == null }
            .sortedBy { it.uid }

        var photoCount = 0
        for (entry in entries) {
            val sha = entry.coverSha ?: continue
            if (photos.fileBySha(sha) != null) continue
            val bytes = client.photo(sha) ?: continue
            if (photos.store(sha, bytes) != null) {
                photoCount++
                onProgress("Получено фото: $photoCount")
            }
        }

        var added = 0
        var updated = 0
        var skipped = 0
        var conflicts = 0
        entries.forEachIndexed { index, entry ->
            val (recipe, coverSha) = client.recipe(entry.uid)
            val coverPath = coverSha?.let { photos.nameBySha(it) }
            val action = ShareApplier.apply(
                db = db,
                photos = photos,
                incoming = recipe.copy(coverPath = coverPath),
                incomingCoverSha = coverSha
            )
            when (action) {
                ShareApplyAction.ADDED -> added++
                ShareApplyAction.UPDATED -> updated++
                ShareApplyAction.SKIPPED -> skipped++
                ShareApplyAction.CONFLICT -> conflicts++
            }
            if (index % 3 == 0 || index == entries.lastIndex) {
                onProgress("Получено рецептов: ${index + 1} из ${entries.size}")
            }
        }

        Summary(
            total = entries.size,
            added = added,
            updated = updated,
            skipped = skipped,
            conflicts = conflicts
        )
    }
}
