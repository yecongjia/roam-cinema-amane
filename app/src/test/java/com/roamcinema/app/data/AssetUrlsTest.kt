package com.roamcinema.app.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssetUrlsTest {
    private val settings = ConnectionSettings(amaneToken = "must-not-leak")

    @Test
    fun resolvesRelativeResourcesAgainstAmane() {
        assertEquals(
            "http://192.0.2.2:18000/api/resources/abc",
            AssetUrls.resolve("/api/resources/abc", settings),
        )
        assertEquals(
            "http://192.0.2.2:18000/api/resources/abc?size=small",
            AssetUrls.resolve("api/resources/abc?size=small", settings),
        )
        assertNull(AssetUrls.resolve(null, settings))
        assertNull(AssetUrls.resolve("   ", settings))
        assertNull(AssetUrls.resolve("://broken", settings.copy(amaneBaseUrl = "not a url")))
    }

    @Test
    fun rewritesLoopbackServedImagesToTheConfiguredLanOrigin() {
        assertEquals(
            "http://192.0.2.2:18000/api/resources/pic.jpg?w=120",
            AssetUrls.resolve("http://localhost:18000/api/resources/pic.jpg?w=120", settings),
        )
        assertEquals(
            "http://192.0.2.2:18000/api/resources/pic.jpg",
            AssetUrls.resolve("https://127.0.0.1:18000/api/resources/pic.jpg", settings),
        )
        // 不同端口不是同一台服务，保持原地址。
        assertEquals(
            "http://localhost:18001/api/resources/pic.jpg",
            AssetUrls.resolve("http://localhost:18001/api/resources/pic.jpg", settings),
        )
        val secure = settings.copy(amaneBaseUrl = "https://192.0.2.2:9000/")
        assertEquals(
            "https://192.0.2.2:9000/api/resources/pic.jpg",
            AssetUrls.resolve("http://localhost:9000/api/resources/pic.jpg", secure),
        )
    }

    @Test
    fun leavesExternalImagesUntouched() {
        assertEquals(
            "https://cdn.example.com/poster.jpg?token=cdn-only",
            AssetUrls.resolve("https://cdn.example.com/poster.jpg?token=cdn-only", settings),
        )
        assertEquals(
            "https://images.example.org/a.jpg",
            AssetUrls.resolve("//images.example.org/a.jpg", settings),
        )
        assertFalse(AssetUrls.isSameOrigin("https://cdn.example.com/poster.jpg", settings))
    }

    @Test
    fun actorAvatarsUseAmaneProxyForExternalImages() {
        val remote = "https://cdn.example.com/cast/a-01.jpg?token=cdn-only&size=large"
        val proxied = AssetUrls.resolveActorAvatar(remote, settings)!!
        assertEquals("http://192.0.2.2:18000/api/resources/proxy?url=" + java.net.URLEncoder.encode(remote, "UTF-8"), proxied)
        assertTrue(AssetUrls.isSameOrigin(proxied, settings))
        assertFalse(proxied.contains("must-not-leak"))
    }

    @Test
    fun actorAvatarsKeepLocalAndRelativeImagesDirect() {
        assertEquals(
            "http://192.0.2.2:18000/api/resources/avatar.jpg",
            AssetUrls.resolveActorAvatar("  /api/resources/avatar.jpg  ", settings),
        )
        assertEquals(
            "http://192.0.2.2:18000/api/resources/avatar.jpg",
            AssetUrls.resolveActorAvatar("http://localhost:18000/api/resources/avatar.jpg", settings),
        )
        assertEquals(
            "http://192.0.2.2:18000/api/resources/avatar.jpg",
            AssetUrls.resolveActorAvatar("http://192.0.2.2:18000/api/resources/avatar.jpg", settings),
        )
        assertNull(AssetUrls.resolveActorAvatar("  ", settings))
        assertNull(AssetUrls.resolveActorAvatar("http://bad host/avatar.jpg", settings))
    }

    @Test
    fun sameOriginMeansSchemeHostAndPortMatch() {
        assertTrue(AssetUrls.isSameOrigin("http://192.0.2.2:18000/api/resources/abc", settings))
        assertTrue(AssetUrls.isSameOrigin("HTTP://192.0.2.2:18000/api/resources/abc", settings))
        assertFalse(AssetUrls.isSameOrigin("https://192.0.2.2:18000/api/resources/abc", settings))
        assertFalse(AssetUrls.isSameOrigin("http://192.0.2.2:18001/api/resources/abc", settings))
        assertFalse(AssetUrls.isSameOrigin("http://192.0.2.3:18000/api/resources/abc", settings))
        assertFalse(AssetUrls.isSameOrigin("http://localhost:18000/api/resources/abc", settings))
        assertFalse(AssetUrls.isSameOrigin("/api/resources/abc", settings))
        assertFalse(AssetUrls.isSameOrigin("not a url", settings))
    }

    @Test
    fun collectsNestedImageStringsOnly() {
        val element = Json.parseToJsonElement(
            """{"a":[" /one.jpg ",""," /two.jpg ",5,true,null],"b":{"c":"/three.jpg"},"d":{"deep":["/one.jpg"]}}""",
        )
        val into = mutableListOf<String>()
        AssetUrls.collectStrings(element, into)
        assertEquals(listOf("/one.jpg", "/two.jpg", "/three.jpg", "/one.jpg"), into)
        val none = mutableListOf<String>()
        AssetUrls.collectStrings(null, none)
        assertTrue(none.isEmpty())
    }
}
