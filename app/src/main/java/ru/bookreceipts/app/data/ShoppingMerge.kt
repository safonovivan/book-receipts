package ru.bookreceipts.app.data

data class ShoppingMergePlan(
    val inserts: List<ShoppingItem>,
    val updates: List<ShoppingItem>
)

fun planShoppingMerge(
    existing: List<ShoppingItem>,
    additions: List<ShoppingLine>,
    now: Long,
    nextSort: Int,
    newUid: () -> String
): ShoppingMergePlan {
    val working = existing.toMutableList()
    val originalByUid = existing.associateBy { it.uid }
    var sort = nextSort

    additions.forEach { line ->
        val name = line.name.trim()
        if (name.isEmpty()) return@forEach
        val candidate = ShoppingItem(
            name = name,
            qty = line.qty,
            unit = line.unit,
            group = line.group.title,
            checked = false,
            source = line.source,
            note = line.note
        )
        val key = shoppingMatchKey(candidate)
        val index = working.indexOfFirst { shoppingMatchKey(it) == key }
        if (index >= 0) {
            val match = working[index]
            val mergedQty = if (match.qty != null && candidate.qty != null) {
                match.qty + candidate.qty
            } else {
                match.qty
            }
            working[index] = match.copy(
                qty = mergedQty,
                checked = false,
                source = match.source ?: candidate.source,
                note = ShoppingNotes.merge(match.note, candidate.note),
                updatedAt = now
            )
        } else {
            working.add(
                candidate.copy(
                    id = 0L,
                    uid = newUid(),
                    sort = sort++,
                    updatedAt = now,
                    deletedAt = null
                )
            )
        }
    }

    val inserts = working.filter { it.uid !in originalByUid }
    val updates = working.filter { item ->
        val original = originalByUid[item.uid]
        original != null && original != item
    }
    return ShoppingMergePlan(inserts = inserts, updates = updates)
}
