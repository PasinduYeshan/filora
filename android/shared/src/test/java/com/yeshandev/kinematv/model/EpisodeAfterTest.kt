package com.yeshandev.kinematv.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeAfterTest {
    private fun detail(vararg eps: Pair<Int, Int>) = TitleDetail(
        ref = TitleRef(id = "tt0000001", kind = Kind.Series, name = "Show"),
        episodes = eps.map { (s, e) -> EpisodeInfo(s, e, "S${s}E$e") },
    )

    @Test fun followsTheRealListAcrossGapsAndAbsoluteNumbering() {
        val d = detail(1 to 1, 1 to 2, 1 to 4, 2 to 13, 2 to 14, 0 to 1)
        assertEquals(1 to 4, d.episodeAfter(1, 2)?.let { it.season to it.episode })
        assertEquals(2 to 13, d.episodeAfter(1, 4)?.let { it.season to it.episode })
        assertEquals(2 to 14, d.episodeAfter(2, 13)?.let { it.season to it.episode })
        assertNull(d.episodeAfter(2, 14))
        assertNull(d.episodeAfter(0, 1))
    }

    @Test fun theNextEpisodeCanBePlayedOnlyOnceItHasAired() {
        val d = TitleDetail(
            ref = TitleRef(id = "tt0000001", kind = Kind.Series, name = "Show"),
            episodes = listOf("2026-12-10", "2026-12-17T00:00:00.000Z", "2026-12-24", null)
                .mapIndexed { i, day -> EpisodeInfo(1, i + 1, "E${i + 1}", released = day) },
        )
        assertEquals(2, d.playableAfter(1, 1, today = "2026-12-17")?.episode)
        assertNull(d.playableAfter(1, 2, today = "2026-12-23"))
        assertEquals(3, d.playableAfter(1, 2, today = "2026-12-24")?.episode)
        // No date is known: taken as out.
        assertEquals(4, d.playableAfter(1, 3, today = "2026-12-24")?.episode)
    }
}
