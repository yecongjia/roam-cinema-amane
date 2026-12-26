package com.roamcinema.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTrailTest {
    @Test
    fun walksBackAndForwardWithEachEntrysOwnPosition() {
        val trail = PlaybackTrail<String>()
        assertNull(trail.current)
        assertEquals(-1, trail.currentIndex)
        assertFalse(trail.canGoBack)
        assertFalse(trail.canGoForward)
        assertNull(trail.previous())
        assertNull(trail.forward())

        trail.record("A")
        trail.rememberPosition(1_200L)
        trail.record("B")
        trail.rememberPosition(3_400L)
        trail.record("C")
        assertEquals(3, trail.size)
        assertEquals("C", trail.current?.value)
        assertFalse(trail.canGoForward)
        assertTrue(trail.canGoBack)

        assertEquals(TrailEntry("B", 3_400L), trail.previous())
        assertEquals(1, trail.currentIndex)
        assertTrue(trail.canGoBack)
        assertTrue(trail.canGoForward)
        assertEquals(TrailEntry("A", 1_200L), trail.previous())
        assertEquals(0, trail.currentIndex)
        assertFalse(trail.canGoBack)
        assertNull(trail.previous())
        assertEquals(TrailEntry("B", 3_400L), trail.forward())
        assertEquals(TrailEntry("C", 0L), trail.forward())
        assertNull(trail.forward())
        assertFalse(trail.canGoForward)
    }

    @Test
    fun pickingAnotherWhileLookingBackCutsOffTheAbandonedFuture() {
        val trail = PlaybackTrail<String>()
        trail.record("A")
        trail.record("B")
        trail.record("C")
        assertEquals("B", trail.previous()?.value)
        assertTrue(trail.rememberPosition(700L))
        trail.record("D")
        assertEquals(3, trail.size)
        assertEquals("D", trail.current?.value)
        assertEquals(TrailEntry("B", 700L), trail.previous())
        assertEquals(TrailEntry("D", 0L), trail.forward())
        assertTrue(trail.replaceCurrent("D-enriched"))
        assertEquals("D-enriched", trail.current?.value)
        assertFalse(trail.canGoForward)
        assertNull(trail.forward())
        assertEquals("D-enriched", trail.current?.value)
    }

    @Test
    fun replacingCurrentKeepsItsSavedPositionAndDoesNotMoveCursor() {
        val trail = PlaybackTrail<String>()
        trail.record("A")
        trail.rememberPosition(320L)
        trail.record("B")
        trail.rememberPosition(-80L)
        assertEquals(0L, trail.current?.positionMs)
        assertTrue(trail.replaceCurrent("B-with-actors"))
        assertEquals(TrailEntry("B-with-actors", 0L), trail.current)
        assertEquals(TrailEntry("A", 320L), trail.previous())
        assertTrue(trail.replaceCurrent("A-with-actors"))
        assertEquals(TrailEntry("A-with-actors", 320L), trail.current)
        assertEquals(TrailEntry("B-with-actors", 0L), trail.forward())
    }

    @Test
    fun discardingUnplayableEntriesLeavesCursorAtAValidFilm() {
        val trail = PlaybackTrail<String>()
        trail.record("A")
        trail.record("B")
        trail.record("C")
        assertEquals("B", trail.previous()?.value)
        assertTrue(trail.discardCurrent())
        assertEquals(2, trail.size)
        assertEquals("C", trail.current?.value)
        assertFalse(trail.canGoForward)
        assertEquals("A", trail.previous()?.value)
        assertFalse(trail.canGoBack)
        assertTrue(trail.discardCurrent())
        assertEquals(1, trail.size)
        assertEquals("C", trail.current?.value)
        assertFalse(trail.canGoBack)
        assertFalse(trail.canGoForward)
        assertNull(trail.previous())
        assertNull(trail.forward())
        assertTrue(trail.discardCurrent())
        assertEquals(0, trail.size)
        assertNull(trail.current)
        assertFalse(trail.discardCurrent())
    }

    @Test
    fun emptyTrailRejectsEditsAndResetClearsTheWholeSession() {
        val trail = PlaybackTrail<String>()
        assertFalse(trail.rememberPosition(500L))
        assertFalse(trail.replaceCurrent("x"))
        assertFalse(trail.discardCurrent())
        trail.record("A")
        trail.rememberPosition(900L)
        trail.record("B")
        trail.reset()
        assertEquals(0, trail.size)
        assertEquals(-1, trail.currentIndex)
        assertNull(trail.current)
        assertFalse(trail.canGoBack)
        assertFalse(trail.canGoForward)
        assertFalse(trail.rememberPosition(100L))
        trail.record("C")
        assertEquals(TrailEntry("C", 0L), trail.current)
    }

    @Test
    fun discardingForwardKeepsThePresentAndItsHistoryForAResetQueue() {
        val trail = PlaybackTrail<String>()
        assertFalse(trail.discardForward())
        trail.record("A")
        trail.rememberPosition(100L)
        trail.record("B")
        trail.rememberPosition(200L)
        trail.record("C")
        assertEquals("B", trail.previous()?.value)
        assertEquals("A", trail.previous()?.value)
        assertEquals("B", trail.forward()?.value)
        assertTrue(trail.discardForward())
        assertEquals("B", trail.current?.value)
        assertEquals(200L, trail.current?.positionMs)
        assertFalse(trail.canGoForward)
        assertEquals("A", trail.previous()?.value)
        assertNull(trail.previous())
        assertEquals("B", trail.forward()?.value)
        assertTrue(trail.discardForward())
        assertEquals("B", trail.current?.value)
        assertFalse(trail.canGoForward)
        trail.record("D")
        assertEquals("D", trail.current?.value)
        assertEquals("B", trail.previous()?.value)
        assertEquals("A", trail.previous()?.value)
        assertNull(trail.previous())
    }
}
