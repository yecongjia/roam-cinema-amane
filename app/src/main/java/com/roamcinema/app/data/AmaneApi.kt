package com.roamcinema.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class AmaneApiException(val status: Int, message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Amane 的只读客户端。这个类只有 GET；不会触达任何写接口，也不会把 Token 放进 URL。
 * 所有方法都在 IO 上执行，调用方可以直接在主线程的协程中调用。
 */
class AmaneApi(private val client: OkHttpClient, private val json: Json) {

    suspend fun fetchCatalog(
        settings: ConnectionSettings,
        onProgress: (loaded: Int, total: Int?) -> Unit = { _, _ -> },
    ): List<MetadataItem> = withContext(Dispatchers.IO) {
        val unique = LinkedHashMap<Int, MetadataItem>()
        var offset = 0
        onProgress(0, null)
        while (true) {
            ensureActive()
            val pageUrl = apiUrl(settings, "api", "metadata").newBuilder()
                .addQueryParameter("has_files", "true")
                .addQueryParameter("limit", PAGE_SIZE.toString())
                .addQueryParameter("offset", offset.toString())
                .addQueryParameter("sort_by", "created_at")
                .addQueryParameter("order", "asc")
                .build()
            val page = decode(execute(get(settings, pageUrl)), MetadataListResponse.serializer())
            if (page.total < 0) throw AmaneApiException(0, "Amane 返回了无效的片库总数。")
            page.items.forEach { unique.putIfAbsent(it.id, it) }
            onProgress(unique.size, page.total)
            if (page.items.isEmpty()) break
            offset += page.items.size
            if (offset >= page.total) break
            if (offset > MAX_CATALOG_ITEMS) throw AmaneApiException(0, "片库分页超出合理范围，已停止读取。")
        }
        unique.values.toList()
    }

    suspend fun getMetadataDetail(settings: ConnectionSettings, metadataId: Int): MetadataDetailResponse =
        withContext(Dispatchers.IO) {
            val url = apiUrl(settings, "api", "metadata", metadataId.toString())
            decode(execute(get(settings, url)), MetadataDetailResponse.serializer())
        }

    suspend fun getActor(settings: ConnectionSettings, actorId: Int): ActorDto = withContext(Dispatchers.IO) {
        val url = apiUrl(settings, "api", "actors", actorId.toString())
        decode(execute(get(settings, url)), ActorDto.serializer())
    }


    private fun apiUrl(settings: ConnectionSettings, vararg pathSegments: String): HttpUrl {
        val builder = settings.amaneBaseUrl.toHttpUrl().newBuilder()
        pathSegments.forEach { builder.addPathSegment(it) }
        return builder.build()
    }

    private fun get(settings: ConnectionSettings, url: HttpUrl): Request =
        Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer ${settings.amaneToken}")
            .header("Accept", "application/json")
            .build()

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw AmaneApiException(response.code, httpErrorMessage(response.code, errorDetail(body)))
            return body
        }
    }

    private fun <T> decode(text: String, deserializer: DeserializationStrategy<T>): T {
        return try {
            json.decodeFromString(deserializer, text)
        } catch (e: SerializationException) {
            throw AmaneApiException(0, "Amane 响应的数据结构与预期不符，请确认服务版本。", e)
        } catch (e: IllegalArgumentException) {
            throw AmaneApiException(0, "Amane 响应的数据结构与预期不符，请确认服务版本。", e)
        }
    }

    private fun errorDetail(body: String): String? {
        if (body.isBlank() || body.length > MAX_ERROR_BODY) return null
        return try {
            val detail = (json.parseToJsonElement(body) as? JsonObject)?.get("detail") ?: return null
            val text = when (detail) {
                is JsonPrimitive -> detail.contentOrNull
                is JsonArray -> detail.mapNotNull { entry ->
                    (entry as? JsonObject)?.get("msg")?.let { (it as? JsonPrimitive)?.contentOrNull }
                }.joinToString("；")
                else -> null
            }
            text?.trim()?.takeIf { it.isNotEmpty() }?.take(240)
        } catch (e: Exception) {
            null
        }
    }

    private fun httpErrorMessage(code: Int, detail: String?): String {
        val base = when (code) {
            401 -> "Amane 鉴权失败（401），请检查 API Token"
            403 -> "Amane 拒绝访问（403）"
            404 -> "Amane 找不到请求的资源（404）"
            422 -> "Amane 不接受这次查询的参数（422）"
            in 300..399 -> "Amane 返回了重定向（$code），请确认填写的是最终服务根地址"
            in 500..599 -> "Amane 服务出错（$code）"
            else -> "Amane 返回 HTTP $code"
        }
        return if (detail.isNullOrBlank()) base else "$base：$detail"
    }

    private companion object {
        const val PAGE_SIZE = 200
        const val MAX_CATALOG_ITEMS = 1_000_000
        const val MAX_ERROR_BODY = 16_384
    }
}
