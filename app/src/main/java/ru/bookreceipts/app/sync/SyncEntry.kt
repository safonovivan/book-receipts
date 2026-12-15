package ru.bookreceipts.app.sync

data class SyncEntry(
    val uid: String,
    val updatedAt: Long,
    val updatedBy: String?,
    val deletedAt: Long?,
    val hash: String,
    val coverSha: String?
)