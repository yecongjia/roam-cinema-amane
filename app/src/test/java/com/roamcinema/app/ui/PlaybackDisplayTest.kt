package com.roamcinema.app.ui

import com.roamcinema.app.data.FitMode
import com.roamcinema.app.data.MovieUi
import com.roamcinema.app.domain.AdjustmentKind
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackDisplayTest {
    @Test
    fun formatsPlaybackClockAcrossHourBoundary() {
        assertEquals("0:00", formatPlaybackTime(-10L))
        assertEquals("0:00", formatPlaybackTime(0L))
        assertEquals("0:00", formatPlaybackTime(999L))
        assertEquals("0:01", formatPlaybackTime(1000L))
        assertEquals("0:59", formatPlaybackTime(59999L))
        assertEquals("1:00", formatPlaybackTime(60000L))
        assertEquals("59:59", formatPlaybackTime(3_599_999L))
        assertEquals("1:00:00", formatPlaybackTime(3_600_000L))
        assertEquals("1:02:03", formatPlaybackTime(3_723_000L))
        assertEquals("100:00:00", formatPlaybackTime(360_000_000L))
    }

    @Test
    fun formatsSeekFeedbackWithAmountAndLandingPosition() {
        assertEquals("快进 30 秒 · 到 0:40", formatSeekFeedback(10_000L, 40_000L))
        assertEquals("后退 1 分钟 · 到 1:05", formatSeekFeedback(125_000L, 65_000L))
        assertEquals("快进 1 分钟 30 秒 · 到 1:30", formatSeekFeedback(0L, 90_000L))
        assertEquals("快进 1 小时 1 秒 · 到 1:00:01", formatSeekFeedback(0L, 3_601_000L))
        assertEquals("定位 0:12", formatSeekFeedback(12_000L, 12_000L))
        assertEquals("快进 400 毫秒 · 到 0:01", formatSeekFeedback(1_000L, 1_400L))
        assertEquals("0 毫秒", formatSeekDuration(0L))
        assertEquals("30 秒", formatSeekDuration(29_940L))
        assertEquals("42 秒", formatSeekDuration(42_000L))
        assertEquals("59 秒", formatSeekDuration(59_000L))
        assertEquals("1 分钟", formatSeekDuration(60_000L))
        assertEquals("2 小时 5 分钟", formatSeekDuration(7_500_000L))
    }

    @Test
    fun formatsRuntimeInReadableMinutesAndHours() {
        assertEquals("", formatRuntime(0))
        assertEquals("", formatRuntime(-3))
        assertEquals("1 分钟", formatRuntime(1))
        assertEquals("59 分钟", formatRuntime(59))
        assertEquals("1 小时", formatRuntime(60))
        assertEquals("1 小时 1 分钟", formatRuntime(61))
        assertEquals("2 小时 5 分钟", formatRuntime(125))
    }

    @Test
    fun composesOnlyUsefulMetadataParts() {
        val film = MovieUi(
            id = 1, code = "ABC-001", title = "夜航", description = "",
            runtimeMinutes = 125, release = "2026-01-02", score = 7.25, isVr = true,
        )
        assertEquals(listOf("2 小时 5 分钟", "2026-01-02", "评分 7.3", "VR"), movieMetaParts(film))
        assertEquals(emptyList<String>(), movieMetaParts(film.copy(runtimeMinutes = null, release = " ", score = Double.NaN, isVr = false)))
        assertEquals("此刻随机放映  /  ABC-001", compactEyebrow(film))
        assertEquals("此刻随机放映", compactEyebrow(film.copy(code = "")))
        assertEquals("此刻随机放映", compactEyebrow(film.copy(code = "夜航")))
    }

    @Test
    fun neverLabelsAnUnknownDecoderAsHardware() {
        assertEquals("解码器协商中", decoderLabel(RoamUiState()))
        assertEquals("解码器类型待确认", decoderLabel(RoamUiState(videoDecoder = "vendor.mystery.codec", videoHardware = null)))
        assertEquals("硬件解码", decoderLabel(RoamUiState(videoDecoder = "c2.qti.avc.decoder", videoHardware = true)))
        assertEquals("软件解码", decoderLabel(RoamUiState(videoDecoder = "c2.android.avc.decoder", videoHardware = false)))
    }

    @Test
    fun usesSideRailOnlyForWideLandscapeAndFallsBackToCompactPortrait() {
        // 外屏竖屏与 Fold 内屏竖屏：无论宽度都只保留紧凑单列。
        assertEquals(false, roamUsesTwoPane(390f, 844f))
        assertEquals(false, roamUsesTwoPane(720f, 900f))
        // 内屏横屏：需同时达到 600dp 宽且宽度大于高度。
        assertEquals(true, roamUsesTwoPane(840f, 700f))
        assertEquals(false, roamUsesTwoPane(599f, 400f))
        assertEquals(false, roamUsesTwoPane(600f, 600f))
        assertEquals(false, roamUsesTwoPane(800f, 800f))
    }

    @Test
    fun gesturesUseTenPercentOfTheVisibleFilmOnEitherSide() {
        val bounds = VideoDisplayBounds(left = 0f, width = 1000f)
        assertEquals(StageGestureZone.BRIGHTNESS, gestureZoneAt(0f, bounds))
        assertEquals(StageGestureZone.BRIGHTNESS, gestureZoneAt(100f, bounds))
        assertEquals(StageGestureZone.ROAM, gestureZoneAt(100.1f, bounds))
        assertEquals(StageGestureZone.ROAM, gestureZoneAt(500f, bounds))
        assertEquals(StageGestureZone.ROAM, gestureZoneAt(899.9f, bounds))
        assertEquals(StageGestureZone.VOLUME, gestureZoneAt(900f, bounds))
        assertEquals(StageGestureZone.VOLUME, gestureZoneAt(1000f, bounds))
        assertEquals(StageGestureZone.OUTSIDE, gestureZoneAt(-0.1f, bounds))
        assertEquals(StageGestureZone.OUTSIDE, gestureZoneAt(1000.1f, bounds))
        assertEquals(StageGestureZone.OUTSIDE, gestureZoneAt(10f, null))
    }

    @Test
    fun completeFitUsesTheActualCenteredVideoRectangleInsteadOfBlackBars() {
        val bounds = videoDisplayBounds(2200f, 1800f, FitMode.FIT, 9f / 16f)!!
        assertEquals(593.75f, bounds.left, 0.001f)
        assertEquals(1012.5f, bounds.width, 0.001f)
        assertEquals(1606.25f, bounds.right, 0.001f)
        val edge = bounds.width * ADJUSTMENT_EDGE_FRACTION
        assertEquals(StageGestureZone.OUTSIDE, gestureZoneAt(bounds.left - 0.1f, bounds))
        assertEquals(StageGestureZone.BRIGHTNESS, gestureZoneAt(bounds.left, bounds))
        assertEquals(StageGestureZone.BRIGHTNESS, gestureZoneAt(bounds.left + edge, bounds))
        assertEquals(StageGestureZone.ROAM, gestureZoneAt(bounds.left + edge + 0.1f, bounds))
        assertEquals(StageGestureZone.VOLUME, gestureZoneAt(bounds.right - edge, bounds))
        assertEquals(StageGestureZone.VOLUME, gestureZoneAt(bounds.right, bounds))
        assertEquals(StageGestureZone.OUTSIDE, gestureZoneAt(bounds.right + 0.1f, bounds))
        // 旧版固定取整屏 30% 时这些位置会落在老区域；现在按居中的实际影片矩形判定。
        assertEquals(StageGestureZone.OUTSIDE, gestureZoneAt(500f, bounds))
        assertEquals(StageGestureZone.BRIGHTNESS, gestureZoneAt(600f, bounds))
        assertEquals(StageGestureZone.ROAM, gestureZoneAt(800f, bounds))
        assertEquals(StageGestureZone.VOLUME, gestureZoneAt(1550f, bounds))
    }

    @Test
    fun fillModeUsesTheWholeStageEvenWhenTheVideoIsCropped() {
        val bounds = videoDisplayBounds(2200f, 1800f, FitMode.FILL, 9f / 16f)!!
        assertEquals(VideoDisplayBounds(0f, 2200f), bounds)
        val edge = bounds.width * ADJUSTMENT_EDGE_FRACTION
        assertEquals(StageGestureZone.BRIGHTNESS, gestureZoneAt(edge, bounds))
        assertEquals(StageGestureZone.ROAM, gestureZoneAt(edge + 0.1f, bounds))
        assertEquals(StageGestureZone.VOLUME, gestureZoneAt(2200f - edge, bounds))
        assertEquals(StageGestureZone.ROAM, gestureZoneAt(2200f - edge - 0.1f, bounds))
    }

    @Test
    fun firstFrameAndInvalidGeometryHaveBoundedFallbacks() {
        // 首帧前还不知道比例：先按舞台宽度分配；0 宽/高不产生手势。
        val unknown = videoDisplayBounds(1080f, 2400f, FitMode.FIT, null)!!
        assertEquals(VideoDisplayBounds(0f, 1080f), unknown)
        assertEquals(108f, unknown.width * ADJUSTMENT_EDGE_FRACTION, 0f)
        assertEquals(VideoDisplayBounds(0f, 1000f), videoDisplayBounds(1000f, 500f, FitMode.FIT, Float.NaN))
        assertEquals(VideoDisplayBounds(0f, 1000f), videoDisplayBounds(1000f, 500f, FitMode.FIT, 0f))
        assertEquals(VideoDisplayBounds(0f, 1000f), videoDisplayBounds(1000f, 500f, FitMode.FIT, -2f))
        assertNull(videoDisplayBounds(0f, 1800f, FitMode.FIT, 16f / 9f))
        assertNull(videoDisplayBounds(2200f, 0f, FitMode.FILL, 16f / 9f))
        assertEquals(StageGestureZone.OUTSIDE, gestureZoneAt(0f, null))
    }
}
