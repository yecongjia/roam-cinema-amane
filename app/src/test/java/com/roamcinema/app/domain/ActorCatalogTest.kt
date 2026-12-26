package com.roamcinema.app.domain

import com.roamcinema.app.data.ActorUi
import com.roamcinema.app.data.MetadataItem
import com.roamcinema.app.data.MovieUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActorCatalogTest {
    private fun film(id: Int, vararg cast: String) = MetadataItem(id = id, title = "电影 $id", actors = cast.toList())
    private fun movie(vararg cast: String) = MovieUi(
        id = 1, code = "A-001", title = "电影", description = "",
        actors = cast.map { ActorUi(name = it) },
    )

    private val films = listOf(
        film(201, "演员星", "演员月"),
        film(202, "演员星", "演员云"),
        film(203, "演员月", "演员星"),
        film(204, "演员星"),
        film(205, "演员独"),
    )

    @Test
    fun selectsOnlyFilmsWhoseCastContainsTheActor() {
        assertEquals(listOf(201, 202, 203, 204), ActorCatalog.filmsWithActor(films, "演员星").map { it.id })
        assertEquals(listOf(201, 203), ActorCatalog.filmsWithActor(films, "演员月").map { it.id })
        assertEquals(listOf(205), ActorCatalog.filmsWithActor(films, "演员独").map { it.id })
        assertTrue(ActorCatalog.filmsWithActor(films, "不存在的演员").isEmpty())
    }

    @Test
    fun matchingIsTrimmedButNeverPartialOrCaseFolded() {
        val data = listOf(film(1, " 演员星 ", "Ann Lee"), film(2, "演员星河"), film(3, "ann lee"))
        assertEquals(listOf(1), ActorCatalog.filmsWithActor(data, "演员星").map { it.id })
        assertEquals(listOf(1), ActorCatalog.filmsWithActor(data, "  演员星").map { it.id })
        assertEquals(listOf(1), ActorCatalog.filmsWithActor(data, "Ann Lee").map { it.id })
        assertTrue(ActorCatalog.filmsWithActor(data, "演员").isEmpty())
        assertTrue(ActorCatalog.filmsWithActor(data, "ann").isEmpty())
        assertTrue(ActorCatalog.filmsWithActor(data, "   ").isEmpty())
    }

    @Test
    fun handlesRepeatedCastEntriesAndEmptyFieldsWithoutDuplicatingFilms() {
        val odd = listOf(film(7, "演员星", "演员星", ""), film(8, " ", ""))
        assertEquals(listOf(7), ActorCatalog.filmsWithActor(odd, "演员星").map { it.id })
        assertTrue(ActorCatalog.filmsWithActor(odd, "  ").isEmpty())
    }

    @Test
    fun currentFilmMembershipUsesTheDisplayedCast() {
        assertTrue(ActorCatalog.hasActor(movie("演员星", "演员月"), "演员星"))
        assertFalse(ActorCatalog.hasActor(movie("演员星"), "演员月"))
        assertFalse(ActorCatalog.hasActor(movie("演员星河"), "演员星"))
        assertFalse(ActorCatalog.hasActor(null, "演员星"))
    }
}
