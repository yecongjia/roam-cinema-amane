package com.roamcinema.app.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class EmbyApiTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private class Fixture(handler: (RecordedRequest) -> MockResponse) : AutoCloseable {
        val server = MockWebServer()
        init {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = handler(request)
            }
            server.start()
        }
        fun settings() = ConnectionSettings(
            amaneBaseUrl = "http://127.0.0.1:18000", amaneToken = "fake-amane-token",
            embyBaseUrl = server.url("/emby").toString(),
            embyUsername = "alice", embyPassword = "fake-password",
        ).normalizedOrThrow()
        fun recorded(): List<RecordedRequest> {
            val requests = mutableListOf<RecordedRequest>()
            while (true) requests.add(server.takeRequest(100, TimeUnit.MILLISECONDS) ?: break)
            return requests
        }
        override fun close() = server.shutdown()
    }

    private fun withServer(handler: (RecordedRequest) -> MockResponse, block: (Fixture) -> Unit) {
        val fixture = Fixture(handler)
        try { block(fixture) } finally { fixture.close() }
    }

    private fun reply(status: Int = 200, body: String, headers: Map<String, String> = emptyMap()): MockResponse =
        MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json; charset=utf-8").setBody(body).apply {
            for ((name, value) in headers) setHeader(name, value)
        }

    private fun api(): EmbyApi = EmbyApi(
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .connectTimeout(3, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS).build(),
        json,
    )

    private fun expectApiError(block: suspend () -> Unit): EmbyApiException {
        try { runBlocking { block() } } catch (e: EmbyApiException) { return e }
        throw AssertionError("Expected EmbyApiException")
    }

    @Test
    fun authenticatePublishesOnlyClientIdentityAndReturnsSession() {
        withServer({ reply(body = """{"User":{"Id":"user-7","Name":"alice"},"AccessToken":"access-123","ServerId":"server-1","unknown":true}""") }) { fixture ->
            val session = runBlocking { api().authenticate(fixture.settings(), "roam-device") }
            assertEquals("user-7", session.userId)
            assertEquals("access-123", session.accessToken)
            assertFalse(session.toString().contains("access-123"))
            assertTrue(session.toString().contains("redacted"))
            val request = fixture.recorded().single()
            assertEquals("POST", request.method)
            assertEquals("/emby/Users/AuthenticateByName", request.requestUrl!!.encodedPath)
            assertNull(request.requestUrl!!.query)
            assertEquals(EmbyApi.clientAuthorization("roam-device"), request.getHeader("X-Emby-Authorization"))
            assertTrue(request.getHeader("X-Emby-Authorization").orEmpty().contains("Client=\"RoamCinema\""))
            assertNull(request.getHeader("X-Emby-Token"))
            assertNull(request.getHeader("Authorization"))
            val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertEquals("alice", body["Username"]!!.jsonPrimitive.content)
            assertEquals("fake-password", body["Pw"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun clientAuthorizationStripsQuotesBackslashesAndControlCharacters() {
        val header = EmbyApi.clientAuthorization("dev\"ice\\x\nnext", "2.0.0")
        assertEquals("Emby Client=\"RoamCinema\", Device=\"Android\", DeviceId=\"devicexnext\", Version=\"2.0.0\"", header)
    }

    @Test
    fun fetchLibraryPaginatesMoviesAndVideosWithTokenHeaderOnly() {
        withServer({ request ->
            when (request.requestUrl!!.queryParameter("StartIndex")) {
                "0" -> reply(body = """{"Items":[{"Id":"one","Name":"一","Path":"D:/Media/one.mp4","Type":"Movie"},{"Id":"two","Name":"二","Path":"D:/Media/two.mkv","Type":"Movie"}],"TotalRecordCount":3}""")
                "2" -> reply(body = """{"Items":[{"Id":"two","Name":"二","Path":"D:/Media/two.mkv","Type":"Movie"},{"Id":"three","Name":"三","Path":"D:/Media/three.mkv","Type":"Video"}],"TotalRecordCount":3}""")
                else -> reply(500, "{}")
            }
        }) { fixture ->
            val session = EmbySession("user-7", "access-123")
            val items = runBlocking { api().fetchLibrary(fixture.settings(), session) }
            assertEquals(listOf("one", "two", "three"), items.map { it.Id })
            assertEquals("D:/Media/one.mp4", items[0].Path)
            assertEquals("Movie", items[0].Type)
            val requests = fixture.recorded()
            assertEquals(2, requests.size)
            assertEquals(listOf("0", "2"), requests.map { it.requestUrl!!.queryParameter("StartIndex") })
            for (request in requests) {
                assertEquals("GET", request.method)
                assertEquals("/emby/Users/user-7/Items", request.requestUrl!!.encodedPath)
                assertEquals("access-123", request.getHeader("X-Emby-Token"))
                assertEquals("application/json", request.getHeader("Accept"))
                assertNull(request.getHeader("Authorization"))
                assertEquals("true", request.requestUrl!!.queryParameter("Recursive"))
                assertEquals("Movie,Video", request.requestUrl!!.queryParameter("IncludeItemTypes"))
                assertEquals("Path", request.requestUrl!!.queryParameter("Fields"))
                assertEquals("500", request.requestUrl!!.queryParameter("Limit"))
                assertEquals("false", request.requestUrl!!.queryParameter("EnableImages"))
                assertEquals("false", request.requestUrl!!.queryParameter("EnableUserData"))
                assertEquals("SortName", request.requestUrl!!.queryParameter("SortBy"))
                assertEquals("Ascending", request.requestUrl!!.queryParameter("SortOrder"))
                assertNull(request.requestUrl!!.queryParameter("api_key"))
                assertFalse(request.requestUrl.toString().contains("access-123"))
            }
        }
    }

    @Test
    fun playbackInfoNegotiatesDirectPlayOnlyAndUsesEmbyTokenHeader() {
        withServer({ reply(body = """{"MediaSources":[{"Id":"ms-1","Path":"D:/Media/a.mkv","Container":"mkv","Name":"原片","SupportsDirectPlay":true,"SupportsDirectStream":true,"SupportsTranscoding":true,"DirectStreamUrl":"/emby/Videos/item-42/stream?Static=true","TranscodingUrl":"/emby/Videos/item-42/transcode","RunTimeTicks":1234567890}],"PlaySessionId":"ps-42","unknown":1}""") }) { fixture ->
            val session = EmbySession("user-7", "access-123")
            val info = runBlocking { api().getPlaybackInfo(fixture.settings(), session, "item-42", "roam-device") }
            assertEquals("ps-42", info.PlaySessionId)
            assertNull(info.ErrorCode)
            val source = info.MediaSources.single()
            assertEquals("ms-1", source.Id)
            assertTrue(source.SupportsDirectPlay)
            assertEquals("/emby/Videos/item-42/stream?Static=true", source.DirectStreamUrl)
            assertEquals(1234567890L, source.RunTimeTicks)
            val request = fixture.recorded().single()
            assertEquals("POST", request.method)
            assertEquals("/emby/Items/item-42/PlaybackInfo", request.requestUrl!!.encodedPath)
            assertNull(request.requestUrl!!.query)
            assertEquals("access-123", request.getHeader("X-Emby-Token"))
            assertEquals("application/json", request.getHeader("Accept"))
            assertFalse(request.requestUrl.toString().contains("access-123"))
            val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertEquals("item-42", body["Id"]!!.jsonPrimitive.content)
            assertEquals("user-7", body["UserId"]!!.jsonPrimitive.content)
            assertTrue(body["EnableDirectPlay"]!!.jsonPrimitive.boolean)
            assertTrue(body["EnableDirectStream"]!!.jsonPrimitive.boolean)
            assertFalse(body["EnableTranscoding"]!!.jsonPrimitive.boolean)
            assertEquals(setOf("Id", "UserId", "EnableDirectPlay", "EnableDirectStream", "EnableTranscoding"), body.keys)
        }
    }

    @Test
    fun surfacesAuthPermissionAndTransportErrorsWithoutFollowingRedirects() {
        withServer({ reply(401, "{}") }) { fixture ->
            val login = expectApiError { api().authenticate(fixture.settings(), "roam-device") }
            assertEquals(401, login.status)
            assertTrue(login.message.orEmpty().contains("用户名或密码不正确"))
            val library = expectApiError { api().fetchLibrary(fixture.settings(), EmbySession("user-7", "hidden-token-123")) }
            assertEquals(401, library.status)
            assertTrue(library.message.orEmpty().contains("登录已失效"))
            assertFalse(library.message.orEmpty().contains("hidden-token-123"))
        }
        withServer({ reply(403, "{}") }) { fixture ->
            val denied = expectApiError { api().getPlaybackInfo(fixture.settings(), EmbySession("user-7", "token"), "item-42", "device") }
            assertEquals(403, denied.status)
            assertTrue(denied.message.orEmpty().contains("权限"))
        }
        withServer({ reply(404, "{}") }) { fixture ->
            val missing = expectApiError { api().getPlaybackInfo(fixture.settings(), EmbySession("user-7", "token"), "item-42", "device") }
            assertEquals(404, missing.status)
            assertTrue(missing.message.orEmpty().contains("找不到这部影片"))
        }
        withServer({ reply(302, "", mapOf("Location" to "http://127.0.0.1:1/collect")) }) { fixture ->
            val redirect = expectApiError { api().authenticate(fixture.settings(), "roam-device") }
            assertEquals(302, redirect.status)
            assertTrue(redirect.message.orEmpty().contains("不跟随重定向"))
            assertEquals(1, fixture.recorded().size)
        }
    }

    @Test
    fun rejectsMissingLoginFieldsAndMalformedResponsesAsDataErrors() {
        withServer({ request ->
            if (request.requestUrl!!.encodedPath.endsWith("AuthenticateByName")) reply(body = """{"AccessToken":"  "}""")
            else reply(body = """{"Items":"expected-array"}""")
        }) { fixture ->
            val missing = expectApiError { api().authenticate(fixture.settings(), "roam-device") }
            assertEquals(0, missing.status)
            assertTrue(missing.message.orEmpty().contains("缺少用户或访问令牌"))
            val malformed = expectApiError { api().fetchLibrary(fixture.settings(), EmbySession("user-7", "token")) }
            assertEquals(0, malformed.status)
            assertTrue(malformed.message.orEmpty().contains("数据结构"))
        }
    }
}
