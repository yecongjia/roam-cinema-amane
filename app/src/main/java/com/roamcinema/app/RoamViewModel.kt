package com.roamcinema.app

import android.app.Application
import android.media.MediaCodecList
import android.os.Build
import android.provider.Settings
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.roamcinema.app.data.AmaneApiException
import com.roamcinema.app.data.ActorDto
import com.roamcinema.app.data.AssetUrls
import com.roamcinema.app.data.CatalogLoad
import com.roamcinema.app.data.ConnectionSettings
import com.roamcinema.app.data.CredentialUnavailableException
import com.roamcinema.app.data.EmbySession
import com.roamcinema.app.data.FitMode
import com.roamcinema.app.data.MetadataDetailResponse
import com.roamcinema.app.data.MetadataItem
import com.roamcinema.app.data.MovieMapper
import com.roamcinema.app.data.MovieUi
import com.roamcinema.app.domain.ActorCatalog
import com.roamcinema.app.domain.ActiveSource
import com.roamcinema.app.domain.AdjustmentKind
import com.roamcinema.app.domain.AppPhase
import com.roamcinema.app.domain.DecoderClassifier
import com.roamcinema.app.domain.EmbyCatalogIndex
import com.roamcinema.app.domain.EmbyDirectPlay
import com.roamcinema.app.domain.ErrorKind
import com.roamcinema.app.domain.MediaSelection
import com.roamcinema.app.domain.MovieSearchHit
import com.roamcinema.app.domain.MovieSearchIndex
import com.roamcinema.app.domain.PlaybackAdjustments
import com.roamcinema.app.domain.PlaybackPhase
import com.roamcinema.app.domain.PlaybackTrail
import com.roamcinema.app.domain.PreparedMovie
import com.roamcinema.app.domain.RandomBag
import com.roamcinema.app.domain.RoamNotice
import com.roamcinema.app.domain.SeekDrag
import com.roamcinema.app.domain.MAX_SEARCH_QUERY_LENGTH
import com.roamcinema.app.domain.SEARCH_RESULT_LIMIT
import com.roamcinema.app.domain.SeekHint
import com.roamcinema.app.ui.AdjustmentHint
import com.roamcinema.app.ui.RoamUiState
import com.roamcinema.app.ui.formatSeekFeedback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * 漫游的播放编排：Amane 只读提供片单与资料，Emby 负责全部取流与直通协商。
 * 不在主机生成转码任务、不做下一部预取、不写观看记录；片单洗牌与偏好都留在手机。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class RoamViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as RoamApplication).container
    private val api = container.api
    private val embyApi = container.embyApi
    private val player: ExoPlayer = ExoPlayer.Builder(
        application,
        DefaultRenderersFactory(application).setEnableDecoderFallback(true),
    ).build().apply {
        setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        setHandleAudioBecomingNoisy(true)
    }

    /** 只交付 Emby 返回的同源直通文件；不自动重定向，令牌在拦截器里附加。 */
    private val playbackBaseClient: okhttp3.OkHttpClient = okhttp3.OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val _ui = MutableStateFlow(RoamUiState(fitMode = container.preferences.fitMode))
    val ui: StateFlow<RoamUiState> = _ui.asStateFlow()

    /** 仅供界面把它挂到 PlayerView；播放器由 ViewModel 持有，折叠或旋转不重建。 */
    val exoPlayer: ExoPlayer get() = player

    private val bag = RandomBag<MetadataItem>()
    /** 仅演员模式使用的独立随机袋；退出或回到全库时丢弃，重新进入从新一轮开始。 */
    private var actorBag = RandomBag<MetadataItem>()
    /** 当前演员的足迹从整条放映足迹的哪个位置开始；在这之前的全库历史只供退出后回看。 */
    private var actorTrailStart = 0
    /** 本次进程里真实看过的足迹，回看不经随机袋、不重新取流，也不落盘。 */
    private val trail = PlaybackTrail<PreparedMovie>()
    private var catalogItems: List<MetadataItem> = emptyList()
    private var searchIndex: MovieSearchIndex? = null
    private var embyIndex = EmbyCatalogIndex(emptyList())
    private var embySession: EmbySession? = null
    private var sessionJob: Job? = null
    private var advanceJob: Job? = null
    private var catalogRefreshJob: Job? = null
    private var pendingCatalogInstall: PendingCatalogInstall? = null
    private var searchJob: Job? = null
    private var searchPickJob: Job? = null
    private var actorJob: Job? = null
    private var actorSwitchJob: Job? = null
    private var noticeJob: Job? = null
    private var controlsJob: Job? = null
    private var hintJob: Job? = null
    private var adjustmentJob: Job? = null
    private var preparedForCurrent: PreparedMovie? = null

    @Volatile
    private var generation = 0
    private var consecutiveFailures = 0
    private var isForeground = false
    private var pendingPlayerError: PlaybackException? = null
    private var scrubActive = false
    private var scrubStartMs = 0L
    private var noticeSequence = 0L
    private var hintSequence = 0L
    private var adjustmentSequence = 0L
    private var brightnessStartPercent: Int? = null
    private var volumeStartPercent: Int? = null
    private var lastVolumePercentApplied = -1

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val mapped = when (playbackState) {
                    Player.STATE_BUFFERING -> PlaybackPhase.BUFFERING
                    Player.STATE_READY -> PlaybackPhase.READY
                    Player.STATE_ENDED -> PlaybackPhase.ENDED
                    Player.STATE_IDLE -> return
                    else -> return
                }
                val before = _ui.value
                if (before.phase != AppPhase.READY || before.source == null || before.switching) return
                if (playbackState == Player.STATE_ENDED) {
                    _ui.update {
                        if (it.phase == AppPhase.READY) it.copy(
                            playbackPhase = PlaybackPhase.ENDED,
                            playIntent = false,
                            controlsVisible = true,
                            bufferedMs = maxOf(it.bufferedMs, it.durationMs),
                        ) else it
                    }
                    controlsJob?.cancel()
                } else {
                    _ui.update { current ->
                        if (current.phase == AppPhase.READY && !current.switching) {
                            current.copy(playbackPhase = mapped)
                        } else current
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val current = _ui.value
                if (current.phase != AppPhase.READY || current.switching || current.source == null) return
                if (current.settingsOpen || current.searchOpen) {
                    pendingPlayerError = error
                    _ui.update { it.copy(playbackPhase = PlaybackPhase.ERROR) }
                    return
                }
                handlePlayerError(error)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val current = _ui.value
                if (current.phase != AppPhase.READY || current.source == null || current.switching) return
                val rotated = videoSize.unappliedRotationDegrees % 180 != 0
                val width = if (rotated) videoSize.height else videoSize.width
                val height = if (rotated) videoSize.width else videoSize.height
                if (width <= 0 || height <= 0) return
                val ratio = width.toFloat() * videoSize.pixelWidthHeightRatio / height
                if (ratio.isFinite() && ratio > 0f) {
                    _ui.update {
                        if (it.phase == AppPhase.READY && it.source != null && !it.switching) it.copy(videoAspectRatio = ratio) else it
                    }
                }
            }
        })

        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                val current = _ui.value
                if (current.phase != AppPhase.READY || current.source == null) return
                _ui.update { it.copy(videoDecoder = decoderName, videoHardware = hardwareForDecoder(decoderName)) }
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                if (_ui.value.phase == AppPhase.READY && _ui.value.source != null) {
                    _ui.update { it.copy(audioDecoder = decoderName) }
                }
            }

            override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
                val current = _ui.value
                if (current.phase == AppPhase.READY && current.source != null && !current.switching) {
                    _ui.update { it.copy(frameReady = true) }
                }
            }
        })

        startTicker()
        boot()
    }

    /** Media3 只报告实际启用的解码器名字；系统标志用于确认它是否真的跑在硬件上。 */
    private fun hardwareForDecoder(name: String): Boolean? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val reported = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
                .firstOrNull { it.name.equals(name, ignoreCase = true) }
            if (reported != null) {
                if (reported.isHardwareAccelerated) return true
                if (reported.isSoftwareOnly) return false
            }
        }
        return DecoderClassifier.isHardware(name)
    }

    private fun boot() {
        viewModelScope.launch {
            val loaded = try {
                withContext(Dispatchers.IO) { container.credentials.load() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CredentialUnavailableException) {
                _ui.update {
                    it.copy(
                        phase = AppPhase.SETUP,
                        settings = null,
                        settingsOpen = false,
                        settingsError = e.message ?: "无法读取本机凭据，请重新填写。",
                    )
                }
                return@launch
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        phase = AppPhase.SETUP,
                        settings = null,
                        settingsOpen = false,
                        settingsError = "无法读取本机连接设置：${userMessage(e)}",
                    )
                }
                return@launch
            }
            if (loaded == null) {
                _ui.update { it.copy(phase = AppPhase.SETUP, settingsOpen = false) }
                return@launch
            }
            val normalized = try {
                loaded.normalizedOrThrow()
            } catch (e: IllegalArgumentException) {
                _ui.update {
                    it.copy(
                        phase = AppPhase.SETUP,
                        settings = loaded,
                        settingsOpen = false,
                        settingsError = e.message ?: "已保存的连接设置不完整，请重新填写。",
                    )
                }
                return@launch
            }
            beginSession(normalized)
        }
    }

    private fun beginSession(settings: ConnectionSettings) {
        generation += 1
        val gen = generation
        sessionJob?.cancel()
        advanceJob?.cancel()
        catalogRefreshJob?.cancel()
        catalogRefreshJob = null
        pendingCatalogInstall = null
        searchJob?.cancel()
        searchPickJob?.cancel()
        searchPickJob = null
        actorJob?.cancel()
        actorSwitchJob?.cancel()
        actorSwitchJob = null
        controlsJob?.cancel()
        hintJob?.cancel()
        adjustmentJob?.cancel()
        noticeJob?.cancel()
        embySession = null
        embyIndex = EmbyCatalogIndex(emptyList())
        preparedForCurrent = null
        trail.reset()
        pendingPlayerError = null
        scrubActive = false
        skipAdjustmentHint()
        consecutiveFailures = 0
        catalogItems = emptyList()
        searchIndex = null
        bag.reset(emptyList())
        actorBag = RandomBag()
        actorTrailStart = 0
        player.stop()
        player.clearMediaItems()
        container.activeConnection.value = settings
        val retainedVolumePercent = _ui.value.volumePercent
        // brightness=null 会让 Activity 把窗口亮度还原到系统默认，不写系统亮度设置。
        _ui.value = RoamUiState(
            phase = AppPhase.STARTUP,
            settings = settings,
            startupMessage = "正在打开本机片库…",
            fitMode = container.preferences.fitMode,
            volumePercent = retainedVolumePercent,
        )

        sessionJob = viewModelScope.launch {
            try {
                val cached = withContext(Dispatchers.IO) { container.catalog.load(settings.amaneBaseUrl) }
                if (gen != generation) return@launch
                var storageError: String? = null
                val items = when (cached) {
                    is CatalogLoad.Hit -> {
                        _ui.update {
                            it.copy(catalogFromCache = true, catalogSyncedAtMs = cached.snapshot.syncedAtEpochMs)
                        }
                        cached.snapshot.items
                    }
                    is CatalogLoad.Miss -> {
                        _ui.update {
                            it.copy(
                                startupMessage = "正在读取 Amane 片库…",
                                startupDetail = cached.reason ?: "首次打开会在本机保存一份片库快照。",
                            )
                        }
                        val fetched = api.fetchCatalog(settings) { loaded, total ->
                            if (gen == generation) {
                                _ui.update { current ->
                                    current.copy(
                                        catalogLoaded = loaded,
                                        catalogTotal = total ?: current.catalogTotal,
                                        startupDetail = if (total != null && total > 0) "已翻阅 $loaded / $total 部" else null,
                                    )
                                }
                            }
                        }
                        if (gen != generation) return@launch
                        if (fetched.isEmpty()) {
                            _ui.update {
                                it.copy(
                                    phase = AppPhase.ERROR,
                                    errorKind = ErrorKind.STARTUP,
                                    errorTitle = "片库里还没有可播放的影片",
                                    errorMessage = "Amane 没有返回任何带文件的条目。请先在 Amane 中确认片库与刮削结果。",
                                )
                            }
                            return@launch
                        }
                        // 只在完整遍历并去重后提交；写入失败仍可本次播放，下次再尝试整库读取。
                        val savedAt = withContext(Dispatchers.IO) {
                            try {
                                container.catalog.save(settings.amaneBaseUrl, fetched).syncedAtEpochMs
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                storageError = userMessage(e)
                                null
                            }
                        }
                        if (gen != generation) return@launch
                        _ui.update { current ->
                            current.copy(
                                catalogFromCache = false,
                                catalogSyncedAtMs = savedAt ?: current.catalogSyncedAtMs,
                                catalogRefreshError = storageError?.let { "片库已读取，但没能写入本机缓存：$it。下次启动会重新读取 Amane。" },
                                catalogRefreshMessage = if (savedAt != null) "片库已保存到本机，下次启动会直接读取。" else null,
                            )
                        }
                        fetched
                    }
                }
                if (gen != generation) return@launch
                bag.reset(items)
                _ui.update {
                    it.copy(
                        catalogLoaded = items.size,
                        catalogTotal = items.size,
                        catalogCount = items.size,
                        startupMessage = "正在连接 Emby…",
                        startupDetail = if (it.catalogFromCache) "本机快照 · ${items.size} 部带文件的影片" else "Amane 已找到 ${items.size} 部带文件的影片",
                    )
                }
                // 索引只保存 Amane 已经返回的元数据。构建在手机上进行，不请求第三套服务，也不影响播放取流。
                val localSearchIndex = withContext(Dispatchers.Default) { MovieSearchIndex(items) }
                if (gen != generation) return@launch
                catalogItems = items
                searchIndex = localSearchIndex

                val session = embyApi.authenticate(settings, container.deviceId)
                if (gen != generation) return@launch
                _ui.update { it.copy(startupMessage = "正在读取 Emby 片库…", startupDetail = null) }
                val library = embyApi.fetchLibrary(settings, session)
                if (gen != generation) return@launch
                val index = EmbyCatalogIndex(library)
                if (index.count == 0) {
                    _ui.update {
                        it.copy(
                            phase = AppPhase.ERROR,
                            errorKind = ErrorKind.STARTUP,
                            errorTitle = "没有读到 Emby 的影片文件",
                            errorMessage = "Emby 登录成功，但没有返回带文件路径的影片。请确认这个账号能看到电影，且片库已完成扫描。",
                        )
                    }
                    return@launch
                }
                embySession = session
                embyIndex = index
                _ui.update {
                    it.copy(
                        startupMessage = "正在挑选今晚的第一部…",
                        startupDetail = "Emby 片库索引 ${index.count} 部",
                    )
                }
                val first = prepareNextCandidate(gen)
                if (gen != generation) return@launch
                val firstMovie = first.prepared
                if (firstMovie == null) {
                    _ui.update {
                        it.copy(
                            phase = AppPhase.ERROR,
                            errorKind = ErrorKind.STARTUP,
                            errorTitle = "没能准备任何一部影片",
                            errorMessage = first.failure ?: "读取影片详情或直通播放信息失败。",
                        )
                    }
                    return@launch
                }
                trail.record(firstMovie)
                startPrepared(firstMovie, noticeMessage = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) {
                    _ui.update {
                        it.copy(
                            phase = AppPhase.ERROR,
                            errorKind = ErrorKind.STARTUP,
                            errorTitle = "没能准备好片库",
                            errorMessage = userMessage(e),
                        )
                    }
                }
            }
        }
    }

    /**
     * 只在选中一部影片后取详情：Amane 给出文件路径和介绍，Emby 为该条目协商原片直通。
     * 两套片库必须指向同样路径；不按标题猜配，也不向主机提交转码或播放进度。
     */
    private suspend fun prepareMovie(item: MetadataItem, gen: Int): PreparedMovie? {
        val settings = _ui.value.settings ?: return null
        val detail: MetadataDetailResponse = api.getMetadataDetail(settings, item.id)
        if (gen != generation) return null
        val file = MediaSelection.primaryFile(detail.files) ?: throw IOException("这部影片没有可用的媒体文件。")
        val matched = embyIndex.find(file.path) ?: throw IOException(
            "Emby 片库找不到同路径文件：${shortText(file.path, 160)}。请确认两套软件指向同一份媒体文件。",
        )
        val session = embySession ?: throw IOException("Emby 会话尚未准备好。")
        val playback = embyApi.getPlaybackInfo(settings, session, matched.Id, container.deviceId)
        if (gen != generation) return null
        val direct = EmbyDirectPlay.resolve(settings, playback, matched.Id, container.deviceId)
        return PreparedMovie(
            movie = MovieMapper.describe(item, settings),
            file = file,
            embyItemId = matched.Id,
            embySourceId = direct.mediaSource.Id,
            streamUrl = direct.url,
            actorIds = detail.actorIds,
        )
    }

    private data class CandidateResult(
        val prepared: PreparedMovie?,
        val failure: String?,
        val item: MetadataItem? = null,
    )

    /** 已完整落盘的新片单；若换片正在进行，就等它停稳后再替换内存随机袋。 */
    private data class PendingCatalogInstall(
        val items: List<MetadataItem>,
        val index: MovieSearchIndex,
        val syncedAtMs: Long?,
    )

    /** 仅在当前一轮尚未抽过的候选中按需尝试；失败就继续抽下一个，绝不提前访问下一部。 */
    private suspend fun prepareNextCandidate(gen: Int, pool: RandomBag<MetadataItem> = bag): CandidateResult {
        var lastError: String? = null
        val previous = pool.lastEmitted
        while (gen == generation) {
            val item = pool.next() ?: break
            // 新一轮若只剩刚播完的那一部，不能把它当作“下一部”紧挨着重播。
            if (item == previous) break
            try {
                val prepared = prepareMovie(item, gen) ?: return CandidateResult(null, null)
                return CandidateResult(prepared, null, item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return CandidateResult(null, null)
                // 播不了的候选从整副签里剔除；本轮用尽后仍可继续抽下一个可用轮次，且不破坏首尾不重复。
                pool.discard(item)
                lastError = userMessage(e)
            }
        }
        return CandidateResult(null, if (gen == generation) lastError else null)
    }

    private fun startPrepared(prepared: PreparedMovie, noticeMessage: String? = null, startPositionMs: Long = 0L) {
        val settings = _ui.value.settings ?: return
        val resumeFromMs = startPositionMs.coerceAtLeast(0L)
        pendingPlayerError = null
        scrubActive = false
        preparedForCurrent = prepared
        actorJob?.cancel()
        adjustmentJob?.cancel()
        clearAdjustmentTracking()
        _ui.update {
            it.copy(
                phase = AppPhase.READY,
                movie = prepared.movie,
                source = ActiveSource(),
                switching = false,
                playbackPhase = PlaybackPhase.BUFFERING,
                playIntent = true,
                frameReady = false,
                positionMs = resumeFromMs,
                durationMs = 0L,
                bufferedMs = 0L,
                videoAspectRatio = null,
                hasNextInTrail = trail.canGoForward,
                videoDecoder = null,
                audioDecoder = null,
                videoHardware = null,
                controlsVisible = false,
                scrubbing = false,
                scrubStartMs = null,
                scrubTargetMs = null,
                seekHint = null,
                adjustmentHint = null,
                errorKind = null,
                errorTitle = null,
                errorMessage = null,
                searchOpen = false,
                searchQuery = "",
                searchPending = false,
                searchResults = emptyList(),
                searchTotal = 0,
                searchPickId = null,
                searchError = null,
            )
        }
        if (noticeMessage != null) showNotice(noticeMessage) else {
            noticeJob?.cancel()
            _ui.update { if (it.notice != null) it.copy(notice = null) else it }
        }
        installPendingCatalogIfIdle()
        attachEmby(prepared, settings, resumeFromMs)
        enrichActors(prepared, gen = generation)
    }

    private fun isEmbyOrigin(url: okhttp3.HttpUrl, settings: ConnectionSettings): Boolean {
        val base = settings.embyBaseUrl.toHttpUrl()
        val prefix = base.encodedPath.trimEnd('/')
        return url.scheme == base.scheme && url.host == base.host && url.port == base.port &&
            (url.encodedPath == prefix || url.encodedPath.startsWith("$prefix/"))
    }

    /** Emby 返回的 DirectStreamUrl 就是静态原片，Media3 顺序读取/按 Range 跳转；此处只交给手机解码。 */
    private fun attachEmby(prepared: PreparedMovie, settings: ConnectionSettings, startPositionMs: Long = 0L) {
        val session = embySession
        if (session == null) {
            onMovieUnplayable("Emby 会话已失效，请重新打开设置保存账户。")
            return
        }
        try {
            player.stop()
            player.clearMediaItems()
            val client = playbackBaseClient.newBuilder().addInterceptor { chain ->
                val request = chain.request()
                if (!isEmbyOrigin(request.url, settings)) {
                    throw IOException("已拒绝将 Emby 令牌发送到非同源地址。")
                }
                chain.proceed(request.newBuilder().header("X-Emby-Token", session.accessToken).build())
            }.build()
            val dataSourceFactory = OkHttpDataSource.Factory(client)
            val mediaItem = MediaItem.Builder().setUri(prepared.streamUrl).setMediaId(prepared.embyItemId).build()
            val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
            player.setMediaSource(mediaSource, startPositionMs)
            player.prepare()
            player.playWhenReady = _ui.value.playIntent && isForeground && !_ui.value.settingsOpen && !_ui.value.searchOpen
        } catch (e: Exception) {
            onMovieUnplayable("Emby 直通启动失败：${userMessage(e)}")
        }
    }

    private fun handlePlayerError(error: PlaybackException) {
        val current = _ui.value
        if (current.phase != AppPhase.READY || current.switching) return
        if (current.source == null) return
        onMovieUnplayable("Emby 直通失败：${playbackErrorText(error)}")
    }

    private fun onMovieUnplayable(reason: String) {
        val current = _ui.value
        if (current.phase != AppPhase.READY) return
        scrubActive = false
        // 播不了的那一项不属于可回看的足迹；自动跳过时再从袋里取另一部。
        val actorMode = current.actorName != null
        trail.discardCurrent()
        preparedForCurrent = trail.current?.value.takeUnless { actorMode && trail.currentIndex < actorTrailStart }
        consecutiveFailures += 1
        if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
            controlsJob?.cancel()
            actorBag = RandomBag()
            actorTrailStart = 0
            _ui.update {
                it.copy(
                    phase = AppPhase.ERROR,
                    scrubbing = false,
                    scrubStartMs = null,
                    scrubTargetMs = null,
                    errorKind = ErrorKind.PLAYBACK,
                    errorTitle = "连续几部都没能播放",
                    errorMessage = reason,
                    switching = false,
                    source = null,
                    playIntent = false,
                    controlsVisible = false,
                    playbackPhase = PlaybackPhase.ERROR,
                    frameReady = false,
                    actorName = null,
                )
            }
            return
        }
        advance(automatic = true, failureContext = reason)
    }

    // ---- 手机端片库搜索：Amane 元数据 + Emby 直通，不改动原片 ----

    /** 打开仅检索已下载的 Amane 目录，不发送查询、不新建取流；先暂停当前片并保留它的位置。 */
    fun openSearch() {
        val current = _ui.value
        if (current.phase != AppPhase.READY || current.settingsOpen || current.searchOpen || current.switching ||
            current.source == null || searchIndex == null
        ) return
        controlsJob?.cancel()
        searchJob?.cancel()
        scrubActive = false
        skipAdjustmentHint()
        player.playWhenReady = false
        _ui.update {
            it.copy(
                searchOpen = true,
                searchQuery = "",
                searchPending = false,
                searchResults = emptyList(),
                searchTotal = 0,
                searchPickId = null,
                searchError = null,
                controlsVisible = false,
                scrubbing = false,
                scrubStartMs = null,
                scrubTargetMs = null,
                seekHint = null,
            )
        }
    }

    /** 多词为同时包含；字段归一化、容错与排序都在本机索引完成，不请求 Amane 或 Emby。 */
    fun setSearchQuery(raw: String) {
        val current = _ui.value
        if (!current.searchOpen || current.searchPickId != null) return
        val query = raw.take(MAX_SEARCH_QUERY_LENGTH)
        searchJob?.cancel()
        _ui.update {
            it.copy(
                searchQuery = query,
                searchPending = query.isNotBlank(),
                searchResults = emptyList(),
                searchTotal = 0,
                searchError = null,
            )
        }
        val index = searchIndex ?: return
        if (query.isBlank()) return
        val gen = generation
        searchJob = viewModelScope.launch {
            val outcome = withContext(Dispatchers.Default) { index.search(query, SEARCH_RESULT_LIMIT) }
            if (gen != generation) return@launch
            _ui.update { state ->
                if (state.searchOpen && state.searchPickId == null && state.searchQuery == query) {
                    state.copy(searchPending = false, searchResults = outcome.hits, searchTotal = outcome.total)
                } else state
            }
        }
    }

    /** 只有在这里、用户明确选中后才请求元数据详情与 Emby 直通；失败时仍留在搜索页，原片未动。 */
    fun pickSearchResult(item: MetadataItem) {
        val current = _ui.value
        if (current.phase != AppPhase.READY || !current.searchOpen || current.searchPickId != null) return
        if (current.searchResults.none { it.item.id == item.id }) return
        searchJob?.cancel()
        val gen = generation
        _ui.update { it.copy(searchPickId = item.id, searchError = null) }
        searchPickJob = viewModelScope.launch {
            try {
                val prepared = prepareMovie(item, gen)
                if (prepared == null) return@launch
                if (gen != generation || !_ui.value.searchOpen || _ui.value.searchPickId != item.id) return@launch
                // 手动看过的那部不再排在本轮后面，确保切换后不立刻重复。
                bag.markPlayed(item)
                // 手动选片也是新看的一部：截断当前位置之后的旧去向，但保留之前的足迹供下滑回看。
                trail.rememberPosition(playbackPositionForTrail())
                trail.record(prepared)
                actorBag = RandomBag()
                actorTrailStart = 0
                _ui.update { it.copy(searchPickId = null, actorName = null) }
                searchPickJob = null
                startPrepared(prepared)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation && _ui.value.searchOpen && _ui.value.searchPickId == item.id) {
                    _ui.update { it.copy(searchPickId = null, searchError = "没能播放这部影片：${userMessage(e)}") }
                }
            }
        }
    }

    /** 未选中时返回原片原位置；取片途中关闭则取消这次取片。 */
    fun closeSearch() {
        val current = _ui.value
        if (!current.searchOpen) return
        searchJob?.cancel()
        searchPickJob?.cancel()
        searchPickJob = null
        _ui.update {
            it.copy(
                searchOpen = false,
                searchQuery = "",
                searchPending = false,
                searchResults = emptyList(),
                searchTotal = 0,
                searchPickId = null,
                searchError = null,
            )
        }
        val pending = pendingPlayerError
        pendingPlayerError = null
        if (pending != null) {
            _ui.update { it.copy(playbackPhase = PlaybackPhase.BUFFERING) }
            handlePlayerError(pending)
            return
        }
        if (current.phase == AppPhase.READY && current.playIntent && isForeground && current.source != null &&
            current.playbackPhase != PlaybackPhase.ENDED && current.playbackPhase != PlaybackPhase.ERROR
        ) {
            player.playWhenReady = true
        }
    }

    fun requestNext() {
        val current = _ui.value
        if (current.phase != AppPhase.READY || current.switching || current.settingsOpen || current.searchOpen || current.movie == null) return
        if (trail.canGoForward) {
            consecutiveFailures = 0
            trail.rememberPosition(playbackPositionForTrail())
            val entry = trail.forward() ?: return
            startPrepared(entry.value, startPositionMs = entry.positionMs)
            return
        }
        if (current.actorName != null) {
            if (actorBag.size <= 1) {
                showNotice("这位演员目前只有这一部影片。")
                return
            }
        } else if (bag.size <= 1) {
            showNotice("片库里只有这一部影片。")
            return
        }
        consecutiveFailures = 0
        trail.rememberPosition(playbackPositionForTrail())
        advance(automatic = false, failureContext = null)
    }

    /** 下滑只沿已经看过的足迹退一步；回到旧位置后上滑仍可回到刚才的影片，不必重新随机或取流。 */
    fun requestPrevious() {
        val current = _ui.value
        if (current.phase != AppPhase.READY || current.switching || current.settingsOpen || current.searchOpen || current.movie == null) return
        if (current.actorName != null) {
            if (trail.currentIndex <= actorTrailStart) {
                showNotice("这已经是这位演员随机队列的起点，没有上一部了。")
                return
            }
        } else if (!trail.canGoBack) {
            showNotice("这已经是第一部，没有上一部了。")
            return
        }
        consecutiveFailures = 0
        trail.rememberPosition(playbackPositionForTrail())
        val entry = trail.previous() ?: return
        startPrepared(entry.value, startPositionMs = entry.positionMs)
    }

    /**
     * 点侧栏演员头像：优先换到这位演员的另一部作品并开启专属随机队列。
     * 这里不预取整列作品：只按需协商直通，播不了的候选跳过；若一个都换不了，当前画面与声音不动。
     */
    fun playRandomByActor(rawName: String) {
        val name = rawName.trim()
        val current = _ui.value
        if (name.isEmpty() || current.phase != AppPhase.READY || current.switching || current.settingsOpen ||
            current.searchOpen || current.source == null || current.movie == null || current.actorName == name
        ) return
        val currentMovie = current.movie
        val candidates = ActorCatalog.filmsWithActor(catalogItems, name)
        if (candidates.isEmpty()) {
            showNotice("片库资料里没有 $name 的其他影片。")
            return
        }
        val currentItem = candidates.firstOrNull { it.id == currentMovie.id }
        val currentBelongs = ActorCatalog.hasActor(currentMovie, name)
        if (currentBelongs && candidates.size == 1) {
            val onlyBag = RandomBag<MetadataItem>()
            onlyBag.reset(candidates)
            currentItem?.let { onlyBag.markPlayed(it) }
            actorBag = onlyBag
            trail.discardForward()
            actorTrailStart = trail.currentIndex
            _ui.update { it.copy(actorName = name, hasNextInTrail = trail.canGoForward) }
            showNotice("$name 目前只有这一部影片，已进入演员随机。")
            return
        }

        val before = current
        val gen = generation
        controlsJob?.cancel()
        scrubActive = false
        trail.rememberPosition(playbackPositionForTrail())
        player.playWhenReady = false
        _ui.update {
            it.copy(
                switching = true, source = null, playbackPhase = PlaybackPhase.BUFFERING,
                frameReady = false, controlsVisible = false, scrubbing = false, scrubStartMs = null, scrubTargetMs = null,
                seekHint = null, playIntent = true, videoDecoder = null, audioDecoder = null, videoHardware = null,
                errorKind = null, errorTitle = null, errorMessage = null,
            )
        }
        actorSwitchJob?.cancel()
        actorSwitchJob = viewModelScope.launch {
            try {
                val candidateBag = RandomBag<MetadataItem>()
                candidateBag.reset(candidates)
                if (currentBelongs) currentItem?.let { candidateBag.markPlayed(it) }
                val result = prepareNextCandidate(gen, candidateBag)
                if (gen != generation) return@launch
                val next = result.prepared
                val chosenItem = result.item
                if (next != null && chosenItem != null) {
                    // next() 已把这一部移出本轮；再标记一次让袋记住它是刚刚抽到的影片。
                    candidateBag.markPlayed(chosenItem)
                    actorBag = candidateBag
                    bag.markPlayed(chosenItem)
                    trail.record(next)
                    actorTrailStart = trail.currentIndex
                    _ui.update { it.copy(actorName = name) }
                    startPrepared(next)
                    return@launch
                }
                if (currentBelongs) {
                    // 其他作品都取不到直通源时仍可进入这位演员的队列，当前画面和声音完全不动。
                    // 这次探测已穷尽其余候选；只把确实可播的当前片留在袋中，下一次上滑才不会反复撞坏片。
                    val playableNow = RandomBag<MetadataItem>()
                    playableNow.reset(listOfNotNull(currentItem))
                    currentItem?.let { playableNow.markPlayed(it) }
                    actorBag = playableNow
                    trail.discardForward()
                    actorTrailStart = trail.currentIndex
                    _ui.update {
                        it.copy(
                            switching = false, source = before.source, playbackPhase = before.playbackPhase,
                            frameReady = before.frameReady, videoDecoder = before.videoDecoder,
                            audioDecoder = before.audioDecoder, videoHardware = before.videoHardware,
                            playIntent = before.playIntent, positionMs = safePosition(),
                            durationMs = safeDuration(before.durationMs), bufferedMs = before.bufferedMs,
                            controlsVisible = before.controlsVisible, actorName = name,
                            hasNextInTrail = trail.canGoForward,
                        )
                    }
                    player.playWhenReady = before.playIntent && isForeground && !_ui.value.settingsOpen && !_ui.value.searchOpen
                    installPendingCatalogIfIdle()
                    showNotice("其他作品暂不可直通，已进入 $name 的演员随机。")
                } else {
                    _ui.update { cur ->
                        cur.copy(
                            switching = false, source = before.source, playbackPhase = before.playbackPhase,
                            frameReady = before.frameReady, videoDecoder = before.videoDecoder,
                            audioDecoder = before.audioDecoder, videoHardware = before.videoHardware,
                            playIntent = before.playIntent, positionMs = safePosition(),
                            durationMs = safeDuration(before.durationMs), bufferedMs = before.bufferedMs,
                            controlsVisible = before.controlsVisible,
                        )
                    }
                    player.playWhenReady = before.playIntent && isForeground && !_ui.value.settingsOpen && !_ui.value.searchOpen
                    installPendingCatalogIfIdle()
                    showNotice("没能进入 $name 的演员随机：" + (result.failure ?: "没有可用候选。"))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) {
                    _ui.update { cur ->
                        cur.copy(
                            switching = false, source = before.source, playbackPhase = before.playbackPhase,
                            frameReady = before.frameReady, videoDecoder = before.videoDecoder,
                            audioDecoder = before.audioDecoder, videoHardware = before.videoHardware,
                            playIntent = before.playIntent, positionMs = safePosition(),
                            durationMs = safeDuration(before.durationMs), bufferedMs = before.bufferedMs,
                            controlsVisible = before.controlsVisible,
                        )
                    }
                    player.playWhenReady = before.playIntent && isForeground && !_ui.value.settingsOpen && !_ui.value.searchOpen
                    installPendingCatalogIfIdle()
                    showNotice("没能进入 $name 的演员随机：" + userMessage(e))
                }
            }
        }
    }

    /** 只退出演员限定，不改 MediaItem、不 seek、不重播；下一部按全库随机袋继续。 */
    fun exitActorQueue() {
        val current = _ui.value
        if (current.phase != AppPhase.READY || current.actorName == null || current.switching ||
            current.source == null || current.settingsOpen || current.searchOpen
        ) return
        // 如果是在演员队列中段退出，后面的演员未来不能再当作“全库随机”的结果。
        trail.discardForward()
        actorBag = RandomBag()
        actorTrailStart = 0
        _ui.update { if (it.phase == AppPhase.READY) it.copy(actorName = null, hasNextInTrail = false) else it }
    }


    /** 结束的影片下次回到这里从头放；其余保留离开时的位置。 */
    private fun playbackPositionForTrail(): Long =
        if (_ui.value.playbackPhase == PlaybackPhase.ENDED) 0L else safePosition()

    private fun advance(automatic: Boolean, failureContext: String?) {
        val gen = generation
        val before = _ui.value
        advanceJob?.cancel()
        controlsJob?.cancel()
        scrubActive = false
        player.playWhenReady = false
        _ui.update {
            it.copy(
                switching = true,
                source = null,
                playbackPhase = PlaybackPhase.BUFFERING,
                frameReady = false,
                controlsVisible = false,
                scrubbing = false,
                scrubStartMs = null,
                scrubTargetMs = null,
                seekHint = null,
                playIntent = true,
                videoDecoder = null,
                audioDecoder = null,
                videoHardware = null,
                errorKind = null,
                errorTitle = null,
                errorMessage = null,
            )
        }
        val actorDraw = before.actorName != null
        advanceJob = viewModelScope.launch {
            val result = try {
                prepareNextCandidate(gen, if (actorDraw) actorBag else bag)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CandidateResult(null, userMessage(e))
            }
            if (gen != generation) return@launch
            val next = result.prepared
            if (next != null) {
                if (actorDraw) result.item?.let { bag.markPlayed(it) }
                trail.record(next)
                startPrepared(next)
                return@launch
            }
            val failure = result.failure ?: "没有可用的候选影片。"
            if (automatic) {
                actorBag = RandomBag()
                actorTrailStart = 0
                _ui.update {
                    it.copy(
                        phase = AppPhase.ERROR,
                        errorKind = ErrorKind.PLAYBACK,
                        errorTitle = if (failureContext != null) "这一轮没能找到可播放的下一部" else "没能抽取到可播放的影片",
                        errorMessage = if (failureContext != null) {
                            "上一部没能播放：${short(failureContext)}。\n之后再找也没有可用候选：$failure"
                        } else failure,
                        switching = false,
                        source = null,
                        playIntent = false,
                        controlsVisible = false,
                        playbackPhase = PlaybackPhase.ERROR,
                        frameReady = false,
                        actorName = null,
                    )
                }
                installPendingCatalogIfIdle()
            } else {
                // 手动换片失败仍可看原片：旧 MediaItem 从未被清掉，这里恢复展示并继续原播放意图。
                _ui.update { cur ->
                    cur.copy(
                        switching = false,
                        source = before.source,
                        playbackPhase = before.playbackPhase,
                        frameReady = before.frameReady,
                        videoDecoder = before.videoDecoder,
                        audioDecoder = before.audioDecoder,
                        videoHardware = before.videoHardware,
                        playIntent = before.playIntent,
                        positionMs = safePosition(),
                        durationMs = safeDuration(before.durationMs),
                        bufferedMs = before.bufferedMs,
                        controlsVisible = before.controlsVisible,
                    )
                }
                player.playWhenReady = before.playIntent && isForeground && !_ui.value.settingsOpen && !_ui.value.searchOpen
                installPendingCatalogIfIdle()
                val onlyOne = if (actorDraw) actorBag.size <= 1 else bag.size <= 1
                if (onlyOne) {
                    showNotice(if (actorDraw) "这位演员目前只有这一部影片。" else "片库里只有这一部影片。")
                } else {
                    showNotice("这次没能换到下一部：$failure")
                }
            }
        }
    }

    fun retryStartup() {
        val current = _ui.value
        if (current.phase != AppPhase.ERROR || current.errorKind != ErrorKind.STARTUP) return
        val settings = current.settings
        if (settings == null) {
            _ui.update { it.copy(phase = AppPhase.SETUP, settingsOpen = false) }
        } else {
            beginSession(settings)
        }
    }

    fun retryPlayback() {
        val current = _ui.value
        if (current.phase != AppPhase.ERROR || current.errorKind != ErrorKind.PLAYBACK) return
        if (catalogItems.isEmpty() || embySession == null) {
            beginSession(current.settings ?: return)
            return
        }
        installPendingCatalogIfIdle()
        consecutiveFailures = 0
        bag.reset(catalogItems)
        actorBag = RandomBag()
        actorTrailStart = 0
        trail.reset()
        _ui.update {
            it.copy(
                phase = AppPhase.READY,
                switching = false,
                errorKind = null,
                errorTitle = null,
                errorMessage = null,
                playIntent = true,
                playbackPhase = PlaybackPhase.BUFFERING,
                hasNextInTrail = false,
                videoAspectRatio = null,
                actorName = null,
            )
        }
        advance(automatic = true, failureContext = null)
    }

    fun toggleControls() {
        val current = _ui.value
        if (current.phase != AppPhase.READY || current.source == null || current.switching ||
            current.settingsOpen || current.searchOpen || !current.frameReady
        ) return
        if (current.controlsVisible) {
            controlsJob?.cancel()
            _ui.update { it.copy(controlsVisible = false) }
        } else {
            _ui.update { it.copy(controlsVisible = true) }
            scheduleHideControls()
        }
    }

    fun toggleFullscreen() {
        val current = _ui.value
        if (current.phase != AppPhase.READY || current.source == null || current.switching || current.settingsOpen || current.searchOpen) return
        val enter = !current.fullscreen
        _ui.update { it.copy(fullscreen = enter) }
        // 进入只留影片的全屏后，播放控件也只短暂停留；暂停时保留，免得太安静。
        if (enter && current.controlsVisible && current.playIntent) scheduleHideControls()
    }

    fun togglePlayPause() {
        val current = _ui.value
        if (current.phase != AppPhase.READY || current.source == null || current.switching ||
            current.settingsOpen || current.searchOpen || current.playbackPhase == PlaybackPhase.ERROR
        ) return
        if (current.playbackPhase == PlaybackPhase.ENDED) {
            player.seekTo(0L)
            player.playWhenReady = isForeground && !current.settingsOpen && !current.searchOpen
            _ui.update { it.copy(playIntent = true, playbackPhase = PlaybackPhase.BUFFERING, positionMs = 0L) }
            if (current.controlsVisible) scheduleHideControls()
            return
        }
        val play = !current.playIntent
        player.playWhenReady = play && isForeground && !current.settingsOpen && !current.searchOpen
        _ui.update { it.copy(playIntent = play) }
        if (play) scheduleHideControls() else controlsJob?.cancel()
    }

    fun toggleFit() {
        val current = _ui.value
        if (current.phase != AppPhase.READY) return
        val next = container.preferences.fitMode.toggled()
        container.preferences.fitMode = next
        _ui.update { it.copy(fitMode = next) }
        showNotice(if (next == FitMode.FILL) "铺满画面，边缘可能被裁切。" else "完整画面，保留全部镜头。")
    }

    fun seekBy(seconds: Int) {
        val current = _ui.value
        if (!canSeek(current)) return
        val duration = safeDuration(current.durationMs)
        val origin = player.currentPosition.coerceAtLeast(0L)
        val target = (origin + seconds * 1000L).coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE)
        val wasEnded = current.playbackPhase == PlaybackPhase.ENDED
        player.seekTo(target)
        val resumed = wasEnded && (duration <= 0 || target < duration)
        if (resumed) {
            player.playWhenReady = isForeground && !current.settingsOpen
            _ui.update { it.copy(playbackPhase = PlaybackPhase.BUFFERING, playIntent = true, positionMs = target) }
        } else {
            _ui.update { it.copy(positionMs = target) }
        }
        showSeekHint(formatSeekFeedback(origin, target))
        if (current.controlsVisible) scheduleHideControls()
    }

    private fun canSeek(current: RoamUiState): Boolean =
        current.phase == AppPhase.READY && current.source != null && !current.switching &&
            !current.settingsOpen && !current.searchOpen && player.currentMediaItem != null

    fun startScrubbing(keepControls: Boolean = false) {
        val current = _ui.value
        if (!canSeek(current)) return
        if (!player.isCurrentMediaItemSeekable) {
            showNotice("当前播放流不支持拖动。")
            return
        }
        scrubActive = true
        val origin = player.currentPosition.coerceAtLeast(0L)
        scrubStartMs = origin
        controlsJob?.cancel()
        _ui.update {
            it.copy(
                scrubbing = true,
                scrubStartMs = origin,
                scrubTargetMs = origin,
                controlsVisible = if (keepControls) it.controlsVisible else false,
            )
        }
    }

    /** fraction 是相对画面全宽的水平位移比例；只预览目标，不发 seek 请求。 */
    fun scrubBy(fraction: Float) {
        if (!scrubActive) return
        val current = _ui.value
        val duration = safeDuration(current.durationMs).takeIf { it > 0 } ?: return
        val span = minOf(duration, MAX_SCRUB_SPAN_MS).coerceAtLeast(1L)
        val target = (scrubStartMs + fraction.coerceIn(-1f, 1f) * span).roundToLong().coerceIn(0L, duration)
        _ui.update { if (it.scrubbing) it.copy(scrubTargetMs = target) else it }
    }

    /** 沉浸全屏里按画面上的物理拖动距离定位；与 dp 密度脱钩，1 厘米固定对应 30 秒。 */
    fun scrubByDistance(distancePx: Float, xDpi: Float) {
        if (!scrubActive) return
        val current = _ui.value
        val duration = safeDuration(current.durationMs).takeIf { it > 0 } ?: return
        val target = SeekDrag.targetMs(scrubStartMs, SeekDrag.deltaMs(distancePx, xDpi), duration)
        _ui.update { if (it.scrubbing) it.copy(scrubTargetMs = target) else it }
    }

    /** 进度条是绝对位置映射；画面上的横向手势则用相对位移比例。 */
    fun scrubToFraction(fraction: Float) {
        if (!scrubActive) return
        val current = _ui.value
        val duration = safeDuration(current.durationMs).takeIf { it > 0 } ?: return
        val target = (fraction.coerceIn(0f, 1f) * duration).roundToLong().coerceIn(0L, duration)
        _ui.update { if (it.scrubbing) it.copy(scrubTargetMs = target) else it }
    }

    fun finishScrubbing() {
        if (!scrubActive) return
        scrubActive = false
        val current = _ui.value
        val target = current.scrubTargetMs ?: return
        val origin = current.scrubStartMs ?: scrubStartMs
        val duration = safeDuration(current.durationMs)
        val wasEnded = current.playbackPhase == PlaybackPhase.ENDED
        player.seekTo(target)
        val resumed = wasEnded && (duration <= 0 || target < duration)
        if (resumed) {
            player.playWhenReady = isForeground && !current.settingsOpen
            _ui.update {
                it.copy(
                    scrubbing = false, scrubStartMs = null, scrubTargetMs = null, positionMs = target,
                    playbackPhase = PlaybackPhase.BUFFERING, playIntent = true,
                )
            }
        } else {
            _ui.update { it.copy(scrubbing = false, scrubStartMs = null, scrubTargetMs = null, positionMs = target) }
        }
        showSeekHint(formatSeekFeedback(origin, target))
        if (_ui.value.controlsVisible) scheduleHideControls()
    }

    fun cancelScrubbing() {
        if (!scrubActive) return
        scrubActive = false
        _ui.update { it.copy(scrubbing = false, scrubStartMs = null, scrubTargetMs = null) }
        if (_ui.value.controlsVisible) scheduleHideControls()
    }

    // ---- 播放区域两侧的亮度 / 音量手势 ----

    private fun adjustmentAllowed(): Boolean {
        val current = _ui.value
        return current.phase == AppPhase.READY && current.source != null && !current.switching && !current.settingsOpen && !current.searchOpen
    }

    private fun systemBrightnessPercent(): Int {
        val raw = Settings.System.getInt(getApplication<Application>().contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        return PlaybackAdjustments.brightnessPercent((raw / 255f).coerceIn(0f, 1f))
    }

    private fun clearAdjustmentTracking() {
        brightnessStartPercent = null
        volumeStartPercent = null
        lastVolumePercentApplied = -1
    }

    private fun showAdjustment(kind: AdjustmentKind, progress: Float, label: String) {
        adjustmentSequence += 1
        _ui.update { it.copy(adjustmentHint = AdjustmentHint(adjustmentSequence, kind, progress.coerceIn(0f, 1f), label)) }
    }

    /** 开始左侧亮度手势。只记录起点并显示 HUD；真正修改的是当前 Activity 窗口的 screenBrightness。 */
    fun beginBrightnessAdjustment() {
        if (!adjustmentAllowed()) return
        adjustmentJob?.cancel()
        clearAdjustmentTracking()
        val start = _ui.value.brightness?.let(PlaybackAdjustments::brightnessPercent) ?: systemBrightnessPercent()
        brightnessStartPercent = start
        _ui.update { it.copy(brightness = PlaybackAdjustments.windowBrightness(start)) }
        showAdjustment(AdjustmentKind.BRIGHTNESS, start / 100f, "亮度 $start%")
    }

    /** upwardFraction：以画面高度为单位的向上位移比例；整屏上滑从当前值走到最大。 */
    fun dragBrightness(upwardFraction: Float) {
        val start = brightnessStartPercent ?: return
        val next = PlaybackAdjustments.brightnessPercentAfter(start, upwardFraction)
        _ui.update { it.copy(brightness = PlaybackAdjustments.windowBrightness(next)) }
        showAdjustment(AdjustmentKind.BRIGHTNESS, next / 100f, "亮度 $next%")
    }

    /** 开始右侧音量手势。只改播放器自身音量增益，0%–100% 与系统媒体音量无关。 */
    fun beginVolumeAdjustment() {
        if (!adjustmentAllowed()) return
        adjustmentJob?.cancel()
        clearAdjustmentTracking()
        val start = _ui.value.volumePercent.coerceIn(0, 100)
        volumeStartPercent = start
        lastVolumePercentApplied = start
        showAdjustment(AdjustmentKind.VOLUME, start / 100f, "音量 $start%")
    }

    fun dragVolume(upwardFraction: Float) {
        val start = volumeStartPercent ?: return
        val next = PlaybackAdjustments.volumePercentAfter(start, upwardFraction)
        if (next != lastVolumePercentApplied) {
            player.volume = PlaybackAdjustments.playerVolume(next)
            lastVolumePercentApplied = next
            _ui.update { it.copy(volumePercent = next) }
        }
        showAdjustment(AdjustmentKind.VOLUME, next / 100f, "音量 $next%")
    }

    /** 手指抬起或手势取消：立即结束调节，HUD 留一小段时间让用户看清。 */
    fun endAdjustment() {
        if (brightnessStartPercent == null && volumeStartPercent == null) return
        clearAdjustmentTracking()
        adjustmentJob?.cancel()
        val visibleId = _ui.value.adjustmentHint?.id
        adjustmentJob = viewModelScope.launch {
            delay(850)
            _ui.update { if (it.adjustmentHint?.id == visibleId) it.copy(adjustmentHint = null) else it }
        }
    }

    private fun skipAdjustmentHint() {
        clearAdjustmentTracking()
        if (_ui.value.adjustmentHint != null) _ui.update { it.copy(adjustmentHint = null) }
    }

    // ---- 本机片库快照：手动刷新只改片单与随机袋，不打断当前解压播放 ----

    /** 只有换片停稳后才替换两个随机袋；已取流画面、播放器和放映足迹都不动。 */
    private fun installPendingCatalogIfIdle() {
        if (_ui.value.switching) return
        val pending = pendingCatalogInstall ?: return
        pendingCatalogInstall = null
        catalogItems = pending.items
        searchIndex = pending.index
        val current = _ui.value
        // 刷新开启新一轮：当前片记作本轮已播，下一次全库上滑不会紧挨着重播它。
        bag.reset(pending.items)
        pending.items.firstOrNull { it.id == current.movie?.id }?.let { bag.markPlayed(it) }
        val actorName = current.actorName
        if (actorName == null) {
            actorBag = RandomBag()
        } else {
            val candidates = ActorCatalog.filmsWithActor(pending.items, actorName)
            val freshActorBag = RandomBag<MetadataItem>()
            freshActorBag.reset(candidates)
            val currentItem = pending.items.firstOrNull { it.id == current.movie?.id }
            if (currentItem != null && ActorCatalog.hasActor(current.movie, actorName)) freshActorBag.markPlayed(currentItem)
            actorBag = freshActorBag
        }
        _ui.update {
            it.copy(
                catalogCount = pending.items.size,
                catalogSyncedAtMs = pending.syncedAtMs ?: it.catalogSyncedAtMs,
                catalogFromCache = false,
                catalogRefreshMessage = "已启用刷新后的片库。",
            )
        }
    }

    /** 从 Amane 重新完整读取；成功后先原子落盘再在本机启用，失败则旧片库和当前播放原样保留。 */
    fun refreshCatalog() {
        val current = _ui.value
        val settings = current.settings
        if (!current.settingsOpen || settings == null || current.settingsSaving || current.catalogRefreshing) return
        if (current.phase != AppPhase.READY && current.phase != AppPhase.ERROR) return
        installPendingCatalogIfIdle()
        val gen = generation
        catalogRefreshJob?.cancel()
        _ui.update {
            it.copy(
                catalogRefreshing = true,
                catalogRefreshLoaded = 0,
                catalogRefreshTotal = null,
                catalogRefreshError = null,
                catalogRefreshMessage = null,
            )
        }
        catalogRefreshJob = viewModelScope.launch {
            try {
                val items = api.fetchCatalog(settings) { loaded, total ->
                    if (gen == generation) {
                        _ui.update {
                            it.copy(
                                catalogRefreshLoaded = loaded,
                                catalogRefreshTotal = total ?: it.catalogRefreshTotal,
                            )
                        }
                    }
                }
                if (gen != generation) return@launch
                if (items.isEmpty()) throw IOException("Amane 这次没有返回带文件的影片，已保留原片库。")
                val index = withContext(Dispatchers.Default) { MovieSearchIndex(items) }
                if (gen != generation) return@launch
                var storageError: String? = null
                val savedAt = withContext(Dispatchers.IO) {
                    try {
                        container.catalog.save(settings.amaneBaseUrl, items).syncedAtEpochMs
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        storageError = userMessage(e)
                        null
                    }
                }
                if (gen != generation) return@launch
                val install = PendingCatalogInstall(items, index, savedAt)
                if (_ui.value.switching) {
                    pendingCatalogInstall = install
                    _ui.update {
                        it.copy(
                            catalogRefreshing = false,
                            catalogSyncedAtMs = savedAt ?: it.catalogSyncedAtMs,
                            catalogRefreshError = storageError?.let { "新片库已取回，但没能写入本机：$it。当前换片完成后会在本次使用新片单；下次启动仍读取旧快照。" },
                            catalogRefreshMessage = if (storageError == null) "新片库已保存，将在当前换片完成后启用。" else null,
                        )
                    }
                    if (!_ui.value.settingsOpen) {
                        showNotice(if (storageError == null) "新片库已保存，当前换片完成后启用。" else "新片库已取回但未能保存；换片完成后会在本次使用。")
                    }
                } else {
                    pendingCatalogInstall = install
                    installPendingCatalogIfIdle()
                    _ui.update {
                        it.copy(
                            catalogRefreshing = false,
                            catalogSyncedAtMs = savedAt ?: it.catalogSyncedAtMs,
                            catalogRefreshError = storageError?.let { "新片库已在本次使用，但没能写入本机：$it。下次启动仍读取旧快照。" },
                            catalogRefreshMessage = if (storageError == null) "片库已刷新并保存到本机。" else null,
                        )
                    }
                    if (!_ui.value.settingsOpen) {
                        showNotice(if (storageError == null) "片库已刷新并保存到本机，后续上滑按新片单随机。" else "新片单已在本次使用，但未能写入本机快照。")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) {
                    _ui.update {
                        it.copy(
                            catalogRefreshing = false,
                            catalogRefreshError = "片库刷新失败，仍保留原片库与当前播放：${userMessage(e)}",
                        )
                    }
                    if (!_ui.value.settingsOpen) showNotice("片库刷新失败，原片库与当前播放照常保留。")
                }
            }
        }
    }

    // ---- 设置与生命周期 ----

    fun openSettings() {
        val current = _ui.value
        if (current.settingsOpen || current.settingsSaving || current.searchOpen) return
        if (current.phase == AppPhase.READY && (current.switching || current.source == null)) return
        if (current.phase != AppPhase.READY && current.phase != AppPhase.ERROR) return
        controlsJob?.cancel()
        scrubActive = false
        if (current.phase == AppPhase.READY) player.playWhenReady = false
        _ui.update {
            it.copy(
                settingsOpen = true, settingsError = null, controlsVisible = false,
                scrubbing = false, scrubStartMs = null, scrubTargetMs = null,
            )
        }
    }

    fun closeSettings() {
        val current = _ui.value
        if (!current.settingsOpen || current.settingsSaving) return
        _ui.update { it.copy(settingsOpen = false, settingsError = null) }
        val pending = pendingPlayerError
        pendingPlayerError = null
        if (pending != null) {
            _ui.update { it.copy(playbackPhase = PlaybackPhase.BUFFERING) }
            handlePlayerError(pending)
            return
        }
        if (current.phase == AppPhase.READY && current.playIntent && isForeground && current.source != null &&
            current.playbackPhase != PlaybackPhase.ENDED && current.playbackPhase != PlaybackPhase.ERROR
        ) {
            player.playWhenReady = true
        }
    }

    fun saveSettings(draft: ConnectionSettings) {
        if (_ui.value.settingsSaving) return
        val normalized = try {
            draft.normalizedOrThrow()
        } catch (e: IllegalArgumentException) {
            _ui.update { it.copy(settingsError = e.message ?: "连接设置不完整。") }
            return
        }
        _ui.update { it.copy(settingsSaving = true, settingsError = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { container.credentials.save(normalized) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(settingsSaving = false, settingsError = "保存连接设置失败：${userMessage(e)}") }
                return@launch
            }
            _ui.update { it.copy(settingsSaving = false, settingsOpen = false, settingsError = null) }
            beginSession(normalized)
        }
    }

    fun onForeground() {
        isForeground = true
        val current = _ui.value
        if (current.phase == AppPhase.READY && current.playIntent && current.source != null &&
            !current.settingsOpen && !current.searchOpen && !current.switching &&
            current.playbackPhase != PlaybackPhase.ENDED && current.playbackPhase != PlaybackPhase.ERROR
        ) {
            player.playWhenReady = true
        }
    }

    fun onBackground() {
        isForeground = false
        player.playWhenReady = false
    }

    private fun scheduleHideControls(delayMs: Long = CONTROLS_VISIBLE_MS) {
        controlsJob?.cancel()
        controlsJob = viewModelScope.launch {
            delay(delayMs)
            val current = _ui.value
            if (current.phase == AppPhase.READY && current.controlsVisible && current.playIntent &&
                !current.scrubbing && !current.settingsOpen && !current.searchOpen && current.playbackPhase != PlaybackPhase.ENDED
            ) {
                _ui.update { it.copy(controlsVisible = false) }
            }
        }
    }

    private fun showSeekHint(text: String) {
        hintSequence += 1
        val item = SeekHint(hintSequence, text)
        _ui.update { it.copy(seekHint = item) }
        hintJob?.cancel()
        hintJob = viewModelScope.launch {
            delay(850)
            _ui.update { if (it.seekHint?.id == item.id) it.copy(seekHint = null) else it }
        }
    }

    private fun showNotice(message: String) {
        noticeSequence += 1
        val item = RoamNotice(noticeSequence, message)
        _ui.update { it.copy(notice = item) }
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            delay(3800)
            _ui.update { if (it.notice?.id == item.id) it.copy(notice = null) else it }
        }
    }

    fun dismissNotice(id: Long) {
        _ui.update { if (it.notice?.id == id) it.copy(notice = null) else it }
    }

    private fun startTicker() {
        viewModelScope.launch {
            while (isActive) {
                delay(250)
                val current = _ui.value
                if (current.phase != AppPhase.READY || current.source == null || current.switching || current.settingsOpen || current.searchOpen) continue
                val position = safePosition()
                val duration = safeDuration(current.durationMs)
                val buffered = player.bufferedPosition.coerceAtLeast(0L).let { if (duration > 0) minOf(it, maxOf(duration, position)) else it }
                _ui.update { state ->
                    if (state.phase == AppPhase.READY && state.source != null && !state.switching &&
                        state.movie?.id == current.movie?.id
                    ) {
                        state.copy(positionMs = position, durationMs = duration, bufferedMs = buffered)
                    } else state
                }
                if (player.isPlaying && position >= 15_000L) consecutiveFailures = 0
            }
        }
    }

    private fun safePosition(): Long = player.currentPosition.coerceAtLeast(0L)

    private fun safeDuration(fallback: Long): Long {
        val duration = player.duration
        return if (duration == C.TIME_UNSET || duration <= 0L) fallback else duration
    }

    private fun enrichActors(prepared: PreparedMovie, gen: Int) {
        val base = prepared.movie
        if (base.actors.isEmpty()) return
        val settings = _ui.value.settings ?: return
        val actorIds = prepared.actorIds
        if (actorIds.isEmpty()) return
        val wanted = base.actors.mapNotNull { actor ->
            val id = actorIds[actor.name] ?: return@mapNotNull null
            actor to id
        }.take(MAX_ACTOR_LOOKUPS)
        if (wanted.isEmpty()) return
        actorJob = viewModelScope.launch {
            val enriched = coroutineScope {
                wanted.map { (actor, id) ->
                    async {
                        try {
                            val dto: ActorDto = api.getActor(settings, id)
                            actor.copy(
                                imageUrl = dto.imageUrls.firstNotNullOfOrNull { AssetUrls.resolveActorAvatar(it, settings) },
                                overview = dto.overview?.trim()?.takeIf { it.isNotEmpty() },
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            actor
                        }
                    }
                }.awaitAll()
            }
            if (gen != generation) return@launch
            val current = _ui.value
            if (current.movie?.id != base.id || current.phase != AppPhase.READY) return@launch
            val merged: MovieUi = MovieMapper.withActors(base, enriched)
            _ui.update { it.copy(movie = merged) }
            val selected = preparedForCurrent
            if (selected?.movie?.id == base.id) {
                val updated = selected.copy(movie = merged)
                preparedForCurrent = updated
                // 已看足迹复用同一份取流数据；把补全的演员资料一起写回，回看仍是完整档案。
                trail.replaceCurrent(updated)
            }
        }
    }

    private fun playbackErrorText(error: PlaybackException): String {
        val deepest = generateSequence<Throwable>(error) { it.cause }.last()
        val raw = deepest.message?.takeIf { it.isNotBlank() } ?: error.message?.takeIf { it.isNotBlank() } ?: error.errorCodeName
        return raw.replace(Regex("\\s+"), " ").trim().take(220)
    }

    private fun userMessage(error: Throwable): String {
        val msg = when (error) {
            is AmaneApiException -> error.message
            is SocketTimeoutException -> "连接超时，请检查局域网与目标服务。"
            is ConnectException -> "无法连接目标服务：${compact(error.message)}"
            is UnknownHostException -> "找不到主机：${compact(error.message)}"
            is IllegalArgumentException -> error.message
            else -> compact(error.message ?: error.javaClass.simpleName)
        }
        return (msg ?: "操作失败（${error.javaClass.simpleName}）").trim().take(260)
    }

    private fun compact(value: String?): String =
        value?.replace(Regex("\\s+"), " ")?.trim()?.take(220) ?: ""

    private fun short(value: String): String = compact(value).take(140).ifEmpty { "未知错误" }

    private fun shortText(value: String, max: Int): String = value.replace(Regex("\\s+"), " ").trim().take(max)

    override fun onCleared() {
        try {
            player.stop()
            player.release()
        } catch (_: Exception) {
            // 释放阶段的异常不再影响已经关闭的界面。
        }
        super.onCleared()
    }

    private companion object {
        const val MAX_CONSECUTIVE_FAILURES = 3
        const val MAX_SCRUB_SPAN_MS = 600_000L
        const val CONTROLS_VISIBLE_MS = 4500L
        const val MAX_ACTOR_LOOKUPS = 12
    }
}
