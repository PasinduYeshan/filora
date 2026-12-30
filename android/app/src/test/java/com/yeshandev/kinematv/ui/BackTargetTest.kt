package com.yeshandev.kinematv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackTargetTest {
    private val second = BackPlace("row", "b", 1)

    @Test
    fun returnsToWhatWasOpenedWhereverItIsNow() {
        assertEquals(1, indexOnReturn(second, listOf("a", "b", "c")))
        assertEquals(0, indexOnReturn(second, listOf("b", "a", "c")))
    }

    @Test
    fun returnsToWhatTookItsPlaceWhenItIsGone() {
        assertEquals(1, indexOnReturn(second, listOf("a", "c", "d")))
        assertEquals(0, indexOnReturn(second, listOf("a")))
    }

    @Test
    fun waitsForTheRowToLoad() {
        assertNull(indexOnReturn(second, emptyList()))
        assertNull(indexOnReturn(second, listOf("a", "c"), complete = false))
        assertEquals(1, indexOnReturn(second, listOf("a", "b"), complete = false))
    }

    @Test
    fun goesToTheRowAboveWhenARowIsGone() {
        val there = listOf(HomeRow.Spotlight, HomeRow.TopMovies, HomeRow.Categories)
        assertEquals(HomeRow.TopMovies, nearestRow(HomeRow.TopMovies, there))
        assertEquals(HomeRow.Spotlight, nearestRow(HomeRow.UpNext, there))
        assertEquals(HomeRow.TopMovies, nearestRow(HomeRow.Watchlist, there))
    }

    @Test
    fun goesToTheFirstRowWhenNoneIsAbove() {
        assertEquals(HomeRow.TopMovies, nearestRow(HomeRow.UpNext, listOf(HomeRow.TopMovies, HomeRow.Categories)))
        assertNull(nearestRow(HomeRow.UpNext, emptyList()))
    }

    @Test
    fun countsTheHeadingsAboveAHistoryLine() {
        val days = listOf(2, 1)
        assertEquals(3, historyItem(days, 0))
        assertEquals(4, historyItem(days, 1))
        assertEquals(6, historyItem(days, 2))
    }
}
