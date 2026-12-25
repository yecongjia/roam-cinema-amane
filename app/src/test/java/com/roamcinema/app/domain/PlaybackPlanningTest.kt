package com.roamcinema.app.domain

import com.roamcinema.app.data.ConnectionSettings
import com.roamcinema.app.data.EmbyItemDto
import com.roamcinema.app.data.EmbyMediaSource
import com.roamcinema.app.data.EmbyPlaybackInfo
import com.roamcinema.app.data.MediaFileDto
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPlanningTest {
    private fun file(id: Int, path: String = "D:\\Media\\" + id + ".mkv", size: Long? = 1000L) =
        MediaFileDto(id = id, path = path, size = size)

    private fun settings() = ConnectionSettings(
        amaneBaseUrl = "http://192.0.2.2:18000",
        amaneToken = "test-token",
        embyBaseUrl = "http://192.0.2.2:8096",
        embyUsername = "tester",
        embyPassword = "test-password",
    ).normalizedOrThrow()

    private fun directSource(
        id: String = "ms1",
        directPlay: Boolean = true,
        directStream: Boolean = true,
        url: String? = null,
    ) = EmbyMediaSource(
        Id = id, Path = "D:\\Media\\movie.mkv", Container = "mkv",
        SupportsDirectPlay = directPlay, SupportsDirectStream = directStream,
        SupportsTranscoding = true, DirectStreamUrl = url, TranscodingUrl = "/emby/Videos/x/transcode",
    )

    private fun info(vararg sources: EmbyMediaSource, error: String? = null) =
        EmbyPlaybackInfo(MediaSources = sources.toList(), PlaySessionId = "ps-9", ErrorCode = error)

    private fun planError(block: () -> Unit): PlaybackPlanException {
        try { block() } catch (e: PlaybackPlanException) { return e }
        throw AssertionError("Expected PlaybackPlanException")
    }

    @Test
    fun primaryFilePicksLargestPlayableCandidate() {
        val files = listOf(file(1, size = 100), file(2, size = 500), file(3, size = 500), file(4, path = "   ", size = 99999), file(5, size = 0), file(6, size = -1))
        assertEquals(3, MediaSelection.primaryFile(files)!!.id)
        assertEquals(2, MediaSelection.primaryFile(listOf(file(1, size = null), file(2, size = 1)))!!.id)
        assertEquals(4, MediaSelection.primaryFile(listOf(file(4, size = null)))!!.id)
        assertNull(MediaSelection.primaryFile(emptyList()))
        assertNull(MediaSelection.primaryFile(listOf(file(1, path = ""), file(2, path = "  "), file(3, size = 0), file(4, size = null, path = ""))))
    }

    @Test
    fun mediaPathsMatchAcrossAmaneAndEmbyWithoutGuessing() {
        assertEquals("d:/media/movie/标题.mp4", normalizeMediaPath("  D:\\Media\\Movie\u002f\u002f标题.mp4/  "))
        val composed = "D:\\Media\\Café.mp4"
        val decomposed = "d:/media/Cafe\u0301.mp4"
        assertEquals(normalizeMediaPath(composed), normalizeMediaPath(decomposed))
        val index = EmbyCatalogIndex(listOf(
            EmbyItemDto(Id = "emby-1", Name = "甲", Path = "D:\\Media\\电影\\One.MP4", Type = "Movie"),
            EmbyItemDto(Id = "emby-2", Name = "乙", Path = "D:\\Media\\电影\\二.mkv", Type = "Movie"),
            EmbyItemDto(Id = "duplicate-must-not-win", Name = "重", Path = "D:\\Media\\电影\\One.MP4", Type = "Movie"),
            EmbyItemDto(Id = "no-path", Path = " "),
            EmbyItemDto(Id = "", Path = "D:\\Media\\empty-id.mp4"),
        ))
        assertEquals(2, index.count)
        assertEquals("emby-1", index.find("d:/media/电影/one.mp4")!!.Id)
        assertEquals("emby-2", index.find("D:\\Media\\电影//二.mkv")!!.Id)
        assertNull(index.find("D:\\Media\\电影\\其他.mkv"))
        assertNull(index.find("One.MP4"))
        assertNull(index.find(""))
    }

    @Test
    fun directPlayUsesSameOriginEmbyUrlAndRemovesQuerySecrets() {
        val raw = "/emby/Videos/item42/stream?Static=true&MediaSourceId=ms1&PlaySessionId=ps1&api_key=SECRET&X-Emby-Token=OTHER&x-mediabrowser-token=THIRD#frag"
        val selected = EmbyDirectPlay.resolve(settings(), info(directSource("ms1", url = raw)), "item42", "roam-test")
        assertEquals("ms1", selected.mediaSource.Id)
        val url = selected.url.toHttpUrl()
        assertEquals("http", url.scheme)
        assertEquals("192.0.2.2", url.host)
        assertEquals(8096, url.port)
        assertEquals("/emby/Videos/item42/stream", url.encodedPath)
        assertEquals("true", url.queryParameter("Static"))
        assertEquals("ms1", url.queryParameter("MediaSourceId"))
        assertEquals("ps1", url.queryParameter("PlaySessionId"))
        assertNull(url.queryParameter("api_key"))
        assertNull(url.queryParameter("X-Emby-Token"))
        assertNull(url.queryParameter("x-mediabrowser-token"))
        assertNull(url.fragment)
        for (secret in listOf("SECRET", "OTHER", "THIRD")) assertFalse(selected.url.contains(secret))
    }

    @Test
    fun directPlayFallsBackToStaticStreamUrlOnlyForAnEligibleEmbySource() {
        val selected = EmbyDirectPlay.resolve(
            settings(),
            info(directSource("bad", directPlay = false, url = "/emby/Videos/item42/stream?api_key=leak"), directSource("ms/mkv", url = null)),
            "item/42", "roam-test",
        )
        assertEquals("ms/mkv", selected.mediaSource.Id)
        val url = selected.url.toHttpUrl()
        assertEquals("/emby/Videos/item%2F42/stream", url.encodedPath)
        assertEquals("true", url.queryParameter("static"))
        assertEquals("ms/mkv", url.queryParameter("MediaSourceId"))
        assertEquals("roam-test", url.queryParameter("DeviceId"))
        assertEquals("ps-9", url.queryParameter("PlaySessionId"))
        assertEquals("mkv", url.queryParameter("Container"))
        assertEquals(setOf("static", "MediaSourceId", "DeviceId", "PlaySessionId", "Container"), url.queryParameterNames)
    }

    @Test
    fun directPlayRejectsTranscodeOnlyOffersAndEmbyErrorCodes() {
        val transcodeOnly = info(directSource(directPlay = false, directStream = true, url = "/emby/Videos/x/stream"))
        val noDirect = planError { EmbyDirectPlay.resolve(settings(), transcodeOnly, "item", "device") }
        assertTrue(noDirect.message.orEmpty().contains("不会让主机转码"))
        val blankId = planError { EmbyDirectPlay.resolve(settings(), info(directSource(id = " ")), "item", "device") }
        assertTrue(blankId.message.orEmpty().contains("不会让主机转码"))
        val empty = planError { EmbyDirectPlay.resolve(settings(), info(), "item", "device") }
        assertTrue(empty.message.orEmpty().contains("没有提供原片直通"))
        val code = planError { EmbyDirectPlay.resolve(settings(), info(directSource(), error = "NoCompatibleStream"), "item", "device") }
        assertTrue(code.message.orEmpty().contains("没有可直接播放的可用流"))
        assertTrue(code.message.orEmpty().contains("不会回退到转码"))
        assertTrue(planError { EmbyDirectPlay.resolve(settings(), info(directSource(), error = "NotAllowed"), "item", "device") }.message.orEmpty().contains("不允许"))
    }

    @Test
    fun directPlayRejectsDifferentOriginSchemePortOrPath() {
        val sameOriginFailures = listOf(
            "http://evil.lan:8096/emby/Videos/x/stream?api_key=SECRET",
            "https://192.0.2.2:8096/emby/Videos/x/stream",
            "http://192.0.2.2:8097/emby/Videos/x/stream",
            "//evil.lan/emby/Videos/x/stream",
        )
        for (url in sameOriginFailures) {
            val error = planError { EmbyDirectPlay.resolve(settings(), info(directSource(url = url)), "item", "device") }
            assertTrue(url, error.message.orEmpty().contains("非同源"))
            assertFalse(error.message.orEmpty().contains("SECRET"))
        }
        for (url in listOf("http://192.0.2.2:8096/Videos/x/stream", "/other/Videos/x/stream", "/embyx/Videos/x/stream")) {
            val error = planError { EmbyDirectPlay.resolve(settings(), info(directSource(url = url)), "item", "device") }
            assertTrue(url, error.message.orEmpty().contains("不在配置的服务路径下"))
        }
    }

    @Test
    fun sourceLabelsOnlyDescribeEmbyDirectPlay() {
        val source = ActiveSource(SourceOrigin.EMBY_DIRECT)
        assertEquals("Emby 直通", source.headline)
        assertEquals("由 Emby 取流 · 手机端解码", source.caption)
        assertEquals(listOf(SourceOrigin.EMBY_DIRECT), SourceOrigin.entries)
    }

    @Test
    fun decoderHeuristicsRecognizeSoftwareAndKnownVendorHardwareOnly() {
        assertNull(DecoderClassifier.isHardware(null))
        assertEquals(null, DecoderClassifier.isHardware("   "))
        assertEquals(false, DecoderClassifier.isHardware("c2.android.avc.decoder"))
        assertEquals(false, DecoderClassifier.isHardware("OMX.google.hevc.decoder"))
        assertEquals(false, DecoderClassifier.isHardware("software.avc.decoder"))
        assertEquals(true, DecoderClassifier.isHardware("c2.qti.avc.decoder"))
        assertEquals(true, DecoderClassifier.isHardware("OMX.qcom.video.decoder.hevc"))
        assertEquals(true, DecoderClassifier.isHardware("OMX.Exynos.avc.decoder"))
        assertEquals(true, DecoderClassifier.isHardware("c2.exynos.hevc.decoder"))
        assertEquals(true, DecoderClassifier.isHardware("c2.mtk.avc.decoder"))
        assertNull(DecoderClassifier.isHardware("vendor.mystery.codec"))
        assertNotNull(DecoderClassifier.isHardware("c2.qti.avc.decoder"))
    }
}
