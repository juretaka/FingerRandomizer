package com.example.fingerfinger

import androidx.compose.ui.input.pointer.PointerId

/**
 * Pure logic helper to handle the randomization and assignment for different modes.
 * Extracted from the UI to allow for robust unit testing.
 */
object SelectionLogic {

    fun pickWinners(ids: List<PointerId>, count: Int): List<PointerId> {
        val winnerCount = count.coerceIn(1, ids.size)
        return ids.shuffled().take(winnerCount)
    }

    fun assignGroups(ids: List<PointerId>, groupCount: Int): Map<PointerId, Int> {
        val shuffled = ids.shuffled()
        return shuffled.mapIndexed { index, id -> 
            id to (index % groupCount) + 1 
        }.toMap()
    }

    fun assignRanks(ids: List<PointerId>): Map<PointerId, Int> {
        val shuffled = ids.shuffled()
        return shuffled.mapIndexed { index, id ->
            id to (index + 1)
        }.toMap()
    }

    fun assignPairs(ids: List<PointerId>): Pair<List<Pair<PointerId, PointerId>>, PointerId?> {
        val shuffled = ids.shuffled()
        val pairs = mutableListOf<Pair<PointerId, PointerId>>()
        for (i in 0 until shuffled.size - 1 step 2) {
            pairs.add(shuffled[i] to shuffled[i + 1])
        }
        val loneId = if (shuffled.size % 2 != 0) shuffled.last() else null
        return pairs to loneId
    }
}
