package com.roamcinema.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class EmbyApiException(val status: Int, message: String, cause: Throwable? = null) : IOException(message, cause)

/** 仅保存在本次登录后的内存里；toString 脱敏，不写入日志或磁盘。 */
data class EmbySession(val userId: String, val accessToken: String) {
    override fun toString(): String = "EmbySession(userId=$userId, accessToken=<redacted>)"
}

/**
 * Emby 的视频链路客户端。登录获取短期会话后读取影片索引，再为某一部影片协商直通播放。
 * 不调用进度上报、收藏、删除或转码接口；口令只放在请求头，不拼进 URL。
 */
class EmbyApi(private val client: OkHttpClient, private val json: Json) {

    suspend fun authenticate(settings: ConnectionSettings, deviceId: String): EmbySession = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(EmbyAuthRequest.serializer(), EmbyAuthRequest(settings.embyUsername, settings.embyPassword))
        val request = Request.Builder()
            .url(embyUrl(settings, "Users", "AuthenticateByName"))
            .header("X-Emby-Authorization", clientAuthorization(deviceId))
            .header("Accept", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val result = decode(execute(request, Operation.LOGIN), EmbyAuthResult.serializer())
        val userId = result.User?.Id?.trim().orEmpty()
        val token = result.AccessToken.trim()
        if (userId.isEmpty() || token.isEmpty()) throw EmbyApiException(0, "Emby 登录响应缺少用户或访问令牌，请确认服务版本。")
        EmbySession(userId, token)
    }

    /** Recursive Movie,Video 全量索引只用于让 Amane 的文件路径找到 Emby 的条目。 */
    suspend fun fetchLibrary(settings: ConnectionSettings, session: EmbySession): List<EmbyItemDto> = withContext(Dispatchers.IO) {
        val unique = LinkedHashMap<String, EmbyItemDto>()
        var offset = 0
        while (true) {
            ensureActive()
            val pageUrl = embyUrl(settings, "Users", session.userId, "Items").newBuilder()
                .addQueryParameter("Recursive", "true")
                .addQueryParameter("IncludeItemTypes", "Movie,Video")
                .addQueryParameter("Fields", "Path")
                .addQueryParameter("StartIndex", offset.toString())
                .addQueryParameter("Limit", PAGE_SIZE.toString())
                .addQueryParameter("EnableImages", "false")
                .addQueryParameter("EnableUserData", "false")
                .addQueryParameter("SortBy", "SortName")
                .addQueryParameter("SortOrder", "Ascending")
                .build()
            val page = decode(execute(get(settings, session, pageUrl), Operation.LIBRARY), EmbyItemsResponse.serializer())
            if (page.Items.isEmpty()) break
            page.Items.forEach { if (it.Id.isNotBlank()) unique.putIfAbsent(it.Id, it) }
            offset += page.Items.size
            if (page.TotalRecordCount > 0 && offset >= page.TotalRecordCount) break
            if (offset > MAX_CATALOG_ITEMS) throw EmbyApiException(0, "Emby 片库分页超出合理范围，已停止读取。")
        }
        unique.values.toList()
    }

    suspend fun getPlaybackInfo(settings: ConnectionSettings, session: EmbySession, itemId: String, deviceId: String): EmbyPlaybackInfo =
        withContext(Dispatchers.IO) {
            val requestBody = EmbyPlaybackRequest(
                Id = itemId,
                UserId = session.userId,
                EnableDirectPlay = true,
                EnableDirectStream = true,
                EnableTranscoding = false,
            )
            val payload = json.encodeToString(EmbyPlaybackRequest.serializer(), requestBody)
            val url = embyUrl(settings, "Items", itemId, "PlaybackInfo")
            val request = Request.Builder()
                .url(url)
                .header("X-Emby-Token", session.accessToken)
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            decode(execute(request, Operation.PLAYBACK), EmbyPlaybackInfo.serializer())
        }

    /** 录制/直播/插件等路径都不可信；只允许同源、同 /emby 服务路径的地址。 */
    private fun embyUrl(settings: ConnectionSettings, vararg pathSegments: String): HttpUrl {
        val builder = settings.embyBaseUrl.toHttpUrl().newBuilder()
        pathSegments.forEach { builder.addPathSegment(it) }
        return builder.build()
    }

    private fun get(settings: ConnectionSettings, session: EmbySession, url: HttpUrl): Request = Request.Builder()
        .url(url)
        .header("X-Emby-Token", session.accessToken)
        .header("Accept", "application/json")
        .get()
        .build()

    private fun execute(request: Request, operation: Operation): String {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw EmbyApiException(response.code, httpErrorMessage(response.code, operation))
            return body
        }
    }

    private fun <T> decode(text: String, deserializer: DeserializationStrategy<T>): T = try {
        json.decodeFromString(deserializer, text)
    } catch (e: SerializationException) {
        throw EmbyApiException(0, "Emby 响应的数据结构与预期不符，请确认服务版本。", e)
    } catch (e: IllegalArgumentException) {
        throw EmbyApiException(0, "Emby 响应的数据结构与预期不符，请确认服务版本。", e)
    }

    private fun httpErrorMessage(code: Int, operation: Operation): String = when (code) {
        401 -> if (operation == Operation.LOGIN) "Emby 用户名或密码不正确（401）。"
            else "Emby 登录已失效（401），请打开连接设置重新保存账号和密码。"
        403 -> "Emby 拒绝这次请求（403），请确认账号有查看该影片的权限。"
        404 -> if (operation == Operation.PLAYBACK) "Emby 找不到这部影片（404），可能片库尚未完成扫描。"
            else "Emby 找不到请求的资源（404），请确认地址以 /emby 结尾、服务正在运行。"
        in 300..399 -> "Emby 返回了重定向（$code），请确认填写的是最终服务地址；漫游不跟随重定向。"
        in 500..599 -> "Emby 服务出错（$code）。"
        else -> "Emby 返回 HTTP $code。"
    }

    private enum class Operation { LOGIN, LIBRARY, PLAYBACK }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val PAGE_SIZE = 500
        private const val MAX_CATALOG_ITEMS = 1_000_000

        /** 只含客户端身份，不含 Token；Token 只在登录成功后放到 X-Emby-Token 头。 */
        fun clientAuthorization(deviceId: String, version: String = com.roamcinema.app.BuildConfig.VERSION_NAME): String =
            "Emby Client=\"RoamCinema\", Device=\"Android\", DeviceId=\"${headerSafe(deviceId)}\", Version=\"${headerSafe(version)}\""

        private fun headerSafe(value: String): String = value.filterNot { it == '"' || it == '\\' || it.isISOControl() }.take(96)
    }
}
