package com.roamcinema.app.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class ActorUi(
    val name: String,
    val imageUrl: String? = null,
    val overview: String? = null,
)

/** 播放页和侧栏使用的展示模型；只读片库的快照，不回传 Amane。 */
data class MovieUi(
    val id: Int,
    val code: String,
    val title: String,
    val description: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val galleryUrls: List<String> = emptyList(),
    val studio: String? = null,
    val release: String? = null,
    val runtimeMinutes: Int? = null,
    val score: Double? = null,
    val tags: List<String> = emptyList(),
    val series: String? = null,
    val directors: List<String> = emptyList(),
    val actors: List<ActorUi> = emptyList(),
    val isVr: Boolean = false,
)

/** 只在图片地址与已配置的 Amane 同源时附加鉴权；其余外站图片地址保持原样。 */
object AssetUrls {
    private val loopback = setOf("localhost", "127.0.0.1", "::1", "[::1]")

    fun resolve(raw: String?, settings: ConnectionSettings): String? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val base = settings.amaneBaseUrl.toHttpUrlOrNull() ?: return null
        if (value.startsWith("//")) {
            val absolute = "https:$value"
            val parsed = absolute.toHttpUrlOrNull() ?: return null
            return if (parsed.host.lowercase() in loopback && parsed.port == base.port) {
                base.newBuilder().encodedPath(parsed.encodedPath).encodedQuery(parsed.encodedQuery)
                    .encodedFragment(parsed.encodedFragment).build().toString()
            } else {
                absolute
            }
        }
        if (value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)) {
            val parsed = value.toHttpUrlOrNull() ?: return null
            return if (parsed.host.lowercase() in loopback && parsed.port == base.port) {
                base.newBuilder().encodedPath(parsed.encodedPath).encodedQuery(parsed.encodedQuery)
                    .encodedFragment(parsed.encodedFragment).build().toString()
            } else {
                value
            }
        }
        return base.toString().trimEnd('/') + "/" + value.trimStart('/')
    }

    fun isSameOrigin(url: String, settings: ConnectionSettings): Boolean {
        val target = url.toHttpUrlOrNull() ?: return false
        val base = settings.amaneBaseUrl.toHttpUrlOrNull() ?: return false
        return target.scheme == base.scheme && target.host.equals(base.host, ignoreCase = true) && target.port == base.port
    }

    /**
     * 演员头图来自外站时经 Amane 自己的图片代理取回，避免外站防盗链或 CORS 导致灰占位。
     * 同源或相对资源仍直连；代理目标只放在 Amane 的同源查询参数中，Bearer 只由图片拦截器发往 Amane。
     */
    fun resolveActorAvatar(raw: String?, settings: ConnectionSettings): String? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val absoluteHttp = value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)
        if (!absoluteHttp) return resolve(value, settings)
        val resolved = resolve(value, settings) ?: return null
        if (isSameOrigin(resolved, settings)) return resolved
        val base = settings.amaneBaseUrl.toHttpUrlOrNull() ?: return null
        return base.newBuilder()
            .addPathSegments("api/resources/proxy")
            .addQueryParameter("url", value)
            .build()
            .toString()
    }

    fun collectStrings(element: JsonElement?, into: MutableList<String>) {
        when (element) {
            is JsonPrimitive -> if (element.isString) element.content.trim().takeIf { it.isNotEmpty() }?.let(into::add)
            is JsonArray -> element.forEach { collectStrings(it, into) }
            is JsonObject -> element.values.forEach { collectStrings(it, into) }
            else -> Unit
        }
    }
}

object MovieMapper {
    private fun clean(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() }

    fun displayTitle(item: MetadataItem): String = clean(item.title) ?: clean(item.number) ?: "未命名作品 #${item.id}"

    fun describe(item: MetadataItem, settings: ConnectionSettings): MovieUi {
        val posters = (item.posterUrls + listOfNotNull(item.posterUrl)).mapNotNull { AssetUrls.resolve(it, settings) }.distinct()
        val art = mutableListOf<String>()
        art.addAll(item.extrafanart)
        AssetUrls.collectStrings(item.extrafanartUrls, art)
        val gallery = art.mapNotNull { AssetUrls.resolve(it, settings) }.distinct()
        val backdrop = gallery.firstOrNull() ?: item.thumbUrls.firstNotNullOfOrNull { AssetUrls.resolve(it, settings) }
            ?: AssetUrls.resolve(item.thumbUrl, settings)
        return MovieUi(
            id = item.id,
            code = clean(item.number).orEmpty(),
            title = displayTitle(item),
            description = clean(item.plot).orEmpty(),
            posterUrl = posters.firstOrNull(),
            backdropUrl = backdrop,
            galleryUrls = gallery,
            studio = clean(item.studio),
            release = clean(item.release),
            runtimeMinutes = item.runtime,
            score = item.score,
            tags = item.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            series = clean(item.series),
            directors = item.directors.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            actors = item.actors.map { ActorUi(name = it) },
            isVr = item.vr,
        )
    }

    /** 用详情请求补齐演员头像/简介与剧照；演员 API 对个别失败采用可缺省展示，不阻断播放。 */
    fun withActors(base: MovieUi, actors: List<ActorUi>): MovieUi = base.copy(actors = actors)
}
