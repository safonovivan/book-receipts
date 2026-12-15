package ru.bookreceipts.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal object ImageCache {
    private val maxBytes = (Runtime.getRuntime().maxMemory() / 8)
        .coerceIn(8L * 1024 * 1024, 32L * 1024 * 1024)
        .toInt()

    private val cache = object : LruCache<String, Bitmap>(maxBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }

    fun clear() {
        cache.evictAll()
    }
}

@Composable
internal fun RecipeImage(path: String?, modifier: Modifier, targetWidth: Int) {
    val context = LocalContext.current
    val resolvedPath = remember(path) {
        path?.let {
            if (it.startsWith("/")) it else File(context.filesDir, "photos/$it").absolutePath
        }
    }
    val cacheKey = remember(resolvedPath, targetWidth) {
        resolvedPath?.let { keyFor(it, targetWidth) }
    }
    val initial = remember(cacheKey) {
        cacheKey?.let { ImageCache.get(it) }
    }
    val bitmap by produceState<Bitmap?>(initialValue = initial, cacheKey) {
        if (value == null && cacheKey != null && resolvedPath != null) {
            value = withContext(Dispatchers.IO) {
                ImageCache.get(cacheKey) ?: decodeForDisplay(resolvedPath, targetWidth)?.also {
                    ImageCache.put(cacheKey, it)
                }
            }
        }
    }
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        bitmap?.let { image ->
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
    }
}

private fun keyFor(path: String, targetWidth: Int): String {
    val file = File(path)
    return "$path|$targetWidth|${file.lastModified()}|${file.length()}"
}

private fun decodeForDisplay(path: String, targetWidth: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, targetWidth)
    }
    val decoded = BitmapFactory.decodeFile(path, options) ?: return null
    if (decoded.width <= targetWidth) return decoded

    val scaled = Bitmap.createScaledBitmap(
        decoded,
        targetWidth,
        scaledHeightFor(decoded.width, decoded.height, targetWidth),
        true
    )
    if (scaled !== decoded) decoded.recycle()
    return scaled
}
