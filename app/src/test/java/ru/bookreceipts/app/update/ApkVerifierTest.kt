package ru.bookreceipts.app.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkVerifierTest {

    private val first = byteArrayOf(1, 2, 3)
    private val second = byteArrayOf(4, 5, 6)

    @Test
    fun `same single certificate matches`() {
        assertTrue(signaturesMatch(listOf(first), listOf(first.copyOf())))
    }

    @Test
    fun `different certificate does not match`() {
        assertFalse(signaturesMatch(listOf(first), listOf(second)))
    }

    @Test
    fun `empty lists never match`() {
        assertFalse(signaturesMatch(emptyList(), listOf(first)))
        assertFalse(signaturesMatch(listOf(first), emptyList()))
    }

    @Test
    fun `different signer count does not match`() {
        assertFalse(signaturesMatch(listOf(first, second), listOf(first)))
    }

    @Test
    fun `same signer set in different order matches`() {
        assertTrue(signaturesMatch(listOf(first, second), listOf(second, first)))
    }
}
