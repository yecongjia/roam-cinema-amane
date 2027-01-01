package com.roamcinema.app.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.roamcinema.app.RoamViewModel
import com.roamcinema.app.data.ActorUi
import com.roamcinema.app.data.FitMode
import com.roamcinema.app.data.MovieUi
import com.roamcinema.app.domain.AdjustmentKind
import com.roamcinema.app.domain.PlaybackPhase
import com.roamcinema.app.domain.SourceOrigin
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 漫游的放映页。外屏与内屏竖屏都用单列紧凑放映；只有展开横屏（宽且宽于高，宽≥600dp）
 * 才在右侧显示影片档案。阔屏横屏可切到沉浸全屏，暂时收起右栏、铺开舞台。
 * 所有排版共用同一个 ViewModel 的 ExoPlayer，折叠、展开或旋转只改变排版，不重新抽片。
 */
@Composable
internal fun PlayerScreen(state: RoamUiState, vm: RoamViewModel, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.background(Ink)) {
        val wide = roamUsesTwoPane(maxWidth.value, maxHeight.value)
        BackHandler(enabled = wide && state.fullscreen) { vm.toggleFullscreen() }
        val railWidth = when {
            maxWidth >= 900.dp -> 352.dp
            maxWidth >= 720.dp -> 316.dp
            else -> 288.dp
        }
        // PlayerView 的 SurfaceView 必须留在同一棵 Compose 树的位置。进全屏或折回只改尺寸，不销毁输出面。
        PlayerSurface(
            vm, state.fitMode,
            if (wide && !state.fullscreen) Modifier.fillMaxHeight().width(maxWidth - railWidth - 1.dp)
            else Modifier.fillMaxSize(),
        )
        if (wide && !state.fullscreen) {
            Row(Modifier.fillMaxSize()) {
                PlaybackStage(
                    state, vm, wide = true, canToggleFullscreen = true,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                Box(Modifier.width(1.dp).fillMaxHeight().background(Hairline))
                SideRail(state, vm, modifier = Modifier.width(railWidth).fillMaxHeight())
            }
        } else {
            // 单列：外屏、内屏竖屏，以及阔屏进入全屏（右栏隐藏，画面铺满）。
            PlaybackStage(
                state, vm, wide = false, canToggleFullscreen = wide,
                immersive = wide && state.fullscreen,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PlaybackStage(
    state: RoamUiState, vm: RoamViewModel, wide: Boolean,
    canToggleFullscreen: Boolean = false, immersive: Boolean = false, modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val xDpi = remember(context, configuration) { context.resources.displayMetrics.xdpi }
    Box(modifier) {
        if (!state.frameReady) {
            LoadingVeil(state, wide, Modifier.fillMaxSize())
        }

        // 透明手势层盖在视频和加载画面之上，但位于控件之下。
        Box(Modifier.fillMaxSize().stageGestures(vm, state.movie?.id, state.fitMode, state.videoAspectRatio, immersive, xDpi))

        if (state.frameReady) {
            if (state.controlsVisible) {
                ControlsOverlay(state, vm, wide, canToggleFullscreen, Modifier.fillMaxSize())
            } else if (!immersive) {
                StageTopBar(state, vm, Modifier.align(Alignment.TopCenter), canToggleFullscreen)
                if (!wide) CompactCaption(state, vm, Modifier.align(Alignment.BottomCenter))
            }
        }

        // 拖动中直接按当前起点与目标位置重算，让手指移动多少、进退了多久都看得见。
        val seekText = if (state.scrubbing) {
            val start = state.scrubStartMs
            val target = state.scrubTargetMs
            if (start != null && target != null) formatSeekFeedback(start, target) else null
        } else {
            state.seekHint?.text
        }
        if (seekText != null) {
            Box(
                Modifier.align(Alignment.TopCenter).displayCutoutPadding()
                    .padding(top = 84.dp, start = 20.dp, end = 20.dp)
                    .clip(RoundedCornerShape(100.dp)).background(Color(0xE6171511))
                    .border(1.dp, HairlineStrong, RoundedCornerShape(100.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    seekText, style = RoamType.pill.copy(fontSize = 12.sp, letterSpacing = 0.3.sp),
                    color = Ivory, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }

        state.adjustmentHint?.let { hint ->
            AdjustmentHud(hint, Modifier.align(Alignment.Center))
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PlayerSurface(vm: RoamViewModel, fitMode: FitMode, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier.background(Ink),
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                player = vm.exoPlayer
            }
        },
        update = { view ->
            view.useController = false
            if (view.player !== vm.exoPlayer) view.player = vm.exoPlayer
            view.resizeMode = if (fitMode == FitMode.FILL) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        },
    )
}

// ---------------------------------------------------------------------------
// 加载面纱
// ---------------------------------------------------------------------------

@Composable
private fun LoadingVeil(state: RoamUiState, wide: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.background(Ink)) {
        val art = state.movie?.backdropUrl ?: state.movie?.posterUrl
        if (art != null) {
            val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(26.dp) else Modifier
            AsyncImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(0.40f).then(blurModifier),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xE6080807), Color(0xC2080807), Color(0xF2080807), Ink))
            )
        )
        Canvas(Modifier.fillMaxSize()) {
            val halo = size.width * 0.78f
            val center = Offset(size.width * 0.82f, size.height * 0.46f)
            drawCircle(
                brush = Brush.radialGradient(listOf(Coral.copy(alpha = 0.22f), Color.Transparent), center = center, radius = halo),
                radius = halo,
                center = center,
            )
            drawCircle(color = Coral.copy(alpha = 0.20f), radius = halo * 0.62f, center = center, style = Stroke(1.dp.toPx()))
            drawCircle(color = Ivory.copy(alpha = 0.06f), radius = halo * 0.88f, center = center, style = Stroke(1.dp.toPx()))
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = if (wide) 26.dp else 22.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BrandLockup()
                Spacer(Modifier.weight(1f))
                state.source?.let { source ->
                    RoamBadge(source.headline, dotColor = sourceAccent(source.origin))
                }
            }
            Spacer(Modifier.weight(1f))
            LoadingCopy(state, wide)
            Spacer(Modifier.weight(1f))
            Text(
                "Amane 只读 · Emby 原片直通 · 手机解码",
                style = RoamType.caption.copy(color = Color(0x99B5AC9C)),
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun LoadingCopy(state: RoamUiState, wide: Boolean) {
    val titleStyle = RoamType.sidebarTitle.copy(
        fontSize = if (wide) 34.sp else 32.sp,
        lineHeight = if (wide) 42.sp else 40.sp,
    )
    Column(Modifier.fillMaxWidth()) {
        if (state.switching) {
            LoadingEyebrow("正在洗牌  /  SHUFFLING")
            Spacer(Modifier.height(10.dp))
            Text("正在翻下一张牌…", style = titleStyle, color = Ivory)
            Spacer(Modifier.height(14.dp))
            LoadingLine("从片库重新随机抽取", "本轮不会重复已经放过的影片")
        } else {
            val source = state.source
            val movie = state.movie
            LoadingEyebrow("此刻随机放映  /  NOW LOADING")
            Spacer(Modifier.height(10.dp))
            Text(movie?.title ?: "正在取片…", style = titleStyle, color = Ivory, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val meta = movie?.let { movieMetaLine(it) }.orEmpty()
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(meta, style = RoamType.meta.copy(color = IvoryMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(18.dp))
            LoadingLine(statusTitle(source), statusDetail(source))
        }
    }
}

@Composable
private fun LoadingEyebrow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(18.dp).height(1.dp).background(Coral))
        Spacer(Modifier.width(9.dp))
        Text(text, style = RoamType.eyebrowAccent)
    }
}

@Composable
private fun LoadingLine(title: String, detail: String?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RoamSpinner(size = 24.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = RoamType.body.copy(color = Ivory, fontSize = 15.sp, lineHeight = 22.sp))
            if (!detail.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(detail, style = RoamType.bodySmall.copy(color = IvoryMuted), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun statusTitle(source: com.roamcinema.app.domain.ActiveSource?): String = when (source?.origin) {
    SourceOrigin.EMBY_DIRECT -> "正在通过 Emby 打开原片"
    null -> "正在准备播放器…"
}

private fun statusDetail(source: com.roamcinema.app.domain.ActiveSource?): String = when (source?.origin) {
    SourceOrigin.EMBY_DIRECT -> "Emby 原片直通，不转码，交给手机 MediaCodec 解码"
    null -> "正在确定 Emby 直通源"
}

// ---------------------------------------------------------------------------
// 窄屏叠层与播放控件
// ---------------------------------------------------------------------------

@Composable
private fun StageTopBar(
    state: RoamUiState, vm: RoamViewModel, modifier: Modifier = Modifier,
    canToggleFullscreen: Boolean = false,
) {
    Row(
        modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xE6080807), Color(0x99080807), Color.Transparent)))
            .statusBarsPadding().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandLockup()
        Spacer(Modifier.weight(1f))
        state.source?.let { source -> RoamBadge(source.headline, dotColor = sourceAccent(source.origin)) }
        Spacer(Modifier.width(8.dp))
        SearchRoundButton(
            onClick = vm::openSearch,
            enabled = state.source != null && !state.switching && state.movie != null,
        )
        if (canToggleFullscreen) {
            Spacer(Modifier.width(8.dp))
            FullscreenRoundButton(active = state.fullscreen, onClick = vm::toggleFullscreen)
        }
    }
}

@Composable
private fun CompactCaption(state: RoamUiState, vm: RoamViewModel, modifier: Modifier = Modifier) {
    val movie = state.movie ?: return
    Box(
        modifier.fillMaxWidth().background(
            Brush.verticalGradient(listOf(Color.Transparent, Color(0xAE080807), Color(0xFA080807)))
        )
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(start = 20.dp, end = 16.dp, top = 64.dp, bottom = 14.dp)
        ) {
            state.actorName?.let { actorName ->
                ActorModeChip(actorName, vm::exitActorQueue)
                Spacer(Modifier.height(10.dp))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(compactEyebrow(movie), style = RoamType.eyebrowAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Text(movie.title, style = RoamType.overlayTitle, color = Ivory, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    Text(compactMetaLine(state), style = RoamType.meta.copy(color = Color(0xD9F2EBDD)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (movie.description.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            movie.description.trim(),
                            style = RoamType.bodySmall.copy(color = Color(0xC7F2EBDD), lineHeight = 19.sp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = vm::requestNext,
                        modifier = Modifier.size(58.dp).clip(CircleShape).background(Coral)
                            .border(1.dp, Color(0x55FFF6E8), CircleShape),
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardArrowUp,
                            contentDescription = if (state.hasNextInTrail) "下一部" else "随机换一部",
                            tint = Color(0xFF1D0B06), modifier = Modifier.size(32.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (state.hasNextInTrail) "上滑下一部\n下滑回看" else "上滑换片\n下滑回看",
                        style = RoamType.caption.copy(color = IvoryMuted, textAlign = TextAlign.Center),
                    )
                }
            }
        }
    }
}

@Composable
private fun AdjustmentHud(hint: AdjustmentHint, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.clip(shape).background(Color(0xF2171511)).border(1.dp, HairlineStrong, shape)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (hint.kind == AdjustmentKind.BRIGHTNESS) "亮度  /  BRIGHTNESS" else "音量  /  VOLUME",
            style = RoamType.eyebrowAccent,
        )
        Spacer(Modifier.height(5.dp))
        Text(hint.label, style = RoamType.overlayTitle.copy(fontSize = 26.sp, lineHeight = 32.sp), color = Ivory)
        Spacer(Modifier.height(11.dp))
        Box(Modifier.width(164.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(HairlineStrong)) {
            Box(
                Modifier.fillMaxWidth(hint.progress.coerceIn(0f, 1f)).fillMaxHeight().background(Coral)
            )
        }
    }
}

@Composable
private fun ControlsOverlay(
    state: RoamUiState, vm: RoamViewModel, wide: Boolean, canToggleFullscreen: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.background(
            Brush.verticalGradient(
                listOf(Color(0xED080807), Color(0xB3080807), Color(0xA6080807), Color(0xF5080807))
            )
        )
    ) {
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandLockup()
            Spacer(Modifier.weight(1f))
            state.source?.let { source ->
                RoamBadge(source.headline, dotColor = sourceAccent(source.origin))
                Spacer(Modifier.width(8.dp))
            }
            SearchRoundButton(
                onClick = vm::openSearch,
                enabled = state.source != null && !state.switching && state.movie != null,
            )
            if (canToggleFullscreen) {
                Spacer(Modifier.width(8.dp))
                FullscreenRoundButton(active = state.fullscreen, onClick = vm::toggleFullscreen)
            }
            Spacer(Modifier.width(8.dp))
            SettingsRoundButton(
                onClick = vm::openSettings,
                enabled = state.source != null && !state.switching,
            )
        }

        val waiting = state.playIntent && state.playbackPhase == PlaybackPhase.BUFFERING
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
                if (waiting) RoamSpinner(modifier = Modifier.fillMaxSize(), size = 86.dp, color = CoralSoft)
                val ended = state.playbackPhase == PlaybackPhase.ENDED
                val playing = state.playIntent && !ended
                IconButton(
                    onClick = vm::togglePlayPause,
                    modifier = Modifier.size(66.dp).clip(CircleShape)
                        .background(if (playing) Color(0xA6171511) else Coral)
                        .border(1.dp, if (playing) HairlineStrong else Color(0x55FFF6E8), CircleShape),
                ) {
                    Icon(
                        imageVector = when {
                            ended -> Icons.Rounded.Replay
                            playing -> Icons.Rounded.Pause
                            else -> Icons.Rounded.PlayArrow
                        },
                        contentDescription = when {
                            ended -> "重播"
                            playing -> "暂停"
                            else -> "播放"
                        },
                        tint = if (playing) Ivory else Ink,
                        modifier = Modifier.size(if (playing) 30.dp else 34.dp),
                    )
                }
            }
            if (waiting) {
                Spacer(Modifier.height(4.dp))
                Text("缓冲中…", style = RoamType.caption.copy(color = IvoryMuted))
            } else if (state.playbackPhase == PlaybackPhase.ENDED) {
                Spacer(Modifier.height(4.dp))
                Text("放映结束 · 重播，或上下滑翻片", style = RoamType.caption.copy(color = IvoryMuted))
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 18.dp).padding(bottom = 8.dp)
        ) {
            state.actorName?.let { actorName ->
                ActorModeChip(actorName, vm::exitActorQueue)
                Spacer(Modifier.height(10.dp))
            }
            if (!wide) {
                val movie = state.movie
                if (movie != null) {
                    Text("正在放映  /  " + movie.code.ifBlank { "ROAM" }, style = RoamType.eyebrowAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        movie.title,
                        style = RoamType.overlayTitle.copy(fontSize = 28.sp, lineHeight = 34.sp),
                        color = Ivory, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
            PlaybackTimeline(state, vm, Modifier.fillMaxWidth())
            val shownPosition = if (state.scrubbing) state.scrubTargetMs ?: state.positionMs else state.positionMs
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatPlaybackTime(shownPosition),
                    style = RoamType.meta.copy(color = if (state.scrubbing) Coral else Ivory),
                )
                Spacer(Modifier.weight(1f))
                Text(formatPlaybackTime(state.durationMs), style = RoamType.meta.copy(color = IvoryMuted))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RoamPillButton(
                    text = if (state.fitMode == FitMode.FILL) "画面：铺满" else "画面：完整",
                    onClick = vm::toggleFit,
                )
                Spacer(Modifier.weight(1f))
                RoamPillButton(
                    text = if (state.hasNextInTrail) "下一部" else "换一部", onClick = vm::requestNext,
                    accent = true, icon = Icons.Rounded.KeyboardArrowUp,
                )
            }
            Spacer(Modifier.height(9.dp))
            Text(
                "轻点收控件 · 双击两侧跳 10 秒\n中间 80%：上滑下一部 · 下滑上一部\n两侧 10%：左侧上下滑亮度 · 右侧上下滑音量",
                style = RoamType.caption.copy(color = Color(0xB3F2EBDD), lineHeight = 17.sp),
            )
        }
    }
}

/** 只在宽阔的横屏舞台出现；进入全屏后右栏隐藏，退出后档案栏原样回来。 */
@Composable
private fun FullscreenRoundButton(active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(42.dp).clip(CircleShape).background(Color(0xA6171511))
            .border(1.dp, Hairline, CircleShape),
    ) {
        Icon(
            imageVector = if (active) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
            contentDescription = if (active) "退出全屏" else "全屏",
            tint = Ivory, modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun SearchRoundButton(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(42.dp).clip(CircleShape).background(Color(0xA6171511))
            .border(1.dp, Hairline, CircleShape),
    ) {
        Icon(
            Icons.Rounded.Search, contentDescription = "搜索影片",
            tint = if (enabled) Ivory else IvoryFaint, modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun SettingsRoundButton(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(42.dp).clip(CircleShape).background(Color(0xA6171511))
            .border(1.dp, Hairline, CircleShape),
    ) {
        Icon(
            Icons.Outlined.Settings, contentDescription = "连接设置",
            tint = if (enabled) Ivory else IvoryFaint, modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun PlaybackTimeline(state: RoamUiState, vm: RoamViewModel, modifier: Modifier = Modifier) {
    val duration = state.durationMs
    val shown = if (state.scrubbing) state.scrubTargetMs ?: state.positionMs else state.positionMs
    val progress = if (duration > 0L) (shown.toDouble() / duration.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
    val buffered = if (duration > 0L) (state.bufferedMs.toDouble() / duration.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
    Box(modifier.fillMaxWidth().height(36.dp).timelineGestures(vm)) {
        Canvas(Modifier.fillMaxSize()) {
            val edge = 8.dp.toPx()
            val trackWidth = (size.width - edge * 2f).coerceAtLeast(1f)
            val centerY = size.height / 2f
            val trackHeight = if (state.scrubbing) 5.dp.toPx() else 3.dp.toPx()
            val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
            drawRoundRect(
                color = HairlineStrong,
                topLeft = Offset(edge, centerY - trackHeight / 2f),
                size = Size(trackWidth, trackHeight),
                cornerRadius = radius,
            )
            if (buffered > 0f) {
                drawRoundRect(
                    color = Color(0x66F2EBDD),
                    topLeft = Offset(edge, centerY - trackHeight / 2f),
                    size = Size(trackWidth * buffered, trackHeight),
                    cornerRadius = radius,
                )
            }
            if (progress > 0f) {
                drawRoundRect(
                    color = Coral,
                    topLeft = Offset(edge, centerY - trackHeight / 2f),
                    size = Size(trackWidth * progress, trackHeight),
                    cornerRadius = radius,
                )
            }
            val cx = edge + trackWidth * progress
            val thumbRadius = if (state.scrubbing) 7.dp.toPx() else 4.dp.toPx()
            drawCircle(color = if (state.scrubbing) Coral else Ivory, radius = thumbRadius, center = Offset(cx, centerY))
            if (state.scrubbing) {
                drawCircle(color = Ivory, radius = 2.6.dp.toPx(), center = Offset(cx, centerY))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 展开后的侧栏
// ---------------------------------------------------------------------------

@Composable
private fun SideRail(state: RoamUiState, vm: RoamViewModel, modifier: Modifier = Modifier) {
    Column(modifier.background(InkSoft)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 22.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("正在放映  /  NOW SHOWING", style = RoamType.eyebrowAccent, maxLines = 1)
                Spacer(Modifier.height(3.dp))
                Text("此刻的影片", style = RoamType.sidebarTitle.copy(fontSize = 22.sp, lineHeight = 28.sp), color = Ivory)
            }
            SettingsRoundButton(
                onClick = vm::openSettings,
                enabled = state.source != null && !state.switching,
            )
        }
        state.actorName?.takeIf { !state.switching && !state.controlsVisible }?.let { actorName ->
            Box(Modifier.padding(start = 22.dp, end = 22.dp, bottom = 12.dp)) {
                ActorModeChip(actorName, vm::exitActorQueue)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val movie = state.movie
            when {
                state.switching -> RailShuffling(state)
                movie == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("正在取片…", style = RoamType.bodyMuted)
                }
                else -> key(movie.id) { RailDetails(state, vm, movie) }
            }
        }
        RailFooter(state, vm)
    }
}

@Composable
private fun RailShuffling(state: RoamUiState) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(54.dp))
        RoamSpinner(size = 40.dp)
        Spacer(Modifier.height(22.dp))
        Text(
            state.actorName?.let { "正在翻 $it 的下一张牌…" } ?: "正在翻下一张牌…",
            style = RoamType.sidebarTitle.copy(textAlign = TextAlign.Center), color = Ivory,
        )
        Spacer(Modifier.height(10.dp))
        val count = state.catalogCount
        val actorName = state.actorName
        Text(
            when {
                actorName != null -> "只在 $actorName 的作品里再次纯随机抽取。本轮不放回，退出后回到全库。"
                count > 0 -> "从 $count 部影片里再次纯随机抽取。本轮不放回，不参考历史或口味。"
                else -> "从片库里纯随机抽取下一部。"
            },
            style = RoamType.bodySmall.copy(color = IvoryMuted, textAlign = TextAlign.Center, lineHeight = 22.sp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RailDetails(state: RoamUiState, vm: RoamViewModel, movie: MovieUi) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 22.dp, end = 22.dp, top = 18.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            PosterArt(
                url = movie.posterUrl, title = movie.title,
                modifier = Modifier.width(92.dp).height(138.dp).clip(RoundedCornerShape(10.dp)).background(PanelHigh),
            )
            Spacer(Modifier.width(15.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (movie.code.isBlank()) "影片 " + movie.id else movie.code,
                    style = RoamType.eyebrowAccent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(movie.title, style = RoamType.sidebarTitle, color = Ivory, maxLines = 4, overflow = TextOverflow.Ellipsis)
                val meta = movieMetaLine(movie)
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(9.dp))
                    Text(meta, style = RoamType.meta.copy(color = IvoryMuted), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        SourceCard(state)

        if (movie.description.isNotBlank()) {
            RailSectionHeader("故事  /  STORY")
            Text(
                movie.description.trim(),
                style = RoamType.bodySmall.copy(color = Ivory.copy(alpha = 0.88f), fontSize = 14.sp, lineHeight = 23.sp),
            )
        }

        val credits = buildList {
            movie.series?.trim()?.takeIf { it.isNotEmpty() }?.let { add("系列" to it) }
            movie.studio?.trim()?.takeIf { it.isNotEmpty() }?.let { add("片商" to it) }
            val directors = movie.directors.map { it.trim() }.filter { it.isNotEmpty() }
            if (directors.isNotEmpty()) add("导演" to directors.joinToString(" / "))
        }
        if (credits.isNotEmpty()) {
            RailSectionHeader("制作  /  CREDITS")
            credits.forEach { (label, value) -> RailInfoRow(label, value) }
        }

        val tags = movie.tags.map { it.trim().trimStart('#') }.filter { it.isNotEmpty() }.distinct()
        if (tags.isNotEmpty()) {
            RailSectionHeader("标签  /  TAGS")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tags.take(20).forEach { tag -> RoamTag("#$tag") }
            }
        }

        val actors = movie.actors.filter { it.name.isNotBlank() }.distinctBy { it.name.trim() }
        if (actors.isNotEmpty()) {
            RailSectionHeader("演员  /  CAST")
            Text(
                "点头像，随机播放这位演员的作品",
                style = RoamType.caption.copy(color = IvoryFaint),
                modifier = Modifier.padding(bottom = 9.dp),
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                actors.take(24).forEach { actor ->
                    val actorName = actor.name.trim()
                    ActorTile(
                        actor,
                        selected = state.actorName == actorName,
                        enabled = !state.switching && state.source != null,
                        onClick = { vm.playRandomByActor(actorName) },
                    )
                }
            }
        }

        val stills = movie.galleryUrls.filter { it.isNotBlank() }.distinct()
        if (stills.isNotEmpty()) {
            RailSectionHeader("剧照  /  STILLS")
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                stills.take(12).forEachIndexed { index, url ->
                    AsyncImage(
                        model = url,
                        contentDescription = "《" + movie.title + "》剧照 " + (index + 1),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.width(166.dp).height(98.dp).clip(RoundedCornerShape(10.dp)).background(PanelHigh),
                    )
                }
            }
        }

        Spacer(Modifier.height(26.dp))
    }
}

@Composable
private fun RailSectionHeader(text: String) {
    Row(
        Modifier.padding(top = 22.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(16.dp).height(1.dp).background(Coral))
        Spacer(Modifier.width(8.dp))
        Text(text, style = RoamType.eyebrowAccent)
    }
}

@Composable
private fun RailInfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Text(
            label, style = RoamType.caption.copy(color = IvoryFaint),
            modifier = Modifier.width(46.dp).padding(top = 2.dp),
        )
        Text(value, style = RoamType.bodySmall.copy(color = Ivory), modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SourceCard(state: RoamUiState) {
    val source = state.source
    val accent = source?.let { sourceAccent(it.origin) } ?: IvoryFaint
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Hairline, shape).padding(15.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(8.dp))
            Text(
                source?.headline ?: "正在取流",
                style = RoamType.sectionLabel.copy(color = Ivory),
                modifier = Modifier.weight(1f),
            )
        }
        if (source != null) {
            Spacer(Modifier.height(4.dp))
            Text(source.caption, style = RoamType.caption.copy(color = IvoryMuted))
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
        Spacer(Modifier.height(12.dp))
        DecoderRow(
            label = "画面解码",
            value = decoderLabel(state),
            valueColor = hardwareColor(state.videoHardware),
            detail = state.videoDecoder,
        )
        Spacer(Modifier.height(9.dp))
        DecoderRow(
            label = "声音解码",
            value = if (state.audioDecoder != null) "已启用" else "尚未报告",
            valueColor = if (state.audioDecoder != null) Ivory else IvoryFaint,
            detail = state.audioDecoder,
        )
    }
}

@Composable
private fun DecoderRow(label: String, value: String, valueColor: Color, detail: String?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            label, style = RoamType.caption.copy(color = IvoryFaint),
            modifier = Modifier.width(56.dp).padding(top = 2.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(value, style = RoamType.meta.copy(color = valueColor, fontWeight = FontWeight.SemiBold))
            if (!detail.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    detail,
                    style = RoamType.decoder.copy(color = IvoryMuted, fontSize = 10.sp, lineHeight = 15.sp),
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RailFooter(state: RoamUiState, vm: RoamViewModel) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
        Spacer(Modifier.height(14.dp))
        val ready = state.movie != null && state.source != null && !state.switching
        RoamQuietButton(
            text = "搜索片库",
            onClick = vm::openSearch,
            modifier = Modifier.fillMaxWidth(),
            enabled = ready,
            icon = Icons.Rounded.Search,
        )
        Spacer(Modifier.height(2.dp))
        RoamPrimaryButton(
            text = when {
                state.switching -> if (state.actorName != null) "正在同演员队列翻牌…" else "正在翻下一张牌…"
                state.hasNextInTrail -> "下一部 · 回看刚才"
                state.actorName != null -> "同演员 · 再随机一部"
                else -> "换一部 · 再随机"
            },
            onClick = vm::requestNext,
            modifier = Modifier.fillMaxWidth(),
            enabled = ready,
            icon = Icons.Rounded.KeyboardArrowUp,
        )
        Spacer(Modifier.height(9.dp))
        Text(
            if (state.actorName != null) "演员随机 · 本轮不重复 · 偏好只存本机" else "随机抽取 · 本轮不重复 · 偏好只存本机",
            style = RoamType.caption.copy(color = IvoryFaint),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun PosterArt(url: String?, title: String, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url, contentDescription = "《$title》海报",
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text("影", style = RoamType.sidebarTitle.copy(fontSize = 26.sp), color = IvoryFaint)
        }
    }
}

@Composable
private fun ActorTile(actor: ActorUi, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val tile = Modifier.width(72.dp).clip(shape)
        .then(
            if (selected) Modifier.background(Coral.copy(alpha = 0.13f)).border(1.dp, Coral.copy(alpha = 0.72f), shape)
            else Modifier
        )
        .clickable(
            enabled = enabled,
            onClickLabel = if (selected) "当前演员随机队列" else "随机播放这位演员的作品",
            role = Role.Button,
            onClick = onClick,
        )
        .padding(vertical = 4.dp)
        .alpha(if (enabled) 1f else 0.55f)
    Column(tile, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(54.dp).clip(CircleShape).background(PanelHigh)
                .border(if (selected) 2.dp else 1.dp, if (selected) Coral else HairlineStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (!actor.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = actor.imageUrl, contentDescription = actor.name,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    actor.name.trim().take(1).ifEmpty { "影" },
                    style = RoamType.sidebarTitle.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    color = IvoryMuted,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            actor.name.trim(),
            style = RoamType.caption.copy(
                color = if (selected) CoralSoft else Ivory.copy(alpha = 0.9f),
                lineHeight = 16.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 当前演员限定的常驻提示；轻点即退出，不触碰播放器或当前位置。 */
@Composable
private fun ActorModeChip(actorName: String, onExit: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(100.dp)
    Row(
        modifier = modifier.clip(shape).background(Color(0xF21B1915))
            .border(1.dp, Coral.copy(alpha = 0.62f), shape)
            .semantics { contentDescription = "演员随机 · $actorName，点按退出" }
            .clickable(onClickLabel = "退出演员随机", role = Role.Button, onClick = onExit)
            .padding(start = 11.dp, end = 9.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(Coral))
        Spacer(Modifier.width(7.dp))
        Text("演员随机", style = RoamType.pill.copy(color = CoralSoft), maxLines = 1)
        Spacer(Modifier.width(5.dp))
        Text("·", style = RoamType.pill.copy(color = IvoryFaint), maxLines = 1)
        Spacer(Modifier.width(5.dp))
        Text(
            actorName, style = RoamType.pill.copy(color = Ivory, fontWeight = FontWeight.SemiBold),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 172.dp),
        )
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.Close, contentDescription = null, tint = Ivory, modifier = Modifier.size(15.dp))
    }
}

// ---------------------------------------------------------------------------
// 手势：两侧竖直滑动调亮度或音量，中间上滑换片；单击呼出控件，双击两侧跳 10 秒，横向拖动松手一次 seek。
// ---------------------------------------------------------------------------

// 手势：以实际影片显示宽度为准，左 10% 调亮度、右 10% 调音量，中间 80% 上滑下一部/下滑回看。
// 起手位置锁定用途；双击左右跳 10 秒、水平拖动与底部时间轴仍负责进度。
internal const val ADJUSTMENT_EDGE_FRACTION = 0.10f

/** 展开内屏的横屏才保留右侧档案；内屏竖屏与外屏共用同一紧凑单列。 */
internal fun roamUsesTwoPane(widthDp: Float, heightDp: Float): Boolean = widthDp >= 600f && widthDp > heightDp

internal data class VideoDisplayBounds(val left: Float, val width: Float) {
    val right: Float get() = left + width
}

internal enum class StageGestureZone { BRIGHTNESS, VOLUME, ROAM, OUTSIDE }

/**
 * 完整模式按影片宽高比还原真正有画面的居中矩形；铺满裁切后的画面占满舞台。
 * 首帧前还不知道影片比例，先以舞台全宽为准。
 */
internal fun videoDisplayBounds(
    viewportWidth: Float,
    viewportHeight: Float,
    fitMode: FitMode,
    videoAspectRatio: Float?,
): VideoDisplayBounds? {
    if (viewportWidth <= 0f || viewportHeight <= 0f) return null
    if (fitMode == FitMode.FILL) return VideoDisplayBounds(0f, viewportWidth)
    val ratio = videoAspectRatio
    if (ratio == null || !ratio.isFinite() || ratio <= 0f) return VideoDisplayBounds(0f, viewportWidth)
    val width = (viewportHeight * ratio).coerceAtMost(viewportWidth)
    return VideoDisplayBounds((viewportWidth - width) / 2f, width)
}

/** 以向下按的起点决定整个手势的用途；落在影片外黑边里不触发调节或换片。 */
internal fun gestureZoneAt(startX: Float, bounds: VideoDisplayBounds?): StageGestureZone {
    if (bounds == null || bounds.width <= 0f) return StageGestureZone.OUTSIDE
    if (startX < bounds.left || startX > bounds.right) return StageGestureZone.OUTSIDE
    val edge = bounds.width * ADJUSTMENT_EDGE_FRACTION
    return when {
        startX <= bounds.left + edge -> StageGestureZone.BRIGHTNESS
        startX >= bounds.right - edge -> StageGestureZone.VOLUME
        else -> StageGestureZone.ROAM
    }
}

private enum class DragAxis { HORIZONTAL, VERTICAL }

private enum class GestureKind { TAP, HORIZONTAL, VERTICAL, CANCELLED }

private data class GestureResult(
    val kind: GestureKind,
    val dx: Float,
    val dy: Float,
    val upX: Float,
    val zone: StageGestureZone,
)

private fun Modifier.stageGestures(
    vm: RoamViewModel,
    movieId: Int?,
    fitMode: FitMode,
    videoAspectRatio: Float?,
    immersive: Boolean,
    xDpi: Float,
): Modifier = pointerInput(vm, movieId, fitMode, videoAspectRatio, immersive, xDpi) {
    val slop = viewConfiguration.touchSlop
    val swipeThreshold = 64.dp.toPx()
    val doubleTapWindow = viewConfiguration.doubleTapTimeoutMillis.toLong()
    try {
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false)
            val stageWidth = size.width.toFloat()
            val stageHeight = size.height.toFloat()
            val bounds = videoDisplayBounds(stageWidth, stageHeight, fitMode, videoAspectRatio)
            val firstResult = trackRoamGesture(
                first, vm, stageWidth, stageHeight, slop, gestureZoneAt(first.position.x, bounds), immersive, xDpi,
            )
            when (firstResult.kind) {
                GestureKind.TAP -> {
                    val second = withTimeoutOrNull(doubleTapWindow) { awaitFirstDown(requireUnconsumed = false) }
                    if (second == null) {
                        vm.toggleControls()
                    } else {
                        val secondResult = trackRoamGesture(
                            second, vm, stageWidth, stageHeight, slop, gestureZoneAt(second.position.x, bounds), immersive, xDpi,
                        )
                        when {
                            secondResult.kind == GestureKind.TAP -> vm.seekBy(if (secondResult.upX < stageWidth / 2f) -10 else 10)
                            secondResult.isNextSwipe(swipeThreshold) -> vm.requestNext()
                            secondResult.isPreviousSwipe(swipeThreshold) -> vm.requestPrevious()
                        }
                    }
                }
                GestureKind.VERTICAL -> when {
                    firstResult.isNextSwipe(swipeThreshold) -> vm.requestNext()
                    firstResult.isPreviousSwipe(swipeThreshold) -> vm.requestPrevious()
                }
                else -> Unit
            }
        }
    } finally {
        vm.cancelScrubbing()
    }
}

private fun GestureResult.isNextSwipe(threshold: Float): Boolean =
    kind == GestureKind.VERTICAL && zone == StageGestureZone.ROAM &&
        dy <= -threshold && abs(dy) > abs(dx) * 1.15f

private fun GestureResult.isPreviousSwipe(threshold: Float): Boolean =
    kind == GestureKind.VERTICAL && zone == StageGestureZone.ROAM &&
        dy >= threshold && abs(dy) > abs(dx) * 1.15f

private suspend fun AwaitPointerEventScope.trackRoamGesture(
    down: PointerInputChange,
    vm: RoamViewModel,
    width: Float,
    height: Float,
    slop: Float,
    zone: StageGestureZone,
    immersive: Boolean,
    xDpi: Float,
): GestureResult {
    val start = down.position
    val id = down.id
    var drag: DragAxis? = null
    var adjustment: AdjustmentKind? = null
    var adjusting = false
    try {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == id }
            if (change == null) {
                if (drag == DragAxis.HORIZONTAL) vm.cancelScrubbing()
                return GestureResult(GestureKind.CANCELLED, 0f, 0f, start.x, zone)
            }
            val total = change.position - start
            if (!change.pressed) {
                val axis = drag ?: when {
                    abs(total.x) <= slop && abs(total.y) <= slop -> null
                    abs(total.x) > abs(total.y) -> DragAxis.HORIZONTAL
                    else -> DragAxis.VERTICAL
                }
                return when (axis) {
                    DragAxis.HORIZONTAL -> {
                        if (drag == DragAxis.HORIZONTAL) vm.finishScrubbing()
                        GestureResult(GestureKind.HORIZONTAL, total.x, total.y, change.position.x, zone)
                    }
                    DragAxis.VERTICAL -> GestureResult(GestureKind.VERTICAL, total.x, total.y, change.position.x, zone)
                    null -> GestureResult(GestureKind.TAP, total.x, total.y, change.position.x, zone)
                }
            }
            if (drag == null && (abs(total.x) > slop || abs(total.y) > slop)) {
                if (abs(total.x) > abs(total.y)) {
                    drag = DragAxis.HORIZONTAL
                    vm.startScrubbing()
                } else {
                    drag = DragAxis.VERTICAL
                    adjustment = when (zone) {
                        StageGestureZone.BRIGHTNESS -> AdjustmentKind.BRIGHTNESS
                        StageGestureZone.VOLUME -> AdjustmentKind.VOLUME
                        StageGestureZone.ROAM, StageGestureZone.OUTSIDE -> null
                    }
                    when (adjustment) {
                        AdjustmentKind.BRIGHTNESS -> { vm.beginBrightnessAdjustment(); adjusting = true }
                        AdjustmentKind.VOLUME -> { vm.beginVolumeAdjustment(); adjusting = true }
                        null -> Unit
                    }
                }
            }
            when (drag) {
                DragAxis.HORIZONTAL -> {
                    if (immersive) {
                        vm.scrubByDistance(total.x, xDpi)
                    } else {
                        vm.scrubBy(total.x / width.coerceAtLeast(1f))
                    }
                    change.consume()
                }
                DragAxis.VERTICAL -> {
                    if (adjusting) {
                        val upwardFraction = -total.y / height.coerceAtLeast(1f)
                        when (adjustment) {
                            AdjustmentKind.BRIGHTNESS -> vm.dragBrightness(upwardFraction)
                            AdjustmentKind.VOLUME -> vm.dragVolume(upwardFraction)
                            null -> Unit
                        }
                    }
                    change.consume()
                }
                null -> Unit
            }
        }
    } finally {
        if (adjusting) vm.endAdjustment()
    }
}


private fun timelineFraction(x: Float, width: Float, edge: Float): Float {
    val track = (width - edge * 2f).coerceAtLeast(1f)
    return ((x - edge) / track).coerceIn(0f, 1f)
}

private fun Modifier.timelineGestures(vm: RoamViewModel): Modifier = pointerInput(vm) {
    val edge = 8.dp.toPx()
    try {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val id = down.id
            vm.startScrubbing(keepControls = true)
            vm.scrubToFraction(timelineFraction(down.position.x, size.width.toFloat(), edge))
            down.consume()
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == id }
                if (change == null) {
                    vm.cancelScrubbing()
                    break
                }
                if (!change.pressed) {
                    vm.finishScrubbing()
                    break
                }
                vm.scrubToFraction(timelineFraction(change.position.x, size.width.toFloat(), edge))
                change.consume()
            }
        }
    } finally {
        vm.cancelScrubbing()
    }
}

// ---------------------------------------------------------------------------
// 展示用的纯函数
// ---------------------------------------------------------------------------

private fun sourceAccent(origin: SourceOrigin): Color = when (origin) {
    SourceOrigin.EMBY_DIRECT -> Coral
}

internal fun decoderLabel(state: RoamUiState): String = when {
    state.videoHardware == true -> "硬件解码"
    state.videoHardware == false -> "软件解码"
    state.videoDecoder.isNullOrBlank() -> "解码器协商中"
    else -> "解码器类型待确认"
}

private fun hardwareColor(hardware: Boolean?): Color = when (hardware) {
    true -> Sage
    false -> Gold
    null -> IvoryFaint
}

internal fun formatPlaybackTime(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

/** 快进/后退量的可读中文时长；按最接近的整秒展示，不足一秒时不虚报成 0 秒。 */
internal fun formatSeekDuration(durationMs: Long): String {
    val milliseconds = durationMs.coerceAtLeast(0L)
    val totalSeconds = (milliseconds / 1000.0).roundToInt()
    if (totalSeconds == 0) return "$milliseconds 毫秒"
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return buildString {
        if (hours > 0) append("$hours 小时")
        if (hours > 0 && (minutes > 0 || seconds > 0)) append(' ')
        if (minutes > 0) append("$minutes 分钟")
        if (minutes > 0 && seconds > 0) append(' ')
        if (seconds > 0) append("$seconds 秒")
    }
}

/** 快进、后退与轻推进度条的顶部反馈：同时给出本次实际位移和落点。 */
internal fun formatSeekFeedback(startMs: Long, targetMs: Long): String {
    val from = startMs.coerceAtLeast(0L)
    val to = targetMs.coerceAtLeast(0L)
    if (to == from) return "定位 ${formatPlaybackTime(to)}"
    return if (to > from) {
        "快进 ${formatSeekDuration(to - from)} · 到 ${formatPlaybackTime(to)}"
    } else {
        "后退 ${formatSeekDuration(from - to)} · 到 ${formatPlaybackTime(to)}"
    }
}

internal fun formatRuntime(minutes: Int): String {
    if (minutes <= 0) return ""
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours > 0 && rest > 0 -> "$hours 小时 $rest 分钟"
        hours > 0 -> "$hours 小时"
        else -> "$rest 分钟"
    }
}

internal fun movieMetaParts(movie: MovieUi): List<String> = buildList {
    movie.runtimeMinutes?.takeIf { it > 0 }?.let { add(formatRuntime(it)) }
    movie.release?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
    movie.score?.takeIf { it.isFinite() }?.let { add(String.format(Locale.ROOT, "评分 %.1f", it)) }
    if (movie.isVr) add("VR")
}

private fun movieMetaLine(movie: MovieUi): String = movieMetaParts(movie).joinToString(" · ")

private fun compactMetaLine(state: RoamUiState): String {
    val movie = state.movie ?: return decoderLabel(state)
    val parts = movieMetaParts(movie).toMutableList()
    parts.add(decoderLabel(state))
    return parts.joinToString(" · ")
}

internal fun compactEyebrow(movie: MovieUi): String = buildString {
    append("此刻随机放映")
    if (movie.code.isNotBlank() && movie.code != movie.title) append("  /  ").append(movie.code)
}
