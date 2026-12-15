package ru.bookreceipts.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageSizingTest {

    @Test
    fun landscapePhotoIsSampledToTwiceTarget() {
        assertEquals(4, sampleSizeFor(4000, 3000, 500))
    }

    @Test
    fun portraitPhotoIsSampledByLongSide() {
        assertEquals(2, sampleSizeFor(3000, 4000, 1200))
    }

    @Test
    fun smallPhotoIsNotSampled() {
        assertEquals(1, sampleSizeFor(800, 600, 1200))
    }

    @Test
    fun extremePortraitUsesLongSide() {
        assertEquals(2, sampleSizeFor(1000, 4000, 1200))
    }

    @Test
    fun photoSmallerThanTargetIsNotUpscaled() {
        assertEquals(1, sampleSizeFor(800, 600, 5000))
    }

    @Test
    fun scaledHeightKeepsAspectRatio() {
        assertEquals(1600, scaledHeightFor(1500, 2000, 1200))
        assertEquals(250, scaledHeightFor(1000, 500, 500))
    }

    @Test
    fun cardTargetMatchesTwoColumnGrid() {
        assertEquals(465, cardImageTarget(1080, 2.75f))
        assertEquals(133, cardImageTarget(320, 1f))
    }

    @Test
    fun cardTargetHasMinimum() {
        assertEquals(120, cardImageTarget(200, 2f))
    }

    @Test
    fun fullTargetIsScreenWidthWithCap() {
        assertEquals(1080, fullImageTarget(1080))
        assertEquals(1440, fullImageTarget(2400))
        assertEquals(320, fullImageTarget(320))
        assertEquals(160, fullImageTarget(80))
    }
}
