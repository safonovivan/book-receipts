package ru.bookreceipts.app.sync

import com.google.zxing.common.BitMatrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QrCodecTest {

    private val invite = SyncInvite(
        host = "192.168.1.42",
        port = 51234,
        token = "0123456789abcdef0123456789abcdef",
        libraryId = "e9412f3f-5820-40ad-adba-a216e4571461"
    )

    private fun toLuminance(matrix: BitMatrix): Triple<ByteArray, Int, Int> {
        val width = matrix.width
        val height = matrix.height
        val data = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                data[y * width + x] = if (matrix.get(x, y)) 0 else 255.toByte()
            }
        }
        return Triple(data, width, height)
    }

    @Test
    fun inviteRoundTrip() {
        val parsed = SyncInvite.parse(invite.toUri())
        assertNotNull(parsed)
        assertEquals(invite, parsed)
    }

    @Test
    fun rejectsForeignScheme() {
        assertNull(SyncInvite.parse("https://example.com/sync?host=1.1.1.1&port=1&token=${"a".repeat(32)}"))
    }

    @Test
    fun rejectsShortToken() {
        val bad = invite.copy(token = "abc").toUri()
        assertNull(SyncInvite.parse(bad))
    }

    @Test
    fun rejectsBadPort() {
        val bad = invite.toUri().replace("port=51234", "port=70000")
        assertNull(SyncInvite.parse(bad))
    }

    @Test
    fun rejectsWrongVersion() {
        val bad = invite.toUri().replace("v=1", "v=2")
        assertNull(SyncInvite.parse(bad))
    }

    @Test
    fun qrSurvivesEncodeDecode() {
        val text = invite.toUri()
        val matrix = QrCodec.encode(text, 240)
        val (data, width, height) = toLuminance(matrix)
        val decoded = QrCodec.decode(QrCodec.newReader(), data, width, height)
        assertEquals(text, decoded)
    }

    @Test
    fun decodedQrParsesIntoInvite() {
        val matrix = QrCodec.encode(invite.toUri(), 240)
        val (data, width, height) = toLuminance(matrix)
        val decoded = QrCodec.decode(QrCodec.newReader(), data, width, height)
        assertNotNull(decoded)
        assertEquals(invite, SyncInvite.parse(decoded!!))
    }

    @Test
    fun blankPlaneGivesNothing() {
        val data = ByteArray(240 * 240) { 255.toByte() }
        assertNull(QrCodec.decode(QrCodec.newReader(), data, 240, 240))
    }

    @Test
    fun decodesFromPaddedCameraPlane() {
        val text = invite.toUri()
        val matrix = QrCodec.encode(text, 240)
        val width = matrix.width
        val height = matrix.height
        val padding = 24
        val rowStride = width + padding

        val buffer = java.nio.ByteBuffer.allocate(rowStride * height)
        for (y in 0 until height) {
            for (x in 0 until rowStride) {
                val black = x < width && matrix.get(x, y)
                buffer.put((if (black) 0 else 255).toByte())
            }
        }
        buffer.rewind()

        val data = QrCodec.copyPlane(buffer, width, height, rowStride, 1)
        assertEquals(width * height, data.size)
        assertEquals(text, QrCodec.decode(QrCodec.newReader(), data, width, height))
    }

    @Test
    fun planeCopyWithPixelStride() {
        val width = 4
        val height = 2
        val pixelStride = 2
        val rowStride = width * pixelStride
        val buffer = java.nio.ByteBuffer.allocate(rowStride * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                buffer.put((x + y * 10).toByte())
                buffer.put(0)
            }
        }
        buffer.rewind()

        val data = QrCodec.copyPlane(buffer, width, height, rowStride, pixelStride)
        assertEquals(listOf<Byte>(0, 1, 2, 3, 10, 11, 12, 13), data.toList())
    }
}