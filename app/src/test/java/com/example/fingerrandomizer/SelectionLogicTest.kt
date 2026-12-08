package com.example.fingerrandomizer

import androidx.compose.ui.input.pointer.PointerId
import org.junit.Assert.*
import org.junit.Test

class SelectionLogicTest {

    private val ids = listOf(PointerId(1), PointerId(2), PointerId(3), PointerId(4), PointerId(5))

    @Test
    fun `pickWinner returns one of the provided ids`() {
        val winner = SelectionLogic.pickWinner(ids)
        assertTrue(ids.contains(winner))
    }

    @Test
    fun `assignGroups assigns all ids to a group`() {
        val groups = SelectionLogic.assignGroups(ids, groupCount = 2)
        assertEquals(ids.size, groups.size)
        assertTrue(groups.keys.containsAll(ids))
    }

    @Test
    fun `assignGroups does not exceed group count`() {
        val groupCount = 2
        val groups = SelectionLogic.assignGroups(ids, groupCount)
        val maxGroup = groups.values.maxOrNull() ?: 0
        assertTrue(maxGroup <= groupCount)
    }

    @Test
    fun `assignRanks assigns unique ranks from 1 to N`() {
        val ranks = SelectionLogic.assignRanks(ids)
        val expectedRanks = (1..ids.size).toSet()
        assertEquals(ids.size, ranks.size)
        assertEquals(expectedRanks, ranks.values.toSet())
    }

    @Test
    fun `assignPairs creates correct number of pairs for even count`() {
        val evenIds = ids.take(4)
        val (pairs, lone) = SelectionLogic.assignPairs(evenIds)
        assertEquals(2, pairs.size)
        assertNull(lone)
    }

    @Test
    fun `assignPairs creates correct number of pairs and a lone for odd count`() {
        val (pairs, lone) = SelectionLogic.assignPairs(ids)
        assertEquals(2, pairs.size)
        assertNotNull(lone)
        assertTrue(ids.contains(lone))
    }

    @Test
    fun `all selection modes work cleanly with more than 10 fingers`() {
        val manyIds = (1..15).map { PointerId(it.toLong()) }

        assertTrue(manyIds.contains(SelectionLogic.pickWinner(manyIds)))

        val groups = SelectionLogic.assignGroups(manyIds, groupCount = 4)
        assertEquals(15, groups.size)
        assertTrue(groups.values.all { it in 1..4 })

        val ranks = SelectionLogic.assignRanks(manyIds)
        assertEquals((1..15).toSet(), ranks.values.toSet())

        val (pairs, lone) = SelectionLogic.assignPairs(manyIds)
        assertEquals(7, pairs.size)
        assertNotNull(lone)
    }
}
