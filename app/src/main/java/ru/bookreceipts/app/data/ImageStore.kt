package ru.bookreceipts.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.annotation.DrawableRes
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

class ImageStore(private val context: Context) {

    val directory: File = File(context.filesDir, "photos").apply { mkdirs() }

    private val dir: File get() = directory

    fun importSample(@DrawableRes resId: Int, name: String): String? {
        val target = File(dir, "$name.jpg")
        if (target.exists()) return target.name
        return try {
            val bitmap = BitmapFactory.decodeResource(context.resources, resId) ?: return null
            save(bitmap, target)
        } catch (t: Throwable) {
            Log.e("ImageStore", "sample import failed", t)
            null
        }
    }

    fun importUri(uri: Uri): String? {
        return importSource(ImageDecoder.createSource(context.contentResolver, uri))
    }

    fun importFile(file: File): String? {
        return importSource(ImageDecoder.createSource(file))
    }

    private fun importSource(source: ImageDecoder.Source): String? {
        return try {
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val side = max(info.size.width, info.size.height)
                if (side > 2048) {
                    val scale = 2048f / side
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1)
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val target = File(dir, "photo_${System.currentTimeMillis()}.jpg")
            save(bitmap, target)
        } catch (t: Throwable) {
            Log.e("ImageStore", "image import failed", t)
            null
        }
    }

    fun photoFiles(): List<File> = dir.listFiles()?.filter { it.isFile } ?: emptyList()

    private fun save(bitmap: Bitmap, target: File): String {
        val side = max(bitmap.width, bitmap.height)
        val scaled = if (side > 2048) {
            val scale = 2048f / side
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        FileOutputStream(target).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        return target.name
    }
}
