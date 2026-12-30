// Ported from android/app/src/main/java/com/yeshandev/kinematv/data/WatchState.kt at 5570daf.
import Foundation
import KinemaCore

/** One saved playback of a title: which episode (none for a movie) and how far it got. */
public struct TitleProgress: Sendable, Equatable {
    public let season: Int?
    public let episode: Int?
    public let positionMs: Int
    public let durationMs: Int?
    public let watched: Bool

    public init(season: Int?, episode: Int?, positionMs: Int, durationMs: Int?, watched: Bool) {
        self.season = season
        self.episode = episode
        self.positionMs = positionMs
        self.durationMs = durationMs
        self.watched = watched
    }

    public var unfinished: Bool { !watched && positionMs > 0 }

    /** How far in, 0...1, for an unfinished playback with a known length. */
    public var fraction: Double? {
        guard unfinished, let d = durationMs, d > 0 else { return nil }
        return min(1, max(0, Double(positionMs) / Double(d)))
    }

    public var leftMs: Int? {
        guard unfinished, let d = durationMs, d > 0 else { return nil }
        return max(0, d - positionMs)
    }

    /** "S1 E3", or nil for a movie. */
    public var episodeLabel: String? { KinemaServices.episodeLabel(season, episode) }
}

public func episodeLabel(_ season: Int?, _ episode: Int?) -> String? {
    guard let season, let episode else { return nil }
    return "S\(season) E\(episode)"
}

public extension LibraryData {
    private func playbacks(_ entries: [KeyedProgress]) -> [(TitleProgress, Int)] {
        entries.map { kp in
            let k = parseProgressKey(kp.key)
            let p = kp.value
            return (TitleProgress(season: k.season, episode: k.episode, positionMs: p.positionMs, durationMs: p.durationMs, watched: p.watched), p.updatedAt)
        }
    }

    /**
     * The playbacks of a title that stopped partway and still resume. One left before another
     * episode was finished does not: that series carries on after the finished one instead.
     * Marking an earlier episode watched, without playing it, leaves a paused later one be.
     */
    private func resumable(_ entries: [KeyedProgress]) -> [KeyedProgress] {
        func isEarlier(_ key: String, than other: String) -> Bool {
            let (a, b) = (parseProgressKey(key), parseProgressKey(other))
            return (a.season ?? -1, a.episode ?? -1) < (b.season ?? -1, b.episode ?? -1)
        }
        let finished = entries.filter(\.value.watched)
        return entries.filter { e in
            !e.value.watched && e.value.positionMs > 0 && !finished.contains {
                $0.value.updatedAt >= e.value.updatedAt && !(onlyMarked($0.value) && isEarlier($0.key, than: e.key))
            }
        }
    }

    /** Whether this movie or episode of the title stopped partway and still resumes. */
    func resumable(_ id: String, season: Int?, episode: Int?) -> Bool {
        let key = progressKey(id, season: season, episode: episode)
        return resumable(byTitle[id] ?? []).contains { $0.key == key }
    }

    /** The resumable playback of a title (any episode) touched last: where Continue watching resumes. */
    func resumePoint(_ id: String) -> TitleProgress? {
        lastBy(playbacks(resumable(byTitle[id] ?? [])))
    }

    /** The playback of a title touched last, finished or not; nil when it was never played. */
    func lastPlayed(_ id: String) -> TitleProgress? {
        lastBy(playbacks(byTitle[id] ?? []).filter { $0.0.unfinished || $0.0.watched })
    }

    /** Kotlin's maxByOrNull: the first of the latest. */
    private func lastBy(_ list: [(TitleProgress, Int)]) -> TitleProgress? {
        var best: (TitleProgress, Int)?
        for item in list where best == nil || item.1 > best!.1 { best = item }
        return best?.0
    }

    /** Marked watched from a list, not played: such an entry has no position or length. */
    private func onlyMarked(_ p: WatchProgress) -> Bool { p.watched && p.positionMs == 0 && p.durationMs == nil }

    /** When an episode was last played to its end, not only marked watched; nil when none was. */
    private func finishedAt(_ entries: [KeyedProgress]) -> Int? {
        entries.filter { $0.value.watched && !onlyMarked($0.value) && parseProgressKey($0.key).episode != nil }.map(\.value.updatedAt).max()
    }

    /**
     * Up next: titles with a resumable position, and series left after a finished episode that
     * have a next one. Newest first, without the ones taken off the row.
     */
    func continueWatching() -> [TitleRef] {
        newestFirst { id, entries in
            resumable(entries).map(\.value.updatedAt).max() ?? (nextEpisode(id) != nil ? finishedAt(entries) : nil)
        }
    }

    /** Series left after a finished episode, whether or not there is a next one, newest first. */
    func finishedSeries() -> [TitleRef] {
        Array(newestFirst { _, entries in resumable(entries).isEmpty ? finishedAt(entries) : nil }.prefix(FINISHED_MAX))
    }

    /** The titles [at] gives a time for, newest first, without the ones taken off Up next. */
    private func newestFirst(_ at: (String, [KeyedProgress]) -> Int?) -> [TitleRef] {
        var latest: [String: Int] = [:]
        for (id, entries) in byTitle where !hiddenFromContinue.contains(id) { latest[id] = at(id, entries) }
        // Later entries win, so the first copy of a title in history counts most.
        var known: [String: TitleRef] = [:]
        for t in (history.map(\.title) + recent + titles.map(\.title)).reversed() { known[t.id] = t }
        return latest.sorted { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }.compactMap { known[$0.key] }
    }

    /** The episode a series goes on with after a finished one; nil while one is paused, or when none is known. */
    func nextEpisode(_ id: String) -> NextEpisode? {
        guard let next = nextEpisodes[id], entry(id, season: next.season, episode: next.episode)?.watched != true, resumable(byTitle[id] ?? []).isEmpty else { return nil }
        return next
    }

    /** Where Up next carries on with a title: the paused playback, else the start of the next episode. */
    func upNextPoint(_ id: String) -> TitleProgress? {
        resumePoint(id) ?? nextEpisode(id).map { TitleProgress(season: $0.season, episode: $0.episode, positionMs: 0, durationMs: nil, watched: false) }
    }

    /**
     * The library with the next episode of each of its [finishedSeries] in [details], by title ID.
     * One that isn't out yet doesn't count. Nor does one of a show on the watchlist that came out
     * in the last two weeks and since the show was last watched: New episodes has that one.
     */
    func notingNext(_ details: [String: TitleDetail], now: Int) -> LibraryData {
        let listed = Set(titles.map(\.title.id))
        var next = nextEpisodes
        for title in finishedSeries() {
            // No episodes: they didn't load, so what was noted before stands.
            guard var detail = details[title.id], !detail.episodes.isEmpty else { continue }
            if detail.ref.id != title.id { detail.ref = title }
            let at = continuePoint(detail, self)
            let episode = detail.episodes.first { $0.season == at?.season && $0.episode == at?.episode }
            let day = Release.date(episode?.released)
            let isNew = day.map { listed.contains(title.id) && releasedRecently($0, nowMs: now) && $0 > utcDay(finishedAt(byTitle[title.id] ?? []) ?? 0) } ?? false
            let isOut = day.map { $0 <= Release.today(now) } ?? true
            next[title.id] = episode.flatMap { isNew || !isOut ? nil : NextEpisode(season: $0.season, episode: $0.episode) }
        }
        var data = self
        if next != nextEpisodes { data.nextEpisodes = next }
        return data
    }

    /**
     * The library after a save from the player. A save made before the length is known keeps
     * the length saved earlier, so the progress bar and the time left stay.
     *
     * A finished one played again resumes like any other once it has run a minute: it is
     * unfinished until it reaches the end again. Opened and left within the minute, it stays
     * finished and nothing changes.
     *
     * A finished episode makes way for [following], the one after it, unless that was watched before.
     */
    func afterPlaying(_ title: TitleRef, season: Int?, episode: Int?, positionMs: Int, durationMs: Int?, watched: Bool, now: Int, next following: NextEpisode? = nil) -> LibraryData {
        let key = progressKey(title.id, season: season, episode: episode)
        let before = progress[key]
        if before?.watched == true && !watched && positionMs < HISTORY_AFTER_MS { return self }
        var next = self
        next.progress[key] = WatchProgress(positionMs: positionMs, durationMs: durationMs ?? before?.durationMs, watched: watched, updatedAt: now)
        next.hiddenFromContinue.remove(title.id)
        next.history = historyAfterPlaying(title, season: season, episode: episode, positionMs: positionMs, watched: watched, now: now)
        if watched {
            if let following {
                if entry(title.id, season: following.season, episode: following.episode)?.watched != true { next.nextEpisodes[title.id] = following }
            } else {
                next.nextEpisodes[title.id] = nil
            }
        }
        return next
    }

    /**
     * The watchlist with the entry kept as [id] named as its details name it, [title]. It keeps
     * its place, or goes when [title] is already saved, so no title is listed twice.
     */
    func adopting(_ id: String, _ title: TitleRef) -> LibraryData {
        guard id != title.id, let at = titles.firstIndex(where: { $0.title.id == id }) else { return self }
        var next = self
        if titles.contains(where: { $0.title.id == title.id }) { next.titles.remove(at: at) }
        else { next.titles[at] = SavedTitle(title: title, addedAt: titles[at].addedAt) }
        return next
    }

    /**
     * The history after a save from the player: the movie or episode moves to the
     * top with the time. A playback joins only once it has run a minute or
     * finished, so opening one by mistake leaves no entry.
     */
    func historyAfterPlaying(_ title: TitleRef, season: Int?, episode: Int?, positionMs: Int, watched: Bool, now: Int) -> [HistoryEntry] {
        let same = { (e: HistoryEntry) in e.title.id == title.id && e.season == season && e.episode == episode }
        if !history.contains(where: same) && !watched && positionMs < HISTORY_AFTER_MS { return history }
        return Array(([HistoryEntry(title: title, season: season, episode: episode, at: now)] + history.filter { !same($0) }).prefix(HISTORY_MAX))
    }

    /**
     * A first history from the progress saved before there was one: each movie or
     * episode played for a minute or to the end, newest first. Episodes only
     * marked watched (no position or length) and titles with no saved name are
     * left out.
     */
    func seededHistory() -> [HistoryEntry] {
        var known: [String: TitleRef] = [:]
        for t in (recent + titles.map(\.title)).reversed() { known[t.id] = t }
        let entries = progress.compactMap { key, p -> HistoryEntry? in
            let played = p.positionMs >= HISTORY_AFTER_MS || (p.watched && p.durationMs != nil)
            guard played else { return nil }
            let k = parseProgressKey(key)
            guard let title = known[k.id] else { return nil }
            return HistoryEntry(title: title, season: k.season, episode: k.episode, at: p.updatedAt)
        }
        return Array(entries.sorted { $0.at > $1.at }.prefix(HISTORY_MAX))
    }

    /** Where a history entry stands now: "Watched", or the time left. */
    func historyStatus(_ e: HistoryEntry) -> String? {
        guard let p = entry(e.title.id, season: e.season, episode: e.episode) else { return nil }
        if p.watched { return "Watched" }
        guard let d = p.durationMs, d > 0 else { return nil }
        return timeLeft(max(0, d - p.positionMs))
    }
}

public let HISTORY_AFTER_MS = 60_000
public let HISTORY_MAX = 300
/** How many finished series are looked up for a next episode. */
private let FINISHED_MAX = 30

/** A day heading for the history: "Today", "Yesterday", "Wednesday 3 December", or with the year when it isn't this one. */
public func historyDay(_ at: Int, now: Int, zone: TimeZone = .current) -> String {
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = zone
    let a = Date(timeIntervalSince1970: Double(at) / 1000)
    let n = Date(timeIntervalSince1970: Double(now) / 1000)
    if cal.isDate(a, inSameDayAs: n) { return "Today" }
    if let y = cal.date(byAdding: .day, value: -1, to: n), cal.isDate(a, inSameDayAs: y) { return "Yesterday" }
    let sameYear = cal.component(.year, from: a) == cal.component(.year, from: n)
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_GB")
    f.timeZone = zone
    f.dateFormat = sameYear ? "EEEE d MMMM" : "d MMMM yyyy"
    return f.string(from: a)
}

/** The time of day in the device's own style: "21:40" or "9:40 PM". */
public func historyTime(_ at: Int, zone: TimeZone = .current, locale: Locale = .current) -> String {
    let f = DateFormatter()
    f.locale = locale
    f.timeZone = zone
    f.dateStyle = .none
    f.timeStyle = .short
    return f.string(from: Date(timeIntervalSince1970: Double(at) / 1000))
}

/** "19 min left", "1 h 48 min left", "Under a minute left". */
public func timeLeft(_ ms: Int) -> String {
    let minutes = (ms + 59_999) / 60_000
    if ms < 60_000 { return "Under a minute left" }
    let h = minutes / 60
    let m = minutes % 60
    if h == 0 { return "\(m) min left" }
    if m == 0 { return "\(h) h left" }
    return "\(h) h \(m) min left"
}

/** Whether an episode's release date (date first, as the catalog gives it) falls within the [days] days up to [nowMs]. */
public func releasedRecently(_ released: String?, nowMs: Int, days: Int = 14) -> Bool {
    guard let released, released.count >= 10 else { return false }
    let date = String(released.prefix(10))
    guard date.range(of: #"^\d{4}-\d{2}-\d{2}$"#, options: .regularExpression) != nil else { return false }
    return date >= utcDay(nowMs - days * 86_400_000) && date <= utcDay(nowMs)
}

private func utcDay(_ ms: Int) -> String {
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_US_POSIX")
    f.timeZone = TimeZone(identifier: "UTC")
    f.dateFormat = "yyyy-MM-dd"
    return f.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
}
