package com.roamcinema.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SeekDragTest {
    @Test
    fun oneCentimeterOnThePhysicalDisplayAlwaysMovesThirtySeconds() {
        for (xDpi in listOf(384f, 390f, 420f, 480f, 525f, 560f)) {
            val oneCentimeterInPixels = xDpi / 2.54f
            assertEquals("xDPI=$xDpi", 30_000L, SeekDrag.deltaMs(oneCentimeterInPixels, xDpi))
        }
    }

    @Test
    fun dragDistanceMapsLinearlyInBothDirections() {
        val pixelsPerCentimeter = 420f / 2.54f
        assertEquals(15_000L, SeekDrag.deltaMs(pixelsPerCentimeter * 0.5f, 420f))
        assertEquals(30_000L, SeekDrag.deltaMs(pixelsPerCentimeter, 420f))
        assertEquals(60_000L, SeekDrag.deltaMs(pixelsPerCentimeter * 2f, 420f))
        assertEquals(-30_000L, SeekDrag.deltaMs(-pixelsPerCentimeter, 420f))
        assertEquals(76_200L, SeekDrag.deltaMs(420f, 420f))
        assertEquals(0L, SeekDrag.deltaMs(0f, 420f))
    }

    @Test
    fun missingPhysicalDensityOrInvalidDistanceDoesNotMove() {
        assertEquals(0L, SeekDrag.deltaMs(100f, 0f))
        assertEquals(0L, SeekDrag.deltaMs(100f, -420f))
        assertEquals(0L, SeekDrag.deltaMs(100f, Float.NaN))
        assertEquals(0L, SeekDrag.deltaMs(100f, Float.POSITIVE_INFINITY))
        assertEquals(0L, SeekDrag.deltaMs(Float.NaN, 420f))
        assertEquals(0L, SeekDrag.deltaMs(Float.NEGATIVE_INFINITY, 420f))
    }

    @Test
    fun targetIsMeasuredFromDragStartAndClampedAtFilmEdges() {
        assertEquals(50_000L, SeekDrag.targetMs(20_000L, 30_000L, 100_000L))
        assertEquals(100_000L, SeekDrag.targetMs(90_000L, 30_000L, 100_000L))
        assertEquals(0L, SeekDrag.targetMs(10_000L, -30_000L, 100_000L))
        assertEquals(0L, SeekDrag.targetMs(0L, 30_000L, 0L))
        assertEquals(70_000L, SeekDrag.targetMs(120_000L, -30_000L, 100_000L))
        assertEquals(100_000L, SeekDrag.targetMs(50_000L, Long.MAX_VALUE, 100_000L))
        assertEquals(0L, SeekDrag.targetMs(50_000L, Long.MIN_VALUE, 100_000L))
    }
}
