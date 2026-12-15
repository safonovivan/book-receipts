package ru.bookreceipts.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupTest {

    @Test
    fun `fingerprint is stable and ignores photo order`() {
        val first = backupFingerprint(
            recipeStamp = 10,
            shoppingStamp = 20,
            recipes = 3,
            shopping = 4,
            photos = listOf("a.jpg:100", "b.jpg:200")
        )
        val second = backupFingerprint(
            recipeStamp = 10,
            shoppingStamp = 20,
            recipes = 3,
            shopping = 4,
            photos = listOf("b.jpg:200", "a.jpg:100")
        )

        assertEquals(first, second)
        assertTrue(first.matches(Regex("[0-9a-f]{64}")))
    }

    @Test
    fun `fingerprint changes with every input`() {
        val base = backupFingerprint(10, 20, 3, 4, listOf("a.jpg:100"))

        assertNotEquals(base, backupFingerprint(11, 20, 3, 4, listOf("a.jpg:100")))
        assertNotEquals(base, backupFingerprint(10, 21, 3, 4, listOf("a.jpg:100")))
        assertNotEquals(base, backupFingerprint(10, 20, 4, 4, listOf("a.jpg:100")))
        assertNotEquals(base, backupFingerprint(10, 20, 3, 5, listOf("a.jpg:100")))
        assertNotEquals(base, backupFingerprint(10, 20, 3, 4, listOf("a.jpg:101")))
        assertNotEquals(base, backupFingerprint(10, 20, 3, 4, emptyList()))
    }

    @Test
    fun `unique name adds suffix on collision`() {
        val first = uniqueBackupName(emptySet(), 1_700_000_000_000, "sync")
        val second = uniqueBackupName(setOf(first), 1_700_000_000_000, "sync")

        assertTrue(first.startsWith("auto-"))
        assertTrue(first.endsWith("-sync.zip"))
        assertEquals(first.removeSuffix(".zip") + "-1.zip", second)
    }

    @Test
    fun `retention keeps newest five`() {
        val files = (1..7).map { BackupFile("f$it.zip", 10, it.toLong()) }

        val deleted = filesToDelete(files, keep = 5, maxBytes = 1_000)

        assertEquals(setOf("f1.zip", "f2.zip"), deleted.map { it.name }.toSet())
    }

    @Test
    fun `size cap drops older copies`() {
        val files = listOf(
            BackupFile("new.zip", 60, 3),
            BackupFile("old.zip", 60, 1),
            BackupFile("mid.zip", 60, 2)
        )

        val deleted = filesToDelete(files, keep = 5, maxBytes = 150)

        assertEquals(listOf("old.zip"), deleted.map { it.name })
    }

    @Test
    fun `newest copy is kept even over size cap`() {
        val files = listOf(
            BackupFile("new.zip", 300, 2),
            BackupFile("old.zip", 10, 1)
        )

        val deleted = filesToDelete(files, keep = 5, maxBytes = 200)

        assertEquals(listOf("old.zip"), deleted.map { it.name })
    }

    @Test
    fun `small set deletes nothing`() {
        val files = listOf(
            BackupFile("new.zip", 10, 2),
            BackupFile("old.zip", 10, 1)
        )

        assertTrue(filesToDelete(files, keep = 5, maxBytes = 1_000).isEmpty())
    }

    @Test
    fun `at least the newest copy survives`() {
        val files = listOf(
            BackupFile("new.zip", 10, 2),
            BackupFile("old.zip", 10, 1)
        )

        val deleted = filesToDelete(files, keep = 0, maxBytes = 1_000)

        assertEquals(listOf("old.zip"), deleted.map { it.name })
    }
}
