package com.roamcinema.app.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MovieMapperTest {
    private val settings = ConnectionSettings(amaneToken = "test-token")

    private fun richItem() = MetadataItem(
        id = 42,
        number = "  ABC-001  ",
        title = "  夜航  ",
        plot = " 一段故事 ",
        studio = " 工作室 ",
        release = " 2026-01-02 ",
        runtime = 123,
        score = 7.5,
        series = " 系列名 ",
        tags = listOf(" 剧情 ", "", "剧情", "悬疑"),
        directors = listOf(" 甲 ", "", "甲", "乙"),
        actors = listOf("演员甲", "演员乙"),
        vr = true,
        posterUrls = listOf(" /poster/a.jpg ", "/poster/a.jpg"),
        posterUrl = "http://192.0.2.2:18000/api/resources/poster",
        thumbUrl = "/thumb.jpg",
        extrafanart = listOf("/gallery/one.jpg", " "),
        extrafanartUrls = Json.parseToJsonElement(
            """{"outer":["/gallery/two.jpg","/gallery/one.jpg",12,null],"nested":{"deep":"/gallery/three.jpg"}}""",
        ),
    )

    @Test
    fun mapsMetadataAndResolvedImagesInStableOrder() {
        val movie = MovieMapper.describe(richItem(), settings)
        assertEquals(42, movie.id)
        assertEquals("ABC-001", movie.code)
        assertEquals("夜航", movie.title)
        assertEquals("一段故事", movie.description)
        assertEquals("http://192.0.2.2:18000/poster/a.jpg", movie.posterUrl)
        assertEquals("http://192.0.2.2:18000/gallery/one.jpg", movie.backdropUrl)
        assertEquals(
            listOf(
                "http://192.0.2.2:18000/gallery/one.jpg",
                "http://192.0.2.2:18000/gallery/two.jpg",
                "http://192.0.2.2:18000/gallery/three.jpg",
            ),
            movie.galleryUrls,
        )
        assertEquals("工作室", movie.studio)
        assertEquals("2026-01-02", movie.release)
        assertEquals(123, movie.runtimeMinutes)
        assertEquals(7.5, movie.score!!, 0.0)
        assertEquals("系列名", movie.series)
        assertEquals(listOf("剧情", "悬疑"), movie.tags)
        assertEquals(listOf("甲", "乙"), movie.directors)
        assertEquals(listOf(ActorUi("演员甲"), ActorUi("演员乙")), movie.actors)
        assertEquals(true, movie.isVr)
    }

    @Test
    fun fallsBackToNumberOrIdAndThumbnailWhenTitleOrGalleryIsMissing() {
        val bare = MetadataItem(
            id = 9,
            title = "  ",
            number = "",
            posterUrl = "",
            thumbUrls = listOf("/thumb-hi.jpg"),
            thumbUrl = "/thumb.jpg",
        )
        val movie = MovieMapper.describe(bare, settings)
        assertEquals("未命名作品 #9", movie.title)
        assertEquals("", movie.code)
        assertEquals("", movie.description)
        assertNull(movie.posterUrl)
        assertEquals("http://192.0.2.2:18000/thumb-hi.jpg", movie.backdropUrl)

        val numbered = MovieMapper.describe(MetadataItem(id = 10, title = " ", number = " N-1 "), settings)
        assertEquals("N-1", numbered.title)
        assertEquals("N-1", MovieMapper.displayTitle(MetadataItem(id = 10, number = " N-1 ")))
    }

    @Test
    fun externalPosterDoesNotGainALanPrefix() {
        val movie = MovieMapper.describe(
            MetadataItem(id = 50, title = "片", posterUrl = "https://cdn.example.com/p.jpg"),
            settings,
        )
        assertEquals("https://cdn.example.com/p.jpg", movie.posterUrl)
    }

    @Test
    fun enrichedActorsReplaceNamesWithoutChangingTheFilm() {
        val original = MovieMapper.describe(richItem(), settings)
        val cast = listOf(ActorUi("演员甲", "http://192.0.2.2:18000/api/resources/actor.jpg", "简介"))
        val changed = MovieMapper.withActors(original, cast)
        assertEquals(cast, changed.actors)
        assertEquals(original.copy(actors = cast), changed)
    }
}
