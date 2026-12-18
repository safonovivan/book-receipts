package ru.bookreceipts.app.sync

sealed interface ScannedInvite {
    data class Sync(val invite: SyncInvite) : ScannedInvite
    data class Share(val invite: ShareInvite) : ScannedInvite

    companion object {
        fun parse(raw: String): ScannedInvite? {
            SyncInvite.parse(raw)?.let { return Sync(it) }
            ShareInvite.parse(raw)?.let { return Share(it) }
            return null
        }
    }
}
