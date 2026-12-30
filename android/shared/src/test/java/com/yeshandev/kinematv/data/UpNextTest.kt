package com.yeshandev.kinematv.data

import com.yeshandev.kinematv.model.EpisodeInfo
import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.TitleDetail
import com.yeshandev.kinematv.model.TitleRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Series left after a finished episode, and the episode Up next goes on with. */
class UpNextTest {
    private fun p(pos: Long, dur: Long?, watched: Boolean = false, at: Long) = Progress(pos, dur, watched, at)
    private fun ref(id: String) = TitleRef(id, Kind.Series, "Show $id")

    private val day = 86_400_000L
    /** Noon UTC on 30 December 2026. */
    private val now = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse("2026-12-30 12:00")!!.time

    private fun show(id: String, vararg released: String?) = TitleDetail(
        ref(id),
        episodes = released.mapIndexed { i, r -> EpisodeInfo(1, i + 1, "Episode ${i + 1}", released = r) },
    )

    /** A show whose first [episodes] episodes were played to the end, the last of them at [at]. */
    private fun finished(id: String, episodes: Int = 1, at: Long = now - day) = LibraryData(
        recent = listOf(ref(id)),
        progress = (1..episodes).associate { "$id:1:$it" to p(2_600_000, 2_700_000, watched = true, at = at - (episodes - it)) },
    )

    @Test fun aSeriesStaysInUpNextWithTheEpisodeAfterAFinishedOne() {
        val d = finished("tt7", episodes = 2)
        assertEquals(listOf("tt7"), d.finishedSeries().map { it.id })
        val noted = d.notingNext(mapOf("tt7" to show("tt7", "2020-01-01", "2020-01-08", "2020-01-15")), now)
        assertEquals(listOf("tt7"), noted.continueWatching().map { it.id })
        assertEquals("S1 E3", noted.upNextPoint("tt7")!!.episodeLabel)
        assertNull(noted.resumePoint("tt7"))
        // The same details again change nothing.
        assertTrue(noted.notingNext(mapOf("tt7" to show("tt7", "2020-01-01", "2020-01-08", "2020-01-15")), now) === noted)
    }

    @Test fun aSeriesLeavesUpNextWithoutANextEpisodeThatIsOut() {
        val d = finished("tt7")
        assertTrue(d.notingNext(mapOf("tt7" to show("tt7", "2020-01-01")), now).continueWatching().isEmpty())
        assertTrue(d.notingNext(mapOf("tt7" to show("tt7", "2020-01-01", "2027-01-08")), now).continueWatching().isEmpty())
        // One with no date counts as out.
        assertEquals("S1 E2", d.notingNext(mapOf("tt7" to show("tt7", "2020-01-01", null)), now).upNextPoint("tt7")!!.episodeLabel)
        // The last one finished: what was noted before goes.
        val last = d.copy(nextEpisodes = mapOf("tt7" to NextEpisode(1, 2)), progress = finished("tt7", episodes = 2).progress)
        assertTrue(last.notingNext(mapOf("tt7" to show("tt7", "2020-01-01", "2020-01-08")), now).continueWatching().isEmpty())
    }

    @Test fun detailsWithoutEpisodesChangeNothing() {
        val d = finished("tt7").copy(nextEpisodes = mapOf("tt7" to NextEpisode(1, 2)))
        assertEquals(listOf("tt7"), d.notingNext(mapOf("tt7" to show("tt7")), now).continueWatching().map { it.id })
    }

    @Test fun aSeriesTakenOffUpNextStaysOffUntilPlayedAgain() {
        val off = finished("tt7").copy(hiddenFromContinue = setOf("tt7"), nextEpisodes = mapOf("tt7" to NextEpisode(1, 2)))
        assertTrue(off.continueWatching().isEmpty())
        assertTrue(off.finishedSeries().isEmpty())
        val again = off.afterPlaying(ref("tt7"), 1, 2, 2_600_000, 2_700_000, watched = true, now = now, next = NextEpisode(1, 3))
        assertEquals(listOf("tt7"), again.continueWatching().map { it.id })
        assertEquals("S1 E3", again.upNextPoint("tt7")!!.episodeLabel)
    }

    @Test fun episodesOnlyMarkedWatchedPutNoSeriesInUpNext() {
        val d = LibraryData(recent = listOf(ref("tt7")), progress = mapOf("tt7:1:1" to p(0, null, watched = true, at = now)))
        assertTrue(d.finishedSeries().isEmpty())
        assertTrue(d.notingNext(mapOf("tt7" to show("tt7", "2020-01-01", "2020-01-08")), now).continueWatching().isEmpty())
    }

    @Test fun aFinishedFilmIsNotInUpNext() {
        val d = LibraryData(recent = listOf(ref("tt7")), progress = mapOf("tt7" to p(5_900_000, 6_000_000, watched = true, at = now)))
        assertTrue(d.finishedSeries().isEmpty())
        assertTrue(d.continueWatching().isEmpty())
    }

    @Test fun aNewEpisodeOfAWatchlistShowIsLeftToNewEpisodes() {
        val saved = { d: LibraryData -> d.copy(titles = listOf(SavedTitle(ref("tt7"), 1))) }
        val details = mapOf("tt7" to show("tt7", "2020-01-01", "2026-12-28"))
        // Out since the show was last watched, and in the last two weeks.
        assertTrue(saved(finished("tt7", at = now - 5 * day)).notingNext(details, now).continueWatching().isEmpty())
        // Already out when it was last watched.
        assertEquals(listOf("tt7"), saved(finished("tt7", at = now - day)).notingNext(details, now).continueWatching().map { it.id })
        // Not on the watchlist, so not in New episodes either.
        assertEquals(listOf("tt7"), finished("tt7", at = now - 5 * day).notingNext(details, now).continueWatching().map { it.id })
    }

    @Test fun aPausedEpisodeComesBeforeTheNextOne() {
        val d = finished("tt7").copy(nextEpisodes = mapOf("tt7" to NextEpisode(1, 2)))
        val paused = d.afterPlaying(ref("tt7"), 1, 2, 600_000, 2_700_000, watched = false, now = now)
        assertEquals("S1 E2", paused.upNextPoint("tt7")!!.episodeLabel)
        assertEquals(600_000L, paused.upNextPoint("tt7")!!.positionMs)
        assertNull(paused.nextEpisode("tt7"))
        assertTrue(paused.finishedSeries().isEmpty())
        assertEquals(listOf("tt7"), paused.continueWatching().map { it.id })
    }

    @Test fun finishingAnEpisodeMovesOnToTheOneAfterIt() {
        val start = LibraryData(recent = listOf(ref("tt7")))
        val one = start.afterPlaying(ref("tt7"), 1, 1, 2_600_000, 2_700_000, watched = true, now = now, next = NextEpisode(1, 2))
        assertEquals(NextEpisode(1, 2), one.nextEpisode("tt7"))
        // The last one there is.
        val two = one.afterPlaying(ref("tt7"), 1, 2, 2_600_000, 2_700_000, watched = true, now = now + 1)
        assertNull(two.upNextPoint("tt7"))
        assertTrue(two.continueWatching().isEmpty())
    }

    @Test fun upNextMixesPausedAndFinishedByWhenTheyWerePlayed() {
        val film = "tt8" to p(600_000, 6_000_000, at = now - 2 * day)
        val d = finished("tt7", at = now - day).let {
            it.copy(progress = it.progress + film, recent = it.recent + ref("tt8"), nextEpisodes = mapOf("tt7" to NextEpisode(1, 2)))
        }
        assertEquals(listOf("tt7", "tt8"), d.continueWatching().map { it.id })
    }
}
