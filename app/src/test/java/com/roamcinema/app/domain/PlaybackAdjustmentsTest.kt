package com.roamcinema.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackAdjustmentsTest {
    @Test
    fun brightnessMovesOneIntegerPercentPerStepAndClamps() {
        assertEquals(1, PlaybackAdjustments.brightnessPercentAfter(0, 0f))
        assertEquals(1, PlaybackAdjustments.brightnessPercentAfter(1, 0f))
        for (percent in 1 until 100) {
            assertEquals(percent + 1, PlaybackAdjustments.brightnessPercentAfter(percent, 0.01f))
        }
        for (percent in 2..100) {
            assertEquals(percent - 1, PlaybackAdjustments.brightnessPercentAfter(percent, -0.01f))
        }
        assertEquals(41, PlaybackAdjustments.brightnessPercentAfter(40, 0.012f))
        assertEquals(52, PlaybackAdjustments.brightnessPercentAfter(40, 0.12f))
        assertEquals(28, PlaybackAdjustments.brightnessPercentAfter(40, -0.12f))
        assertEquals(100, PlaybackAdjustments.brightnessPercentAfter(92, 0.35f))
        assertEquals(1, PlaybackAdjustments.brightnessPercentAfter(10, -0.8f))
        assertEquals(100, PlaybackAdjustments.brightnessPercentAfter(150, 0f))
        assertEquals(1, PlaybackAdjustments.brightnessPercentAfter(-5, 0f))
    }

    @Test
    fun storedBrightnessAndWindowOverrideUseIntegerPercent() {
        assertEquals(52, PlaybackAdjustments.brightnessPercent(0.52f))
        assertEquals(100, PlaybackAdjustments.brightnessPercent(8f))
        assertEquals(1, PlaybackAdjustments.brightnessPercent(-1f))
        assertEquals(0.52f, PlaybackAdjustments.windowBrightness(52), 0.00001f)
        assertEquals(0.01f, PlaybackAdjustments.windowBrightness(0), 0f)
        assertEquals(1f, PlaybackAdjustments.windowBrightness(100), 0f)
        assertEquals(1f, PlaybackAdjustments.windowBrightness(200), 0f)
        for (percent in 1..100) {
            assertEquals(percent, PlaybackAdjustments.brightnessPercent(PlaybackAdjustments.windowBrightness(percent)))
        }
    }

    @Test
    fun volumeMovesEveryOnePercentIncludingFromZeroToFull() {
        for (percent in 0 until 100) {
            assertEquals(percent + 1, PlaybackAdjustments.volumePercentAfter(percent, 0.01f))
        }
        for (percent in 1..100) {
            assertEquals(percent - 1, PlaybackAdjustments.volumePercentAfter(percent, -0.01f))
        }
        // 从零向上滑 20% 行程是连续增长的 20%，不再跳成系统离散档位。
        assertEquals(20, PlaybackAdjustments.volumePercentAfter(0, 0.2f))
        assertEquals(1, PlaybackAdjustments.volumePercentAfter(0, 0.005f))
        assertEquals(70, PlaybackAdjustments.volumePercentAfter(50, 0.2f))
        assertEquals(30, PlaybackAdjustments.volumePercentAfter(50, -0.2f))
        assertEquals(100, PlaybackAdjustments.volumePercentAfter(99, 0.2f))
        assertEquals(0, PlaybackAdjustments.volumePercentAfter(1, -0.2f))
        assertEquals(100, PlaybackAdjustments.volumePercentAfter(1000, 0.2f))
        assertEquals(20, PlaybackAdjustments.volumePercentAfter(-5, 0.2f))
    }

    @Test
    fun playerVolumeIsAnIndependentLinearGain() {
        for (percent in 0..100) {
            assertEquals(percent / 100f, PlaybackAdjustments.playerVolume(percent), 0.000001f)
        }
        assertEquals(0f, PlaybackAdjustments.playerVolume(-3), 0f)
        assertEquals(1f, PlaybackAdjustments.playerVolume(200), 0f)
    }
}
