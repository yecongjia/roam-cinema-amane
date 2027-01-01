package com.roamcinema.app.ui

import com.roamcinema.app.data.ConnectionSettings
import com.roamcinema.app.data.FitMode
import com.roamcinema.app.data.MovieUi
import com.roamcinema.app.domain.ActiveSource
import com.roamcinema.app.domain.AdjustmentKind
import com.roamcinema.app.domain.AppPhase
import com.roamcinema.app.domain.ErrorKind
import com.roamcinema.app.domain.MovieSearchHit
import com.roamcinema.app.domain.PlaybackPhase
import com.roamcinema.app.domain.RoamNotice
import com.roamcinema.app.domain.SeekHint

/** 正在调节的亮度或音量；松手后短暂停留再消失。 */
data class AdjustmentHint(
    val id: Long,
    val kind: AdjustmentKind,
    val progress: Float,
    val label: String,
)

data class RoamUiState(
    val phase: AppPhase = AppPhase.STARTUP,
    val settings: ConnectionSettings? = null,
    val settingsOpen: Boolean = false,
    val settingsSaving: Boolean = false,
    val settingsError: String? = null,
    val startupMessage: String = "正在打开漫游…",
    val startupDetail: String? = null,
    val catalogLoaded: Int = 0,
    val catalogTotal: Int? = null,
    val catalogCount: Int = 0,
    /** 本次内存片单来自本机快照（没有整库请求 Amane）；手动刷新启用新片单后为 false。 */
    val catalogFromCache: Boolean = false,
    /** 本机最近一次成功提交快照的时间；首次尚未保存过时为 null。 */
    val catalogSyncedAtMs: Long? = null,
    val catalogRefreshing: Boolean = false,
    val catalogRefreshLoaded: Int = 0,
    val catalogRefreshTotal: Int? = null,
    val catalogRefreshError: String? = null,
    val catalogRefreshMessage: String? = null,
    val movie: MovieUi? = null,
    val source: ActiveSource? = null,
    val playbackPhase: PlaybackPhase = PlaybackPhase.IDLE,
    val playIntent: Boolean = false,
    val frameReady: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val videoDecoder: String? = null,
    val audioDecoder: String? = null,
    val videoHardware: Boolean? = null,
    val controlsVisible: Boolean = false,
    val fitMode: FitMode = FitMode.FIT,
    val switching: Boolean = false,
    /** 当前影片的实际显示宽高比；未知时手势暂按整幅舞台计算。 */
    val videoAspectRatio: Float? = null,
    /** App 内的播放音量百分比（不是系统媒体音量）。 */
    val volumePercent: Int = 100,
    /** 回看位置之后还有已经取过流的一部；上滑会沿足迹前进而不重新随机。 */
    val hasNextInTrail: Boolean = false,
    /** 仅当窗口宽且横屏时有效；用户进入沉浸全屏后右侧档案栏隐藏。 */
    val fullscreen: Boolean = false,
    /** 当前演员随机队列的演员名；null 表示全库随机。队列与足迹只存在本次进程内。 */
    val actorName: String? = null,
    /** 写入当前 Activity 的 Window.screenBrightness；null 表示沿用系统亮度未改动。 */
    val brightness: Float? = null,
    val adjustmentHint: AdjustmentHint? = null,
    val errorKind: ErrorKind? = null,
    val errorTitle: String? = null,
    val errorMessage: String? = null,
    val notice: RoamNotice? = null,
    val seekHint: SeekHint? = null,
    val scrubbing: Boolean = false,
    /** 本次拖动开始时的播放位置；拖动期间用它与目标位置计算实时的快进/后退量。 */
    val scrubStartMs: Long? = null,
    val scrubTargetMs: Long? = null,
    /** 手机端片库搜索；打开期间暂停当前片但保留其 URL 与播放位置。 */
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchPending: Boolean = false,
    val searchResults: List<MovieSearchHit> = emptyList(),
    val searchTotal: Int = 0,
    /** 正在向 Amane 取详情并向 Emby 协商直通的那部搜索结果。 */
    val searchPickId: Int? = null,
    val searchError: String? = null,
)
