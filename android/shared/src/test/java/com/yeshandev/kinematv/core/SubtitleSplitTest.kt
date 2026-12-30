package com.yeshandev.kinematv.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleSplitTest {
    private fun tracks(vararg langs: String?) = langs.mapIndexed { i, lang -> track(i, lang) }
    private fun track(i: Int, lang: String?, external: Boolean = false) =
        Track(i + 1L, Role.SUBTITLE, null, lang, "subrip", null, selected = false, external = external, forced = false, hearingImpaired = false, source = null)

    @Test fun wantedLanguagesComeFirstInTheirOrder() {
        val split = splitSubtitles(tracks("ara", "eng", "fre", "eng", "sin", "ger"), listOf("si", "en"))
        assertEquals(listOf(4, 1, 3), split.first)
        assertEquals(listOf(0, 2, 5), split.others)
    }

    @Test fun addedFilesComeBeforeTheFilesOwn() {
        val split = splitSubtitles(tracks("ara", "eng", "fre", "ger") + track(4, "de", external = true), listOf("en"))
        assertEquals(listOf(4, 1), split.first)
        assertEquals(listOf(0, 2, 3), split.others)
    }

    @Test fun regionsAndUnnamedLanguages() {
        val split = splitSubtitles(tracks("pt-BR", null, "und", "es", "pt"), listOf("pt"))
        assertEquals(listOf(0, 4), split.first)
        assertEquals(listOf(1, 2, 3), split.others)
    }

    @Test fun aFewTracksAreListedTogether() {
        val split = splitSubtitles(tracks("fre", "eng", "ger", "spa"), listOf("en"))
        assertEquals(listOf(1, 0, 2, 3), split.first)
        assertEquals(emptyList<Int>(), split.others)
    }

    @Test fun withNoneInTheirLanguagesAllAreListed() {
        val split = splitSubtitles(tracks("fre", "ger", "spa", "ita", "por", "dut"), listOf("en"))
        assertEquals((0..5).toList(), split.first)
        assertEquals(emptyList<Int>(), split.others)
    }

    @Test fun noTracks() = assertEquals(SubtitleSplit(emptyList(), emptyList()), splitSubtitles(emptyList(), listOf("en")))

    @Test fun picturesAreTheDiscFormatsOnly() {
        assertEquals(true, track(0, "en").copy(codec = "hdmv_pgs_subtitle").isPictures)
        assertEquals(true, track(0, "en").copy(codec = "dvd_subtitle").isPictures)
        assertEquals(false, track(0, "en").copy(codec = "subrip").isPictures)
        assertEquals(false, track(0, "en").copy(codec = null).isPictures)
    }
}
