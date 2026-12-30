package com.yeshandev.kinematv.data

import com.yeshandev.kinematv.model.Release
import com.yeshandev.kinematv.model.TitleDetail
import com.yeshandev.kinematv.model.TitleRef
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** One saved playback of a title: which episode (none for a movie) and how far it got. */
data class TitleProgress(
    val season: Int?,
    val episode: Int?,
    val positionMs: Long,
    val durationMs: Long?,
    val watched: Boolean,
) {
    val unfinished: Boolean get() = !watched && positionMs > 0

    /** How far in, 0..1, for an unfinished playback with a known length. */
    val fraction: Float? get() = durationMs?.takeIf { unfinished && it > 0 }?.let { (positionMs.toFloat() / it).coerceIn(0f, 1f) }

    val leftMs: Long? get() = durationMs?.takeIf { unfinished && it > 0 }?.let { (it - positionMs).coerceAtLeast(0) }

    /** "S1 E3", or null for a movie. */
    val episodeLabel: String? get() = episodeLabel(season, episode)
}

fun episodeLabel(season: Int?, episode: Int?): String? =
    if (season != null && episode != null) "S$season E$episode" else null

private fun playbacks(entries: List<Map.Entry<String, Progress>>): List<Pair<TitleProgress, Long>> =
    entries.map { (key, p) ->
        val k = parseProgressKey(key)
        TitleProgress(k.season, k.episode, p.positionMs, p.durationMs, p.watched) to p.updatedAt
    }

/**
 * The playbacks of a title that stopped partway and still resume. One left before another
 * episode was finished does not: that series carries on after the finished one instead.
 * Marking an earlier episode watched, without playing it, leaves a paused later one be.
 */
private fun resumable(entries: List<Map.Entry<String, Progress>>): List<Map.Entry<String, Progress>> {
    val finished = entries.filter { it.value.watched }
    return entries.filter { (key, p) ->
        !p.watched && p.positionMs > 0 && finished.none { (other, q) ->
            q.updatedAt >= p.updatedAt && !(q.onlyMarked && isEarlier(other, key))
        }
    }
}

/** Marked watched from a list, not played: such an entry has no position or length. */
private val Progress.onlyMarked get() = watched && positionMs == 0L && durationMs == null

private fun isEarlier(key: String, than: String): Boolean {
    val a = parseProgressKey(key)
    val b = parseProgressKey(than)
    return compareValuesBy(a, b, { it.season }, { it.episode }) < 0
}

/** Whether this movie or episode of the title stopped partway and still resumes. */
fun LibraryData.resumable(id: String, season: Int?, episode: Int?): Boolean {
    val key = progressKey(id, season, episode)
    return resumable(byTitle[id].orEmpty()).any { it.key == key }
}

/** The resumable playback of a title (any episode) touched last: where Continue watching resumes. */
fun LibraryData.resumePoint(id: String): TitleProgress? =
    playbacks(resumable(byTitle[id].orEmpty())).maxByOrNull { it.second }?.first

/** The playback of a title touched last, finished or not; null when it was never played. */
fun LibraryData.lastPlayed(id: String): TitleProgress? =
    playbacks(byTitle[id].orEmpty()).filter { it.first.unfinished || it.first.watched }.maxByOrNull { it.second }?.first

/** When an episode was last played to its end, not only marked watched; null when none was. */
private fun finishedAt(entries: List<Map.Entry<String, Progress>>): Long? =
    entries.filter { (key, p) -> p.watched && !p.onlyMarked && parseProgressKey(key).episode != null }.maxOfOrNull { it.value.updatedAt }

/**
 * Up next: titles with a resumable position, and series left after a finished episode that
 * have a next one. Newest first, without the ones taken off the row.
 */
fun LibraryData.continueWatching(): List<TitleRef> = newestFirst { id, entries ->
    resumable(entries).maxOfOrNull { it.value.updatedAt } ?: if (nextEpisode(id) != null) finishedAt(entries) else null
}

/** Series left after a finished episode, whether or not there is a next one, newest first. */
fun LibraryData.finishedSeries(): List<TitleRef> = newestFirst { _, entries ->
    if (resumable(entries).isEmpty()) finishedAt(entries) else null
}.take(FINISHED_MAX)

/** The titles [at] gives a time for, newest first, without the ones taken off Up next. */
private fun LibraryData.newestFirst(at: (id: String, entries: List<Map.Entry<String, Progress>>) -> Long?): List<TitleRef> {
    val latest = HashMap<String, Long>()
    for ((id, entries) in byTitle) if (id !in hiddenFromContinue) at(id, entries)?.let { latest[id] = it }
    val known = (history.map { it.title } + recent + titles.map { it.title }).reversed().associateBy { it.id }
    return latest.entries.sortedByDescending { it.value }.mapNotNull { known[it.key] }
}

/** The episode a series goes on with after a finished one; null while one is paused, or when none is known. */
fun LibraryData.nextEpisode(id: String): NextEpisode? =
    nextEpisodes[id]?.takeIf { entry(id, it.season, it.episode)?.watched != true && resumable(byTitle[id].orEmpty()).isEmpty() }

/** Where Up next carries on with a title: the paused playback, else the start of the next episode. */
fun LibraryData.upNextPoint(id: String): TitleProgress? =
    resumePoint(id) ?: nextEpisode(id)?.let { TitleProgress(it.season, it.episode, positionMs = 0, durationMs = null, watched = false) }

/**
 * The library with the next episode of each of its [finishedSeries] in [details], by title ID.
 * One that isn't out yet doesn't count. Nor does one of a show on the watchlist that came out
 * in the last two weeks and since the show was last watched: New episodes has that one.
 */
fun LibraryData.notingNext(details: Map<String, TitleDetail>, now: Long): LibraryData {
    val listed = titles.mapTo(HashSet()) { it.title.id }
    val next = HashMap(nextEpisodes)
    for (title in finishedSeries()) {
        // No episodes: they didn't load, so what was noted before stands.
        val found = details[title.id]?.takeIf { it.episodes.isNotEmpty() } ?: continue
        val detail = if (found.ref.id == title.id) found else found.copy(ref = title)
        val at = continuePoint(detail, this)
        val episode = detail.episodes.firstOrNull { it.season == at?.season?.toInt() && it.episode == at.episode.toInt() }
        val day = Release.date(episode?.released)
        val isNew = title.id in listed && day != null && releasedRecently(day, now) && day > utcDay(finishedAt(byTitle[title.id].orEmpty()) ?: 0)
        if (episode == null || isNew || (day != null && day > Release.today(now))) next.remove(title.id)
        else next[title.id] = NextEpisode(episode.season, episode.episode)
    }
    return if (next == nextEpisodes) this else copy(nextEpisodes = next)
}

/**
 * The library after a save from the player. A save made before the length is known keeps
 * the length saved earlier, so the progress bar and the time left stay.
 *
 * A finished one played again resumes like any other once it has run a minute: it is
 * unfinished until it reaches the end again. Opened and left within the minute, it stays
 * finished and nothing changes.
 *
 * A finished episode makes way for [next], the one after it, unless that was watched before.
 */
fun LibraryData.afterPlaying(
    title: TitleRef,
    season: Int?,
    episode: Int?,
    positionMs: Long,
    durationMs: Long?,
    watched: Boolean,
    now: Long,
    next: NextEpisode? = null,
): LibraryData {
    val key = progressKey(title.id, season, episode)
    val before = progress[key]
    if (before?.watched == true && !watched && positionMs < HISTORY_AFTER_MS) return this
    val entry = Progress(positionMs, durationMs ?: before?.durationMs, watched, now)
    return copy(
        progress = progress + (key to entry),
        hiddenFromContinue = hiddenFromContinue - title.id,
        history = historyAfterPlaying(title, season, episode, positionMs, watched, now),
        nextEpisodes = when {
            !watched -> nextEpisodes
            next == null -> nextEpisodes - title.id
            entry(title.id, next.season, next.episode)?.watched == true -> nextEpisodes
            else -> nextEpisodes + (title.id to next)
        },
    )
}

/**
 * The watchlist with the entry kept as [id] named as its details name it, [title]. It keeps
 * its place, or goes when [title] is already saved, so no title is listed twice.
 */
fun LibraryData.adopting(id: String, title: TitleRef): LibraryData {
    if (id == title.id || titles.none { it.title.id == id }) return this
    val known = titles.any { it.title.id == title.id }
    return copy(titles = if (known) titles.filterNot { it.title.id == id } else titles.map { if (it.title.id == id) it.copy(title = title) else it })
}

/**
 * The history after a save from the player: the movie or episode moves to the
 * top with the time. A playback joins only once it has run a minute or
 * finished, so opening one by mistake leaves no entry.
 */
fun LibraryData.historyAfterPlaying(title: TitleRef, season: Int?, episode: Int?, positionMs: Long, watched: Boolean, now: Long): List<HistoryEntry> {
    val same = { e: HistoryEntry -> e.title.id == title.id && e.season == season && e.episode == episode }
    if (history.none(same) && !watched && positionMs < HISTORY_AFTER_MS) return history
    return (listOf(HistoryEntry(title, season, episode, now)) + history.filterNot(same)).take(HISTORY_MAX)
}

/**
 * A first history from the progress saved before there was one: each movie or
 * episode played for a minute or to the end, newest first. Episodes only
 * marked watched (no position or length) and titles with no saved name are
 * left out.
 */
fun LibraryData.seededHistory(): List<HistoryEntry> {
    val known = (recent + titles.map { it.title }).reversed().associateBy { it.id }
    return progress.mapNotNull { (key, p) ->
        val played = p.positionMs >= HISTORY_AFTER_MS || (p.watched && p.durationMs != null)
        if (!played) return@mapNotNull null
        val k = parseProgressKey(key)
        val title = known[k.id] ?: return@mapNotNull null
        HistoryEntry(title, k.season, k.episode, p.updatedAt)
    }.sortedByDescending { it.at }.take(HISTORY_MAX)
}

const val HISTORY_AFTER_MS = 60_000L
const val HISTORY_MAX = 300
/** How many finished series are looked up for a next episode. */
private const val FINISHED_MAX = 30

/** Where a history entry stands now: "Watched", or the time left. */
fun LibraryData.historyStatus(e: HistoryEntry): String? {
    val p = entry(e.title.id, e.season, e.episode) ?: return null
    if (p.watched) return "Watched"
    val d = p.durationMs?.takeIf { it > 0 } ?: return null
    return timeLeft((d - p.positionMs).coerceAtLeast(0))
}

/** A day heading for the history: "Today", "Yesterday", "Wednesday 3 December", or with the year when it isn't this one. */
fun historyDay(at: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): String {
    fun day(ms: Long) = Calendar.getInstance(zone).apply { timeInMillis = ms }
    val a = day(at)
    val n = day(now)
    val sameYear = a.get(Calendar.YEAR) == n.get(Calendar.YEAR)
    if (sameYear && a.get(Calendar.DAY_OF_YEAR) == n.get(Calendar.DAY_OF_YEAR)) return "Today"
    val y = day(now).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (a.get(Calendar.YEAR) == y.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR)) return "Yesterday"
    val pattern = if (sameYear) "EEEE d MMMM" else "d MMMM yyyy"
    return SimpleDateFormat(pattern, Locale.UK).apply { timeZone = zone }.format(at)
}

/** The time of day in the TV's own style: "21:40" or "9:40 PM". */
fun historyTime(at: Long, zone: TimeZone = TimeZone.getDefault(), locale: Locale = Locale.getDefault()): String =
    java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, locale).apply { timeZone = zone }.format(at)

/** "19 min left", "1 h 48 min left", "Under a minute left". */
fun timeLeft(ms: Long): String {
    val minutes = ((ms + 59_999) / 60_000).toInt()
    if (ms < 60_000) return "Under a minute left"
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m min left"
        m == 0 -> "$h h left"
        else -> "$h h $m min left"
    }
}

/** Whether an episode's release date (date first, as the catalog gives it) falls within the [days] days up to [nowMs]. */
fun releasedRecently(released: String?, nowMs: Long, days: Int = 14): Boolean {
    val date = released?.take(10)?.takeIf { DATE.matches(it) } ?: return false
    return date in utcDay(nowMs - days * 86_400_000L)..utcDay(nowMs)
}

private fun utcDay(ms: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(ms)

private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
