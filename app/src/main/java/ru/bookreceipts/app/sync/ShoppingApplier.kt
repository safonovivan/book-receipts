package ru.bookreceipts.app.sync

import ru.bookreceipts.app.data.RecipeDb
import ru.bookreceipts.app.data.ShoppingItem

object ShoppingEntries {

    fun of(item: ShoppingItem): ShoppingEntry = ShoppingEntry(
        uid = item.uid,
        updatedAt = item.updatedAt,
        deletedAt = item.deletedAt,
        hash = ContentHash.of(item)
    )
}

object ShoppingApplier {

    data class Outcome(
        val result: String
    )

    fun apply(db: RecipeDb, incoming: ShoppingItem): Outcome {
        require(incoming.uid.isNotBlank()) { "uid is required" }
        val local = db.shoppingByUid(incoming.uid)

        if (local == null) {
            db.upsertShoppingByUid(incoming)
            return Outcome("applied")
        }

        val comparison = ShoppingMerger.compare(
            ShoppingEntries.of(local),
            ShoppingEntries.of(incoming)
        )
        return when {
            comparison == 0 -> Outcome("duplicate")
            comparison < 0 -> {
                db.upsertShoppingByUid(incoming)
                Outcome("applied")
            }
            else -> Outcome("stale")
        }
    }
}
