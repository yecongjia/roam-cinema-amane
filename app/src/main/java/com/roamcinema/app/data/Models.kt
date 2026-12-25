package com.roamcinema.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Amane 的只读响应模型。只声明漫游真正会用到的字段，服务端新增字段会被 Json 配置忽略。 */
@Serializable
data class MetadataListResponse(
    val items: List<MetadataItem> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class MetadataItem(
    val id: Int,
    val number: String = "",
    @SerialName("content_type") val contentType: String = "",
    val title: String? = null,
    val actors: List<String> = emptyList(),
    val studio: String? = null,
    val publisher: String? = null,
    val release: String? = null,
    val runtime: Int? = null,
    val tags: List<String> = emptyList(),
    val series: String? = null,
    val plot: String? = null,
    val directors: List<String> = emptyList(),
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("thumb_url") val thumbUrl: String? = null,
    @SerialName("trailer_url") val trailerUrl: String? = null,
    val extrafanart: List<String> = emptyList(),
    val score: Double? = null,
    val vr: Boolean = false,
    @SerialName("poster_urls") val posterUrls: List<String> = emptyList(),
    @SerialName("thumb_urls") val thumbUrls: List<String> = emptyList(),
    @SerialName("trailer_urls") val trailerUrls: List<String> = emptyList(),
    @SerialName("extrafanart_urls") val extrafanartUrls: JsonElement? = null,
    val scores: Map<String, Double> = emptyMap(),
    @SerialName("file_count") val fileCount: Int = 0,
    @SerialName("is_favorite") val isFavorite: Boolean? = null,
)

@Serializable
data class MediaFileDto(
    val id: Int,
    @SerialName("library_id") val libraryId: Int = 0,
    val path: String,
    val size: Long? = null,
    val duration: Double? = null,
    val codec: String? = null,
    val status: String = "",
    @SerialName("has_subtitle") val hasSubtitle: Boolean = false,
    val definition: String? = null,
    @SerialName("metadata_id") val metadataId: Int? = null,
)

@Serializable
data class MetadataDetailResponse(
    val metadata: MetadataItem,
    val files: List<MediaFileDto> = emptyList(),
    @SerialName("actor_ids") val actorIds: Map<String, Int> = emptyMap(),
)

@Serializable
data class ActorDto(
    val id: Int = 0,
    val name: String = "",
    val overview: String? = null,
    @SerialName("image_urls") val imageUrls: List<String> = emptyList(),
    val birthday: String? = null,
)

/** Emby 只负责播片；这些字段以 Emby 4.x OpenAPI 与真实公开元数据响应为准。 */
@Serializable
data class EmbyAuthRequest(val Username: String, val Pw: String)

@Serializable
data class EmbyUser(val Id: String = "", val Name: String = "")

@Serializable
data class EmbyAuthResult(
    val User: EmbyUser? = null,
    val AccessToken: String = "",
    val ServerId: String = "",
)

@Serializable
data class EmbyItemDto(
    val Id: String = "",
    val Name: String = "",
    val Path: String? = null,
    val Type: String = "",
)

@Serializable
data class EmbyItemsResponse(
    val Items: List<EmbyItemDto> = emptyList(),
    val TotalRecordCount: Int = 0,
)

@Serializable
data class EmbyPlaybackRequest(
    val Id: String,
    val UserId: String,
    val EnableDirectPlay: Boolean,
    val EnableDirectStream: Boolean,
    val EnableTranscoding: Boolean,
)

@Serializable
data class EmbyPlaybackInfo(
    val MediaSources: List<EmbyMediaSource> = emptyList(),
    val PlaySessionId: String = "",
    val ErrorCode: String? = null,
)

@Serializable
data class EmbyMediaSource(
    val Id: String = "",
    val Path: String? = null,
    val Container: String? = null,
    val Name: String? = null,
    val Size: Long? = null,
    val SupportsDirectPlay: Boolean = false,
    val SupportsDirectStream: Boolean = false,
    val SupportsTranscoding: Boolean = false,
    val DirectStreamUrl: String? = null,
    val TranscodingUrl: String? = null,
    val RunTimeTicks: Long? = null,
)
