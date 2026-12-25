package com.roamcinema.app.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Amane 在漫游里只剩只读路径：片单、单条详情、演员；没有播放入口。 */
class AmaneApiTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private class Fixture(handler: (RecordedRequest) -> MockResponse) : AutoCloseable {
        val server = MockWebServer()
        init {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = handler(request)
            }
            server.start()
        }
        fun baseUrl(): String = server.url("/").newBuilder().host("127.0.0.1").build().toString().trimEnd('/')
        fun settings(token: String = "api-token") = ConnectionSettings(amaneBaseUrl = baseUrl(), amaneToken = token)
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

    private fun api(): AmaneApi = AmaneApi(
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .connectTimeout(3, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS).build(),
        json,
    )

    private fun expectApiError(block: suspend () -> Unit): AmaneApiException {
        try { runBlocking { block() } } catch (e: AmaneApiException) { return e }
        throw AssertionError("Expected AmaneApiException")
    }

    private fun RecordedRequest.path(): String = requestUrl!!.encodedPath
    private fun RecordedRequest.query(name: String): String? = requestUrl!!.queryParameter(name)

    @Test
    fun fetchCatalogPaginatesWithGetBearerAndDeduplicatesIds() {
        withServer({ exchange ->
            val offset = exchange.query("offset")?.toIntOrNull() ?: -1
            val ids = when {
                offset == 0 && exchange.query("limit") == "200" -> (1..200).toList()
                offset == 200 && exchange.query("limit") == "200" -> (201..206).toList()
                else -> emptyList()
            }
            val items = ids.joinToString(",") { """{"id":$it,"number":"N-$it","unknown_field":{"x":1}}""" }
            reply(body = """{"items":[$items],"total":206,"ignored":"yes"}""")
        }) { fixture ->
            val progress = mutableListOf<Pair<Int, Int?>>()
            val result = runBlocking { api().fetchCatalog(fixture.settings()) { loaded, total -> progress.add(loaded to total) } }
            assertEquals(206, result.size)
            assertEquals((1..206).toList(), result.map { it.id })
            assertEquals("N-17", result[16].number)
            assertEquals(listOf(0 to null, 200 to 206, 206 to 206), progress)
            val requests = fixture.recorded()
            assertEquals(2, requests.size)
            for (request in requests) {
                assertEquals("GET", request.method)
                assertEquals("/api/metadata", request.path())
                assertEquals("Bearer api-token", request.headers["Authorization"])
                assertEquals("application/json", request.headers["Accept"])
                assertEquals("true", request.query("has_files"))
                assertEquals("created_at", request.query("sort_by"))
                assertEquals("asc", request.query("order"))
                assertFalse(request.path().contains("api-token"))
            }
            assertEquals(listOf("0", "200"), requests.map { it.query("offset") })
        }
    }

    @Test
    fun readsOnlyMetadataAndActorsWithGetBearer() {
        withServer({ request ->
            when (request.path()) {
                "/api/metadata/42" -> reply(body = """{"metadata":{"id":42,"title":"夜航","number":"ABC-001","poster_url":"/api/resources/p.jpg","future_field":123},"files":[{"id":88,"library_id":3,"path":"D:\\Media\\a.mp4","size":1234,"codec":"hevc","status":"scraped","metadata_id":42,"future_field":true}],"actor_ids":{"演员甲":7},"ignored":{"x":1}}""")
                "/api/actors/7" -> reply(body = """{"id":7,"name":"演员甲","overview":"简介","image_urls":["/api/resources/a.jpg"],"unknown":false}""")
                else -> reply(404, """{"detail":"missing"}""")
            }
        }) { fixture ->
            val api = api()
            val settings = fixture.settings()
            runBlocking {
                val detail = api.getMetadataDetail(settings, 42)
                assertEquals(42, detail.metadata.id)
                assertEquals("夜航", detail.metadata.title)
                assertEquals("/api/resources/p.jpg", detail.metadata.posterUrl)
                assertEquals("D:\\Media\\a.mp4", detail.files.single().path)
                assertEquals(1234L, detail.files.single().size)
                assertEquals("hevc", detail.files.single().codec)
                assertEquals(7, detail.actorIds["演员甲"])
                val actor = api.getActor(settings, 7)
                assertEquals("演员甲", actor.name)
                assertEquals(listOf("/api/resources/a.jpg"), actor.imageUrls)
            }
            val requests = fixture.recorded()
            assertEquals(listOf("/api/metadata/42", "/api/actors/7"), requests.map { it.path() })
            assertTrue(requests.all { it.method == "GET" && it.headers["Authorization"] == "Bearer api-token" })
            assertTrue(requests.none { it.requestUrl!!.encodedPath.startsWith("/api/playback") })
        }
    }

    @Test
    fun surfaces401WithoutLeakingTokenOrFollowingRedirects() {
        withServer({ request ->
            if (request.headers["Authorization"] == "Bearer wrong-token") reply(401, """{"detail":"token expired"}""")
            else when (request.path()) {
                "/api/metadata/42" -> reply(302, "", mapOf("Location" to "http://evil.example.org/collect"))
                "/api/actors/7" -> reply(body = """{"id":"not-an-int"}""")
                "/api/metadata" -> reply(502, """{"detail":[{"msg":"上游不可用"}]}""")
                else -> reply(404, "{}")
            }
        }) { fixture ->
            val api = api()
            val unauthorized = expectApiError { api.fetchCatalog(fixture.settings("wrong-token")) }
            assertEquals(401, unauthorized.status)
            assertTrue(unauthorized.message.orEmpty().contains("Token"))
            assertTrue(unauthorized.message.orEmpty().contains("token expired"))
            assertFalse(unauthorized.message.orEmpty().contains("wrong-token"))
            val good = fixture.settings()
            assertEquals(302, expectApiError { api.getMetadataDetail(good, 42) }.status)
            assertTrue(expectApiError { api.getMetadataDetail(good, 42) }.message.orEmpty().contains("重定向"))
            val badShape = expectApiError { api.getActor(good, 7) }
            assertEquals(0, badShape.status)
            assertTrue(badShape.message.orEmpty().contains("数据结构"))
            val hostError = expectApiError { api.fetchCatalog(good) }
            assertEquals(502, hostError.status)
            assertTrue(hostError.message.orEmpty().contains("502"))
            assertTrue(hostError.message.orEmpty().contains("上游不可用"))
            val requests = fixture.recorded()
            assertEquals(2, requests.count { it.path() == "/api/metadata/42" })
            assertTrue(requests.none { it.requestUrl!!.encodedPath == "/collect" })
        }
    }

    @Test
    fun brokenCatalogJsonBecomesReadableDataError() {
        withServer({ reply(body = """{"items":"expected-array","total":2}""") }) { fixture ->
            val error = expectApiError { api().fetchCatalog(fixture.settings()) }
            assertEquals(0, error.status)
            assertTrue(error.message.orEmpty().contains("数据结构"))
            assertEquals(1, fixture.recorded().size)
        }
    }
}