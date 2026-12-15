package ru.bookreceipts.app.ui

import kotlin.math.max
import kotlin.math.roundToInt

internal fun sampleSizeFor(width: Int, height: Int, targetWidth: Int): Int {
    val target = targetWidth.coerceAtLeast(1)
    val maxSide = max(width, height)
    if (maxSide <= 0) return 1
    var sample = 1
    while (maxSide / sample > target * 2) {
        sample *= 2
    }
    return sample
}

internal fun scaledHeightFor(width: Int, height: Int, targetWidth: Int): Int {
    if (width <= 0 || height <= 0 || targetWidth <= 0) return 1
    return (height.toLong() * targetWidth / width).toInt().coerceAtLeast(1)
}

internal fun cardImageTarget(screenWidthPx: Int, density: Float): Int {
    val horizontal = (54f * density).roundToInt()
    return ((screenWidthPx - horizontal) / 2).coerceAtLeast(120)
}

internal fun fullImageTarget(screenWidthPx: Int): Int =
    screenWidthPx.coerceIn(160, 1440)
