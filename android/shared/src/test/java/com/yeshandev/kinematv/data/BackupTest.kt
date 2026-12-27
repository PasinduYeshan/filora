package com.yeshandev.kinematv.data

import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.TitleRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The iPad and iPhone app's BackupTests read the same `backup.json` and expect the same. */
class BackupTest {
    private val now = 1_000L
    private val file = javaClass.getResource("/backup.json")!!.readText()
    private val film = TitleRef("tt0000001", Kind.Movie, "Film One")
    private val other = TitleRef("tt0000005", Kind.Movie, "Film Five")

    private fun refused(text: String): String = try {
        Backup.read(text)
        fail("read")
        ""
    } catch (e: BackupException) {
        e.message!!
    }

    @Test fun anEmptyLibraryTakesAllOfIt() {
        val d = LibraryData(historyStarted = true).restoring(Backup.read(file).library, now)
        assertEquals(listOf("tt0000002", "tt0000001"), d.titles.map { it.title.id })
        assertEquals(4, d.progress.size)
        assertEquals(Progress(700_000, 6_000_000, false, 300), d.entry("tt0000001"))
        assertEquals(true, d.entry("tt0000002", 1, 1)?.watched)
        assertEquals("a time ahead of the clock becomes now", now, d.entry("tt0000002", 1, 2)?.updatedAt)
        assertEquals(listOf("tt0000002"), d.continueWatching().map { it.id })
        assertEquals(setOf("tt0000001", "tmdb:movie:7"), d.hiddenFromContinue)
        assertEquals(listOf(400L, 300L), d.history.map { it.at })
        assertNull(d.history[1].title.poster)
        assertEquals(mapOf("tt0000002" to listOf("Drama")), d.genres)
        assertEquals(SyncOffsets(subtitleMs = 250), d.sync["tt0000002"])
        assertEquals("e2.mkv", d.lastRelease["tt0000002"]?.fileName)
    }

    @Test fun whatWasPlayedLastCountsAndNothingHereIsRemoved() {
        val here = LibraryData(
            titles = listOf(SavedTitle(other, 70), SavedTitle(film, 60)),
            progress = mapOf(
                "tt0000001" to Progress(900_000, 6_000_000, false, 500),
                "tt0000002:1:1" to Progress(60_000, null, false, 10),
                "tt0000005" to Progress(1, null, true, 20),
            ),
            lastRelease = mapOf("tt0000001" to SavedRelease("Mine"), "tt0000002" to SavedRelease("Old")),
            history = listOf(HistoryEntry(film, at = 500), HistoryEntry(other, at = 20)),
            historyStarted = true,
        )
        val d = here.restoring(Backup.read(file).library, now)
        assertEquals(listOf("tt0000002", "tt0000005", "tt0000001"), d.titles.map { it.title.id })
        assertEquals(60L, d.titles.last().addedAt)
        assertEquals(900_000L, d.entry("tt0000001")?.positionMs)
        assertEquals(true, d.entry("tt0000002", 1, 1)?.watched)
        assertEquals(true, d.entry("tt0000005")?.watched)
        // Played here after the backup took it off the row, so it stays on it.
        assertFalse("tt0000001" in d.hiddenFromContinue)
        assertTrue("tmdb:movie:7" in d.hiddenFromContinue)
        assertEquals("Mine", d.lastRelease["tt0000001"]?.name)
        assertEquals("Show.Two.S01.1080p", d.lastRelease["tt0000002"]?.name)
        assertEquals(listOf(500L, 400L, 20L), d.history.map { it.at })
        assertEquals("a second time changes nothing", d, d.restoring(Backup.read(file).library, now))
    }

    @Test fun aClearedHistoryStaysCleared() {
        val saved = LibraryData(progress = mapOf("tt0000001" to Progress(700_000, null, false, 300)), recent = listOf(film), historyStarted = true)
        assertTrue(LibraryData(historyStarted = true).restoring(saved, now).history.isEmpty())
        // One from before there was a history gets its first from the progress.
        assertEquals(1, LibraryData(historyStarted = true).restoring(saved.copy(historyStarted = false), now).history.size)
    }

    @Test fun timingSetBackToNoneSinceStaysThatWay() {
        fun played(at: Long, sync: Map<String, SyncOffsets> = emptyMap()) =
            LibraryData(progress = mapOf("tt0000001" to Progress(700_000, null, false, at)), sync = sync)
        val offsets = mapOf("tt0000001" to SyncOffsets(subtitleMs = 500))
        assertTrue(played(500).restoring(played(300, offsets), now).sync.isEmpty())
        assertEquals(offsets, played(300).restoring(played(500, offsets), now).sync)
        assertEquals(offsets, LibraryData().restoring(played(300, offsets), now).sync)
    }

    @Test fun settingsComeWithItButAnUnknownValueDoesNot() {
        val saved = Backup.read(file).settings
        val p = Prefs(skipMode = SkipMode.Auto).restoring(saved, sameDevice = true, keepDebrid = false)
        assertEquals(
            Prefs(
                providers = listOf(MetadataProvider.Tmdb, MetadataProvider.Cinemeta), indexer = Indexer.Peerflix, debrid = DebridService.TorBox,
                externalPlayer = true, playMode = PlayMode.Best1080, autoplayNext = false, skipMode = SkipMode.Auto,
                subtitleLanguages = listOf("si", "en"), autoSubtitles = false, audioLanguage = "ja",
                subtitleStyle = SubtitleStyle.Box, subtitleSize = SubtitleSize.Large,
            ),
            p,
        )
        val elsewhere = Prefs().restoring(saved, sameDevice = false, keepDebrid = true)
        assertFalse(elsewhere.externalPlayer)
        assertEquals(DebridService.RealDebrid, elsewhere.debrid)
    }

    @Test fun whatIsWrittenReadsBackTheSame() {
        val library = LibraryData(historyStarted = true).restoring(Backup.read(file).library, now)
        val prefs = Prefs(audioLanguage = "fr", debrid = DebridService.AllDebrid)
        val back = Backup.read(Backup.write(library, prefs, BackupDevice.Phone, now))
        assertEquals("phone", back.device)
        assertEquals(library, back.library)
        assertEquals(prefs, Prefs().restoring(back.settings, sameDevice = true, keepDebrid = false))
    }

    @Test fun otherFilesAreRefusedWithAReason() {
        val not = "This file isn't a Filora backup."
        assertEquals(not, refused("hello"))
        assertEquals(not, refused("[]"))
        assertEquals(not, refused("""{"titles":[]}"""))
        assertTrue(refused(file.replace("\"format\": 1", "\"format\": 2")).contains("newer Filora"))
        assertTrue(refused(file.replace("\"kind\": \"Movie\"", "\"kind\": 5")).contains("damaged"))
        assertTrue(refused("""{"app":"filora","format":1}""").contains("damaged"))
    }

    @Test fun theSummarySaysWhatChanged() {
        assertEquals("2 titles added to your watchlist, progress updated for 1 film or episode.", Restored(2, 1).summary)
        assertEquals("Progress updated for 3 films and episodes.", Restored(0, 3).summary)
        assertEquals("Your watchlist and progress were already up to date.", Restored(0, 0).summary)
    }
}
