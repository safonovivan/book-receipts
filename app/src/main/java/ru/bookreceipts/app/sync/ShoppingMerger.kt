package ru.bookreceipts.app.sync

object ShoppingMerger {

    fun compare(a: ShoppingEntry, b: ShoppingEntry): Int {
        if (a.updatedAt != b.updatedAt) return a.updatedAt.compareTo(b.updatedAt)
        val aDeleted = if (a.deletedAt != null) 1 else 0
        val bDeleted = if (b.deletedAt != null) 1 else 0
        if (aDeleted != bDeleted) return aDeleted.compareTo(bDeleted)
        return a.hash.compareTo(b.hash)
    }
}
