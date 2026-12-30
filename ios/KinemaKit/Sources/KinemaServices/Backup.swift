// The same rules as android/shared/.../data/Backup.kt; both are tested with its backup.json.
import Foundation
import KinemaCore

/** A backup file that can't be used; the message is for the user. */
public struct BackupError: LocalizedError, Equatable {
    public let message: String

    public init(message: String) { self.message = message }

    public var errorDescription: String? { message }
}

/** What restoring a backup changed: titles new to the watchlist, and films and episodes whose progress moved. */
public struct Restored: Sendable, Equatable {
    public let titles: Int
    public let played: Int

    public init(titles: Int, played: Int) {
        self.titles = titles
        self.played = played
    }

    public var summary: String {
        var parts: [String] = []
        if titles > 0 { parts.append(titles == 1 ? "1 title added to your watchlist" : "\(titles) titles added to your watchlist") }
        if played > 0 { parts.append(played == 1 ? "progress updated for 1 film or episode" : "progress updated for \(played) films and episodes") }
        guard !parts.isEmpty else { return "Your watchlist and progress were already up to date." }
        let text = parts.joined(separator: ", ")
        return text.prefix(1).uppercased() + text.dropFirst() + "."
    }
}

/**
 * One JSON file with the library, progress, history and settings, the same on
 * every Filora app. Keys and sign-ins are never in it.
 *
 * `{"app":"filora","format":1,"device":"ios","savedAt":…,"library":{…},"settings":{…}}`
 */
public struct Backup {
    public static let format = 1
    public static let maxBytes = 16 * 1024 * 1024
    /** This app's name in the file; the Android apps write "tv" and "phone". */
    public static let device = "ios"

    public let device: String?
    public let library: LibraryData
    let settings: [String: Any]

    private static let notABackup = BackupError(message: "This file isn't a Filora backup.")

    public static func fileName(_ now: Date = Date()) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return "filora-backup-\(f.string(from: now)).json"
    }

    public static func write(library: LibraryData, prefs: Prefs, now: Int? = nil) throws -> Data {
        let saved = try JSONSerialization.jsonObject(with: JSONEncoder().encode(library))
        return try JSONSerialization.data(withJSONObject: [
            "app": "filora", "format": format, "device": device, "savedAt": now ?? wallMs(), "library": saved, "settings": prefs.raw,
        ] as [String: Any])
    }

    public init(reading data: Data) throws {
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              root["app"] as? String == "filora", let format = root["format"] as? Int else { throw Self.notABackup }
        guard format <= Self.format else {
            throw BackupError(message: "This backup is from a newer Filora. Update this app, then restore it.")
        }
        guard let saved = root["library"] as? [String: Any],
              let bytes = try? JSONSerialization.data(withJSONObject: saved),
              let library = try? JSONDecoder().decode(LibraryData.self, from: bytes) else {
            throw BackupError(message: "This backup is damaged and can't be read.")
        }
        self.library = library
        device = root["device"] as? String
        settings = root["settings"] as? [String: Any] ?? [:]
    }

    /** Adds this backup to what is here and takes its settings. Nothing here is removed. */
    public func restore(library: Library, settings: Settings, secrets: SecretStore) -> Restored {
        let restored = library.restore(self.library)
        settings.update { $0.restoring(self.settings, sameDevice: device == Self.device, keepDebrid: secrets.has($0.debrid.secret)) }
        return restored
    }
}

extension LibraryData {
    /**
     * This library with a [saved] one added. The watchlists are joined, and where both
     * know a film or episode the one played last counts. That also decides, title by
     * title, whether it stays off Continue watching and which release and timing it keeps.
     */
    func restoring(_ saved: LibraryData, now: Int) -> LibraryData {
        let from = saved.tidied(now)
        func lastTouched(_ data: [String: [KeyedProgress]]) -> [String: Int] {
            data.compactMapValues { $0.map(\.value.updatedAt).max() }
        }
        let here = lastTouched(byTitle)
        let there = lastTouched(from.byTitle)
        func savedIsNewer(_ id: String) -> Bool { there[id] ?? .min > here[id] ?? .min }
        func join<T>(_ mine: [String: T], _ theirs: [String: T]) -> [String: T] {
            mine.merging(theirs.filter { mine[$0.key] == nil || savedIsNewer($0.key) }) { _, new in new }
        }

        var next = self
        var listed = Set(titles.map(\.title.id))
        next.titles = Self.newestFirst(titles + from.titles.filter { listed.insert($0.title.id).inserted }, \.addedAt)
        next.progress = progress.merging(from.progress) { mine, theirs in theirs.updatedAt > mine.updatedAt ? theirs : mine }
        var seen = Set<String>()
        let played = Self.newestFirst(history + (from.historyStarted || !from.history.isEmpty ? from.history : from.seededHistory()), \.at)
            .filter { seen.insert(progressKey($0.title.id, season: $0.season, episode: $0.episode)).inserted }
        next.history = Array(played.prefix(HISTORY_MAX))
        next.historyStarted = true
        var known = Set<String>()
        next.recent = Array((recent + from.recent).filter { known.insert($0.id).inserted }.prefix(30))
        next.lastRelease = join(lastRelease, from.lastRelease)
        next.nextEpisodes = join(nextEpisodes, from.nextEpisodes)
        // No timing here for a title played here since means it was set back to none.
        next.sync = sync.merging(from.sync.filter { savedIsNewer($0.key) || (sync[$0.key] == nil && byTitle[$0.key] == nil) }) { _, new in new }
        next.hiddenFromContinue = hiddenFromContinue.union(from.hiddenFromContinue).filter { id in
            if savedIsNewer(id) { return from.hiddenFromContinue.contains(id) }
            if here[id] ?? .min > there[id] ?? .min { return hiddenFromContinue.contains(id) }
            return true
        }
        let inHistory = Set(next.history.map(\.title.id))
        next.genres = from.genres.merging(genres) { _, mine in mine }.filter { inHistory.contains($0.key) }
        return next
    }

    /** Newest first; entries of the same time keep their order. */
    private static func newestFirst<T>(_ list: [T], _ time: KeyPath<T, Int>) -> [T] {
        list.enumerated().sorted {
            let (a, b) = ($0.element[keyPath: time], $1.element[keyPath: time])
            return a == b ? $0.offset < $1.offset : a > b
        }.map(\.element)
    }

    /** Without entries that name no title, and with no time later than [now], so a wrong clock can't win for good. */
    private func tidied(_ now: Int) -> LibraryData {
        func blank(_ s: String) -> Bool { s.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        func tidy(_ t: TitleRef) -> TitleRef {
            var t = t
            if let p = t.poster, !p.hasPrefix("https://") { t.poster = nil }
            return t
        }
        func time(_ ms: Int) -> Int { min(max(ms, 0), now) }
        var d = self
        d.titles = titles.filter { !blank($0.title.id) }.map { SavedTitle(title: tidy($0.title), addedAt: time($0.addedAt)) }
        d.progress = progress.filter { !blank($0.key) }.mapValues { p in
            WatchProgress(positionMs: max(p.positionMs, 0), durationMs: p.durationMs.flatMap { $0 > 0 ? $0 : nil }, watched: p.watched, updatedAt: time(p.updatedAt))
        }
        d.recent = recent.filter { !blank($0.id) }.map(tidy)
        d.history = history.filter { !blank($0.title.id) }.map { HistoryEntry(title: tidy($0.title), season: $0.season, episode: $0.episode, at: time($0.at)) }
        return d
    }
}

extension Prefs {
    /**
     * These settings with a backup's in their place; one that is missing or unknown stays
     * as it is here. The external player is a choice for one kind of device ([sameDevice]),
     * and a debrid service that has its key here stays in use ([keepDebrid]).
     */
    func restoring(_ saved: [String: Any], sameDevice: Bool, keepDebrid: Bool) -> Prefs {
        guard !saved.isEmpty else { return self }
        var next = Prefs(raw: saved, over: self)
        if !sameDevice { next.externalPlayer = externalPlayer }
        if keepDebrid { next.debrid = debrid }
        return next
    }
}
