package com.yeshandev.kinematv.core

/** Up to this many subtitle tracks are listed together, whatever their languages. */
private const val LISTED_TOGETHER = 4

/** Indices into a video's subtitle tracks: those to list [first], and the [others]. */
data class SubtitleSplit(val first: List<Int>, val others: List<Int>)

/**
 * Which of a video's subtitle [tracks] a panel lists at once and which go under "More
 * languages". Files the viewer added come first, then the tracks in their languages ([wanted],
 * ISO 639-1, most wanted first), each group in the file's order. With only a few tracks, or
 * none in those languages, there is nothing to set apart: all are listed, in that same order.
 */
fun splitSubtitles(tracks: List<Track>, wanted: List<String>): SubtitleSplit {
    fun rank(track: Track): Int? {
        if (track.external) return -1
        val at = wanted.indexOf(track.lang?.let(::normalizeLanguageCode) ?: return null)
        return at.takeIf { it >= 0 }
    }
    val (mine, others) = tracks.indices.partition { rank(tracks[it]) != null }
    val first = mine.sortedBy { rank(tracks[it]) }
    return if (first.isEmpty() || tracks.size <= LISTED_TOGETHER) SubtitleSplit(first + others, emptyList()) else SubtitleSplit(first, others)
}
