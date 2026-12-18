package ru.bookreceipts.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ShareInviteTest {

    private val invite = ShareInvite(
        host = "192.168.1.42",
        port = 51234,
        token = "0123456789abcdef0123456789abcdef",
        libraryId = "lib-1"
    )

    @Test
    fun roundTrip() {
        val parsed = ShareInvite.parse(invite.toUri())
        assertNotNull(parsed)
        assertEquals(invite, parsed)
    }

    @Test
    fun shareInviteIsNotSyncInvite() {
        assertNull(SyncInvite.parse(invite.toUri()))
    }

    @Test
    fun syncInviteIsNotShareInvite() {
        val sync = SyncInvite("192.168.1.42", 51234, "0123456789abcdef0123456789abcdef", "lib-1")
        assertNull(ShareInvite.parse(sync.toUri()))
        assertNotNull(ScannedInvite.parse(sync.toUri()) as? ScannedInvite.Sync)
        assertNotNull(ScannedInvite.parse(invite.toUri()) as? ScannedInvite.Share)
    }

    @Test
    fun rejectsBadValues() {
        val bad = "bookreceipts://share?v=1&host=192.168.1.42&port=70000&token=${"a".repeat(32)}"
        assertNull(ShareInvite.parse(bad))
        val badToken = "bookreceipts://share?v=1&host=192.168.1.42&port=51234&token=abc"
        assertNull(ShareInvite.parse(badToken))
        val wrongVersion = "bookreceipts://share?v=2&host=192.168.1.42&port=51234&token=${"a".repeat(32)}"
        assertNull(ShareInvite.parse(wrongVersion))
        assertNull(ShareInvite.parse("https://example.com/share?host=1.1.1.1&port=1&token=${"a".repeat(32)}"))
        assertNull(ShareInvite.parse("bookreceipts://sync?v=1&host=1.1.1.1&port=1&token=${"a".repeat(32)}"))
    }
}
