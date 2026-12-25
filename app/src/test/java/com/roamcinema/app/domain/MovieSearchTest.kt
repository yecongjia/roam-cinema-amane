package com.roamcinema.app.domain

import com.roamcinema.app.data.MetadataItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovieSearchTest {
    private fun film(
        id: Int,
        title: String = "未命名测试影片",
        number: String = "FILM-$id",
        actors: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        plot: String = "",
        series: String? = null,
        directors: List<String> = emptyList(),
        studio: String? = null,
        release: String? = null,
    ) = MetadataItem(
        id = id,
        number = number,
        title = title,
        actors = actors,
        studio = studio,
        release = release,
        tags = tags,
        series = series,
        plot = plot,
        directors = directors,
    )

    private val library = listOf(
        film(101, title = "雨夜测试片", number = "E2E-001", actors = listOf("测试演员甲"), tags = listOf("模拟放映", "本地冒烟"), plot = "灯光师在暴雨里寻找失踪的胶片。这是只在本机模拟服务中存在的测试故事。", series = "测试系列", directors = listOf("测试导演"), studio = "测试片场", release = "2026-12-26"),
        film(102, title = "霓虹练习曲", number = "E2E-002", actors = listOf("测试演员乙"), tags = listOf("模拟放映", "换片验证"), plot = "灯光师走入霓虹街角，遇见一位陌生的放映员。", series = "测试系列", directors = listOf("另一位导演"), studio = "另一片场", release = "2025-01-02"),
        film(103, title = "晨雾终场", number = "ABC-777", actors = listOf("John Smith"), plot = "山间的清晨故事。", release = "2024-03-04"),
    )
    private val index = MovieSearchIndex(library)

    @Test
    fun blankAndPunctuationOnlyQueriesNeverDumpTheCatalog() {
        for (query in listOf("", "   ", "　", "-—・…（）", "!?.")) {
            val outcome = index.search(query)
            assertTrue(outcome.hits.isEmpty())
            assertEquals(0, outcome.total)
        }
    }

    @Test
    fun titlePrefixAndSubstringFindTheRightFilm() {
        for (query in listOf("雨夜", "雨夜测", "雨夜测试片", "夜测", "试片")) {
            val outcome = index.search(query)
            assertEquals(query, listOf(101), outcome.hits.map { it.item.id })
            assertEquals(query, MovieSearchField.TITLE, outcome.hits.first().primaryField)
        }
    }

    @Test
    fun actorNameCanBePartOfOrTheWholeQuery() {
        val whole = index.search("测试演员甲")
        assertEquals(listOf(101), whole.hits.map { it.item.id })
        assertEquals(MovieSearchField.ACTOR, whole.hits.first().primaryField)
        assertEquals("测试演员甲", whole.hits.first().matchedText)

        val partial = index.search("演员乙 霓虹")
        assertEquals(listOf(102), partial.hits.map { it.item.id })
        // 两个关键词都必须命中；主标签优先显示片名而非演员。
        assertEquals(MovieSearchField.TITLE, partial.hits.first().primaryField)
    }

    @Test
    fun catalogNumberIgnoresCaseFullwidthAndPunctuation() {
        for (query in listOf("E2E-001", "e2e 001", "Ｅ２Ｅ－００１", "e2e001", "E2E001")) {
            val outcome = index.search(query)
            assertEquals(query, listOf(101), outcome.hits.map { it.item.id })
            assertEquals(query, MovieSearchField.NUMBER, outcome.hits.first().primaryField)
        }
    }

    @Test
    fun smallTyposInTitleAndNumberStillMatchInOrder() {
        val title = index.search("雨测试片")
        assertEquals(listOf(101), title.hits.map { it.item.id })
        assertEquals(MovieSearchField.TITLE, title.hits.first().primaryField)

        val number = index.search("e2e01")
        assertEquals(listOf(101), number.hits.map { it.item.id })
        assertEquals(MovieSearchField.NUMBER, number.hits.first().primaryField)
    }

    @Test
    fun unrelatedOrOutOfOrderLettersAreNotAFuzzyMatch() {
        assertEquals(0, index.search("AROUTE").total)
        assertTrue(index.search("片雨夜").hits.none { it.item.id == 101 })
        assertTrue(index.search("不存在的词").hits.isEmpty())
    }

    @Test
    fun plotKeywordMatchesAndReturnsAReadableExcerpt() {
        val outcome = index.search("胶片")
        assertEquals(listOf(101), outcome.hits.map { it.item.id })
        val hit = outcome.hits.first()
        assertEquals(MovieSearchField.STORY, hit.primaryField)
        assertTrue(hit.matchedText.orEmpty().contains("胶片"))
    }

    @Test
    fun allTermsMustMatchButTheyMayComeFromDifferentFields() {
        val outcome = index.search("霓虹 灯光师 2025 测试系列")
        assertEquals(listOf(102), outcome.hits.map { it.item.id })
        assertTrue(index.search("霓虹 胶片").hits.isEmpty())
        assertTrue(index.search("霓虹 完全不存在").hits.isEmpty())
    }

    @Test
    fun supportsSeriesDirectorStudioTagsAndYear() {
        assertEquals(listOf(101, 102), index.search("测试系列").hits.map { it.item.id })
        assertEquals(listOf(102), index.search("另一位导演").hits.map { it.item.id })
        assertEquals(listOf(101), index.search("测试片场").hits.map { it.item.id })
        assertEquals(listOf(102), index.search("换片验证").hits.map { it.item.id })
        assertEquals(listOf(101), index.search("2026").hits.map { it.item.id })
        assertEquals(MovieSearchField.RELEASE, index.search("2026").hits.first().primaryField)
    }

    @Test
    fun latinActorSearchIsCaseInsensitiveAndMatchesWordStart() {
        for (query in listOf("john smith", "JOHN", "smith")) {
            val outcome = index.search(query)
            assertEquals(query, listOf(103), outcome.hits.map { it.item.id })
            assertEquals(query, MovieSearchField.ACTOR, outcome.hits.first().primaryField)
        }
    }

    @Test
    fun titleRelevanceBeatsWeakerFieldsAndTiesKeepCatalogOrder() {
        val local = MovieSearchIndex(listOf(
            film(1, title = "某片", plot = "只有故事提到夜雨。"),
            film(2, title = "夜雨记", actors = listOf("夜雨")),
            film(3, title = "夜雨记", actors = listOf("其他人")),
            film(4, title = "一场夜雨"),
            film(5, title = "夜雨"),
        ))
        val ids = local.search("夜雨").hits.map { it.item.id }
        assertEquals(listOf(5, 2, 3, 4, 1), ids)
        assertEquals(MovieSearchField.TITLE, local.search("夜雨").hits.last { it.item.id == 2 }.primaryField)
    }

    @Test
    fun totalCountsAllMatchesWhileResultListCanBeLimited() {
        val many = MovieSearchIndex((1..12).map { film(it, title = "重复测试片 $it") })
        val outcome = many.search("重复测试片", limit = 5)
        assertEquals(12, outcome.total)
        assertEquals(5, outcome.hits.size)
        assertEquals((1..5).toList(), outcome.hits.map { it.item.id })
    }

    @Test
    fun punctuationAndWhitespaceAreCollapsedForChineseAndLatinText() {
        val local = MovieSearchIndex(listOf(film(7, title = "Rain—Night  夜雨・测试")))
        assertEquals(listOf(7), local.search("rain　night").hits.map { it.item.id })
        assertEquals(MovieSearchField.TITLE, local.search("night").hits.first().primaryField)
        assertFalse(local.search("rainafternoon").hits.any { it.item.id == 7 })
        assertFalse(local.search("雨夜测试").hits.any { it.item.id == 7 })
        assertEquals(listOf(7), local.search("夜雨测试").hits.map { it.item.id })
    }
}
