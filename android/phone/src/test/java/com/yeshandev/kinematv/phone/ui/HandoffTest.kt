package com.yeshandev.kinematv.phone.ui

import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.TitleRef
import org.junit.Assert.assertEquals
import org.junit.Test

class HandoffTest {
    private val byTmdb = TitleRef("tmdb:movie:27205", Kind.Movie, "Inception")
    private val byImdb = byTmdb.copy(id = "tt1375666")
    private val other = TitleRef("tt0816692", Kind.Movie, "Interstellar")

    @Test
    fun keysHoldEveryIdATitleWasOpenedBy() {
        Handoff.title(byTmdb)
        Handoff.title(other)
        val loaded = { ref: TitleRef -> if (ref.id == byTmdb.id) byImdb else ref }
        assertEquals(listOf(byImdb.id, byTmdb.id), Handoff.keys(byImdb, loaded))
        assertEquals(listOf(other.id), Handoff.keys(other, loaded))
    }

    @Test
    fun aTitleNotLoadedYetGoesByItsOwnIdOnly() {
        Handoff.title(byTmdb)
        assertEquals(listOf(byImdb.id), Handoff.keys(byImdb) { it })
    }
}
