package ru.bookreceipts.app.sync

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.ChecksumException
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.FormatException
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import java.nio.ByteBuffer

object QrCodec {

    fun encode(text: String, size: Int = 512): BitMatrix = QRCodeWriter().encode(
        text,
        BarcodeFormat.QR_CODE,
        size,
        size,
        mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
    )

    fun newReader(): MultiFormatReader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
    }

    fun toSource(data: ByteArray, width: Int, height: Int): PlanarYUVLuminanceSource =
        PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)

    fun copyPlane(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int
    ): ByteArray {
        val data = ByteArray(width * height)
        if (width <= 0 || height <= 0) return data
        val row = ByteArray(rowStride.coerceAtLeast(width * pixelStride))
        buffer.rewind()
        for (y in 0 until height) {
            val remaining = buffer.remaining()
            if (remaining <= 0) break
            val toRead = minOf(rowStride, remaining, row.size)
            buffer.get(row, 0, toRead)
            for (x in 0 until width) {
                val index = x * pixelStride
                data[y * width + x] = if (index < toRead) row[index] else 0
            }
        }
        return data
    }

    fun decode(reader: MultiFormatReader, data: ByteArray, width: Int, height: Int): String? {
        return try {
            val bitmap = BinaryBitmap(HybridBinarizer(toSource(data, width, height)))
            reader.decodeWithState(bitmap).text
        } catch (e: NotFoundException) {
            null
        } catch (e: ChecksumException) {
            null
        } catch (e: FormatException) {
            null
        } finally {
            reader.reset()
        }
    }
}