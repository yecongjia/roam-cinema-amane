package com.roamcinema.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class RandomBagTest {
    @Test
    fun emptyBagReturnsNull() {
        val bag = RandomBag<String>(Random(4))
        assertNull(bag.next())
        assertEquals(0, bag.size)
        assertEquals(0, bag.remainingCount)
        bag.reset(emptyList())
        assertNull(bag.next())
    }

    @Test
    fun everyRoundIsAPermutationWithNoReplacement() {
        repeat(60) { seed ->
            val items = (1..32).toList()
            val bag = RandomBag<Int>(Random(seed))
            bag.reset(items)
            assertEquals(32, bag.size)
            assertEquals(32, bag.remainingCount)
            val round = List(items.size) { bag.next() }
            assertEquals(items.toSet(), round.toSet())
            assertEquals(items.size, round.toSet().size)
            assertEquals(0, bag.remainingCount)
            assertNotEquals("new round starts with a different film", round.last(), bag.next())
        }
    }

    @Test
    fun consecutiveRoundsCoverEverythingAndNeverRepeatBackToBack() {
        val bag = RandomBag<Int>(Random(8891))
        val items = (1..19).toList()
        bag.reset(items)
        var previous: Int? = null
        repeat(14) {
            val round = List(items.size) { bag.next() }
            assertEquals(items.toSet(), round.toSet())
            for (picked in round) {
                if (previous != null) assertNotEquals(previous, picked)
                previous = picked
            }
        }
    }

    @Test
    fun singletonCanBeDrawnAgain() {
        val bag = RandomBag<String>(Random(2))
        bag.reset(listOf("only"))
        repeat(6) { assertEquals("only", bag.next()) }
    }

    @Test
    fun discardedDrawIsRemovedFromTheBagAndDoesNotBecomeThePreviousFilm() {
        val bag = RandomBag<Int>(Random(12))
        bag.reset(listOf(1, 2, 3, 4))
        val watched = bag.next()!!
        val unavailable = bag.next()!!
        assertEquals(unavailable, bag.lastEmitted)
        bag.discard(unavailable)
        assertEquals(watched, bag.lastEmitted)
        assertEquals(3, bag.size)
        val rest = (1..4).filter { it != watched && it != unavailable }.toSet()
        assertEquals(rest, setOf(bag.next(), bag.next()))
        assertEquals(0, bag.remainingCount)
        val lastWatched = bag.lastEmitted
        val nextRound = List(3) { bag.next()!! }
        assertEquals((1..4).filter { it != unavailable }.toSet(), nextRound.toSet())
        assertNotEquals("a discarded probe must not replace the last film watched", lastWatched, nextRound.first())
    }

    @Test
    fun discardedTailLeavesTheLastWatchedFilmAsTheOnlyCandidate() {
        val bag = RandomBag<Int>(Random(23))
        bag.reset(listOf(1, 2, 3, 4))
        val watched = bag.next()!!
        repeat(3) {
            val unavailable = bag.next()!!
            assertNotEquals(watched, unavailable)
            bag.discard(unavailable)
            assertEquals(watched, bag.lastEmitted)
        }
        assertEquals(1, bag.size)
        assertEquals(0, bag.remainingCount)
        // 袋仍允许重抽单例；真正的滑片调用必须拒绝它，避免把唯一可播的旧片当作新一部。
        assertEquals(watched, bag.next())
    }

    @Test
    fun resetDeduplicatesAndClearsHistory() {
        val bag = RandomBag<Int>(Random(11))
        bag.reset(listOf(1, 1, 2, 2, 3, 3))
        assertEquals(3, bag.size)
        val firstRound = List(3) { bag.next() }
        assertEquals(setOf(1, 2, 3), firstRound.toSet())
        assertNotNull(bag.next())
        bag.reset(listOf(9, 8))
        assertEquals(2, bag.size)
        assertEquals(2, bag.remainingCount)
        assertEquals(setOf(9, 8), setOf(bag.next(), bag.next()))
    }

    @Test
    fun manualPickIsMarkedPlayedAndNeverBackToBackAtRoundBoundary() {
        val bag = RandomBag<Int>(Random(37))
        bag.reset(listOf(1, 2, 3, 4))
        val alreadyDrawn = bag.next()!!
        val manualPick = (1..4).first { it != alreadyDrawn }
        bag.markPlayed(manualPick)
        val rest = (1..4).filter { it != alreadyDrawn && it != manualPick }.toSet()
        assertEquals(2, bag.remainingCount)
        assertEquals(rest, setOf(bag.next(), bag.next()))
        assertEquals(4, bag.size)
        assertEquals(0, bag.remainingCount)
        val nextRound = List(4) { bag.next() }.filterNotNull()
        assertEquals((1..4).toList(), nextRound.sorted())

        // 手动选片跨过轮次边界时，下一轮首抽同样避开刚选中的这部。
        val chosen = (1..4).first { it != nextRound.last() }
        bag.markPlayed(chosen)
        assertNotEquals(chosen, bag.next())
        bag.markPlayed(99)
        assertEquals(4, bag.size)
    }

    @Test
    fun seededFirstDrawsAreRoughlyUniform() {
        val random = Random(20261226)
        val counts = IntArray(4)
        repeat(8000) {
            val bag = RandomBag<Int>(random)
            bag.reset(listOf(1, 2, 3, 4))
            counts[bag.next()!! - 1]++
        }
        for (count in counts) {
            assert(count in 1800..2200) { "first-draw histogram looked biased: " + counts.joinToString() }
        }
    }
}
