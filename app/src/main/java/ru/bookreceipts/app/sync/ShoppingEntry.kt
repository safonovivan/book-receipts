package ru.bookreceipts.app.sync

data class ShoppingEntry(
    val uid: String,
    val updatedAt: Long,
    val deletedAt: Long?,
    val hash: String
)
