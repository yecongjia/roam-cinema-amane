package com.roamcinema.app.domain

import com.roamcinema.app.data.ConnectionSettings
import com.roamcinema.app.data.EmbyItemDto
import com.roamcinema.app.data.EmbyMediaSource
import com.roamcinema.app.data.EmbyPlaybackInfo
import com.roamcinema.app.data.MediaFileDto
import com.roamcinema.app.data.MovieUi
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.text.Normalizer
import java.util.Locale

enum class SourceOrigin { EMBY_DIRECT }

/** 真正交给 ExoPlayer 的来源：Emby 负责定位、鉴权与送流，手机只做解码显示。 */
data class ActiveSource(val origin: SourceOrigin = SourceOrigin.EMBY_DIRECT) {
    val headline: String get() = "Emby 直通"
    val caption: String get() = "由 Emby 取流 · 手机端解码"
}

/** 从 Amane 只读取得元数据，并把主文件对应到 Emby 的条目与直通地址。 */
data class PreparedMovie(
    val movie: MovieUi,
    val file: MediaFileDto,
    val embyItemId: String,
    val embySourceId: String,
    val streamUrl: String,
    val actorIds: Map<String, Int> = emptyMap(),
)

data class RoamNotice(val id: Long, val message: String)

data class SeekHint(val id: Long, val text: String)

enum class AppPhase { STARTUP, READY, ERROR, SETUP }

enum class ErrorKind { STARTUP, PLAYBACK }

enum class PlaybackPhase { IDLE, BUFFERING, READY, ENDED, ERROR }

/** 往返两套服务时只统一分隔符、大小写与 Unicode 表示，不猜文件名或去匹配别的影片。 */
fun normalizeMediaPath(raw: String): String {
    val unified = Normalizer.normalize(raw.trim(), Normalizer.Form.NFC).replace('\\', '/').trimEnd('/')
    return unified.replace(Regex("/+"), "/").lowercase(Locale.ROOT)
}

/** Emby 的片库索引。Amane 的一个文件路径只对应 Emby 返回同路径的条目。 */
class EmbyCatalogIndex(items: List<EmbyItemDto>) {
    private val byPath: Map<String, EmbyItemDto> = buildMap {
        for (item in items) {
            val path = item.Path?.takeIf { it.isNotBlank() } ?: continue
            if (item.Id.isBlank()) continue
            val key = normalizeMediaPath(path)
            if (key.isNotEmpty()) putIfAbsent(key, item)
        }
    }

    val count: Int get() = byPath.size

    fun find(path: String): EmbyItemDto? = byPath[normalizeMediaPath(path)]
}

class PlaybackPlanException(message: String) : IOException(message)

data class DirectPlaySelection(val mediaSource: EmbyMediaSource, val url: String)

object EmbyDirectPlay {
    private val secretQueryNames = setOf("api_key", "x-emby-token", "x-mediabrowser-token")

    /**
     * 只接受 Emby 自己声明 SupportsDirectPlay 的媒体源，绝不从 TranscodingUrl 取流。
     * 返回的地址属于配置的 Emby 根路径；任何查询里的口令均移除，改为请求头鉴权。
     */
    fun resolve(settings: ConnectionSettings, playback: EmbyPlaybackInfo, itemId: String, deviceId: String): DirectPlaySelection {
        playback.ErrorCode?.takeIf { it.isNotBlank() }?.let { code ->
            val explanation = when (code) {
                "NotAllowed" -> "Emby 不允许这个账户播放该影片"
                "NoCompatibleStream" -> "Emby 没有可直接播放的可用流"
                "RateLimitExceeded" -> "Emby 暂时限制了播放请求"
                else -> "Emby 返回了播放错误 $code"
            }
            throw PlaybackPlanException("$explanation，漫游不会回退到转码。")
        }
        val source = playback.MediaSources.firstOrNull { it.SupportsDirectPlay && it.Id.isNotBlank() }
            ?: throw PlaybackPlanException("Emby 没有提供原片直通，可能需要转码；漫游不会让主机转码，请核对 Emby 对此片的支持情况。")
        val raw = source.DirectStreamUrl?.trim().orEmpty()
        val resolved = if (raw.isNotEmpty()) {
            val base = settings.embyBaseUrl.toHttpUrl()
            val baseDir = base.newBuilder().encodedPath(base.encodedPath.trimEnd('/') + "/").build()
            baseDir.resolve(raw) ?: throw PlaybackPlanException("Emby 返回的直通地址无法解析。")
        } else {
            settings.embyBaseUrl.toHttpUrl().newBuilder()
                .addPathSegment("Videos").addPathSegment(itemId).addPathSegment("stream")
                .addQueryParameter("static", "true")
                .addQueryParameter("MediaSourceId", source.Id)
                .addQueryParameter("DeviceId", deviceId)
                .apply {
                    if (playback.PlaySessionId.isNotBlank()) addQueryParameter("PlaySessionId", playback.PlaySessionId)
                    if (!source.Container.isNullOrBlank()) addQueryParameter("Container", source.Container)
                }
                .build()
        }
        val configured = settings.embyBaseUrl.toHttpUrl()
        if (resolved.scheme != configured.scheme || resolved.host != configured.host || resolved.port != configured.port) {
            throw PlaybackPlanException("Emby 返回了非同源直通地址，已拒绝以防泄露访问令牌。")
        }
        val apiRoot = configured.encodedPath.trimEnd('/')
        if (resolved.encodedPath != apiRoot && !resolved.encodedPath.startsWith("$apiRoot/")) {
            throw PlaybackPlanException("Emby 返回的直通地址不在配置的服务路径下，已拒绝。")
        }
        val cleanBuilder = resolved.newBuilder().fragment(null)
        resolved.queryParameterNames.filter { it.lowercase(Locale.ROOT) in secretQueryNames }.forEach(cleanBuilder::removeAllQueryParameters)
        return DirectPlaySelection(source, cleanBuilder.build().toString())
    }
}

object MediaSelection {
    /** 同一条目有多个版本时取体积最大的可用文件；只用于有序号且带路径的 Amane 文件。 */
    fun primaryFile(files: List<MediaFileDto>): MediaFileDto? = files
        .filter { file -> file.path.isNotBlank() && (file.size == null || file.size > 0L) }
        .maxWithOrNull(compareBy<MediaFileDto> { it.size ?: -1L }.thenBy { it.id })
}

object DecoderClassifier {
    /**
     * Android 10 以下没有逐个解码器的官方硬件标记，只能识别常见厂商前缀。
     * 不认识的名字返回 null，由界面标为待确认，不冒充硬解。
     */
    private val knownHardwarePrefixes = listOf(
        "c2.qti.", "c2.mediatek.", "c2.mtk.", "c2.exynos.", "c2.samsung.", "c2.sec.",
        "c2.nvidia.", "c2.intel.", "c2.amlogic.", "c2.rockchip.",
        "omx.qcom.", "omx.exynos.", "omx.mtk.", "omx.mediatek.", "omx.samsung.", "omx.sec.",
        "omx.nvidia.", "omx.intel.", "omx.amlogic.", "omx.allwinner.", "omx.rockchip.",
    )

    /** 旧系统的回退判断；Android 10+ 的最终标注由系统 MediaCodecInfo 的硬件标志决定。 */
    fun isHardware(name: String?): Boolean? {
        val decoder = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            decoder.startsWith("c2.android.") || decoder.startsWith("omx.google.") -> false
            decoder.contains("software") || decoder.contains("ffmpeg") -> false
            knownHardwarePrefixes.any(decoder::startsWith) -> true
            else -> null
        }
    }
}
