package com.roamcinema.app.domain

import kotlin.math.roundToLong

/**
 * 沉浸全屏时按手指横拖的物理距离换算播放位置：每 1 厘米对应 30 秒。
 * xDpi 是屏幕物理像素密度，不能用 dp 密度档位代替。
 */
object SeekDrag {
    const val SECONDS_PER_CENTIMETER = 30.0
    private const val CENTIMETERS_PER_INCH = 2.54

    /** 横向位移对应的播放时间变化；向右为正，向左为负。 */
    fun deltaMs(distancePx: Float, xDpi: Float): Long {
        if (!distancePx.isFinite() || !xDpi.isFinite() || xDpi <= 0f) return 0L
        val milliseconds = distancePx.toDouble() / xDpi * CENTIMETERS_PER_INCH *
            SECONDS_PER_CENTIMETER * 1000.0
        if (!milliseconds.isFinite()) return if (milliseconds > 0.0) Long.MAX_VALUE else Long.MIN_VALUE
        return milliseconds.roundToLong()
    }

    /** 从拖动起点累加位移，并在片头、片尾处截住，不越过影片时长。 */
    fun targetMs(startMs: Long, deltaMs: Long, durationMs: Long): Long {
        val duration = durationMs.coerceAtLeast(0L)
        val start = startMs.coerceIn(0L, duration)
        return if (deltaMs >= 0L) {
            start + minOf(deltaMs, duration - start)
        } else {
            (start + deltaMs).coerceAtLeast(0L)
        }
    }
}
