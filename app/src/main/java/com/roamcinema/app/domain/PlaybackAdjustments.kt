package com.roamcinema.app.domain

import kotlin.math.roundToInt

enum class AdjustmentKind { BRIGHTNESS, VOLUME }

/**
 * 手势数值计算只在领域层做，系统调用留在 ViewModel；向上滑动为正方向。
 * 亮度和音量都以 1% 为一档：满屏高度对应 100 个百分点，音量是播放器自己的增益，不是系统音量。
 */
object PlaybackAdjustments {
    const val MIN_BRIGHTNESS_PERCENT = 1
    const val MAX_PERCENT = 100

    fun brightnessPercentAfter(startPercent: Int, upwardFraction: Float): Int =
        (startPercent.coerceIn(MIN_BRIGHTNESS_PERCENT, MAX_PERCENT) + upwardFraction * MAX_PERCENT)
            .roundToInt().coerceIn(MIN_BRIGHTNESS_PERCENT, MAX_PERCENT)

    fun volumePercentAfter(startPercent: Int, upwardFraction: Float): Int =
        (startPercent.coerceIn(0, MAX_PERCENT) + upwardFraction * MAX_PERCENT)
            .roundToInt().coerceIn(0, MAX_PERCENT)

    /** 把系统亮度初值或已保存的窗口值换算成整数百分比，范围是 1%–100%。 */
    fun brightnessPercent(value: Float): Int =
        (value.coerceIn(0f, 1f) * MAX_PERCENT).roundToInt().coerceIn(MIN_BRIGHTNESS_PERCENT, MAX_PERCENT)

    /** 写入 Window.screenBrightness 的 0.01–1.0；它只覆盖当前窗口。 */
    fun windowBrightness(percent: Int): Float = percent.coerceIn(MIN_BRIGHTNESS_PERCENT, MAX_PERCENT) / 100f

    /** 写入 ExoPlayer.volume 的 0.0–1.0；不调用 AudioManager，不修改系统媒体音量。 */
    fun playerVolume(percent: Int): Float = percent.coerceIn(0, MAX_PERCENT) / 100f
}
