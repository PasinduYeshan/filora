// Ported from android/app/src/main/java/com/yeshandev/kinematv/data/Settings.kt at 5570daf.
import Foundation
import Observation

public enum MetadataProvider: String, CaseIterable, Codable, Sendable {
    case cinemeta = "Cinemeta"
    case tmdb = "Tmdb"

    public var label: String { self == .cinemeta ? "Cinemeta" : "TMDB" }
}

public enum Indexer: String, CaseIterable, Codable, Sendable {
    case torrentio = "Torrentio"
    case peerflix = "Peerflix"

    public var label: String { rawValue }
}

/** How subtitles are drawn: white text with a soft shadow, or on a black box. */
public enum SubtitleStyle: String, CaseIterable, Codable, Sendable {
    case shadow = "Shadow"
    case box = "Box"

    public var label: String { self == .shadow ? "Soft shadow" : "Black box" }
}

public enum SubtitleSize: String, CaseIterable, Codable, Sendable {
    case small = "Small"
    case medium = "Medium"
    case large = "Large"

    public var label: String { rawValue }

    public var scale: Double {
        switch self {
        case .small: return 0.85
        case .medium: return 1
        case .large: return 1.2
        }
    }
}

/** What happens when an intro or recap starts. */
public enum SkipMode: String, CaseIterable, Codable, Sendable {
    case button = "Button"
    case auto = "Auto"
    case off = "Off"

    public var label: String {
        switch self {
        case .button: return "Show a button"
        case .auto: return "Skip automatically"
        case .off: return "Off"
        }
    }

    public var help: String {
        switch self {
        case .button: return "A Skip button appears in intros and recaps."
        case .auto: return "Intros and recaps are skipped without asking."
        case .off: return "Filora doesn't ask IntroDB."
        }
    }
}

/**
 * What Play on a title's page does: open the sources list, or start a source at
 * once. The best-source modes start the best one up to [maxResolution]; Best
 * keeps its stored name from when it had no limit, so it stays 4K.
 */
public enum PlayMode: String, CaseIterable, Codable, Sendable {
    case list = "List"
    case best = "Best"
    case best1080 = "Best1080"
    case account = "Account"

    public var label: String {
        switch self {
        case .list: return "Show the list"
        case .best: return "Best 4K"
        case .best1080: return "Best 1080p"
        case .account: return "From your account"
        }
    }

    public var help: String {
        switch self {
        case .list: return "You pick the source."
        case .best: return "The best source, up to 4K."
        case .best1080: return "The best source, up to 1080p. Starts sooner."
        case .account: return "Only what's in your debrid account, else the list."
        }
    }

    public var maxResolution: String? {
        switch self {
        case .best: return "2160p"
        case .best1080: return "1080p"
        default: return nil
        }
    }

    /// Play starts a source by itself, without showing the list first.
    public var startsAlone: Bool { self != .list }
}

public enum DebridService: String, CaseIterable, Codable, Sendable {
    case realDebrid = "RealDebrid"
    case allDebrid = "AllDebrid"
    case torBox = "TorBox"

    public var label: String {
        switch self {
        case .realDebrid: return "Real-Debrid"
        case .allDebrid: return "AllDebrid"
        case .torBox: return "TorBox"
        }
    }

    /** The key this service plays with. */
    public var secret: Secret {
        switch self {
        case .realDebrid: return .realDebrid
        case .allDebrid: return .allDebrid
        case .torBox: return .torBox
        }
    }
}

public struct Prefs: Sendable, Equatable {
    /** Ordered; the first active one is primary, the rest enrich. */
    public var providers: [MetadataProvider] = [.cinemeta, .tmdb]
    public var indexer: Indexer = .torrentio
    public var debrid: DebridService = .realDebrid
    /** Open sources in an external player app instead of the built-in one. */
    public var externalPlayer = false
    /** What Play does; the title page keeps a Sources button for the list when it starts one at once. */
    public var playMode: PlayMode = .list
    /** Count down to the next episode when the credits start, then play it. */
    public var autoplayNext = true
    /** Skip intros and recaps, using times from IntroDB; Off also stops asking it. */
    public var skipMode: SkipMode = .button
    /** ISO 639-1 codes, most wanted first; never empty. Used for subtitles and their search. */
    public var subtitleLanguages: [String] = ["en"]
    /** Turn on subtitles in the first available listed language when playback starts. */
    public var autoSubtitles = true
    /** ISO 639-1 code of the preferred audio, or nil for the file's own default. */
    public var audioLanguage: String?
    public var subtitleStyle: SubtitleStyle = .shadow
    public var subtitleSize: SubtitleSize = .medium

    public init() {}
}

/** The settings under the names they are saved with, here and in a backup. */
extension Prefs {
    /** [raw] read over [current]: a value that is missing or unknown stays as [current] has it. */
    init(raw: [String: Any], over current: Prefs) {
        func string(_ key: String) -> String? { raw[key] as? String }
        func bool(_ key: String, _ fallback: Bool) -> Bool { raw[key] as? Bool ?? fallback }
        self = current
        if let order = string("providers")?.split(separator: ",").compactMap({ MetadataProvider(rawValue: String($0)) }), !order.isEmpty {
            var seen = Set<MetadataProvider>()
            providers = (order + MetadataProvider.allCases).filter { seen.insert($0).inserted }
        }
        indexer = string("indexer").flatMap(Indexer.init(rawValue:)) ?? indexer
        debrid = string("debrid").flatMap(DebridService.init(rawValue:)) ?? debrid
        externalPlayer = bool("external_player", externalPlayer)
        playMode = string("play_mode").flatMap(PlayMode.init(rawValue:)) ?? playMode
        autoplayNext = bool("autoplay_next", autoplayNext)
        skipMode = string("skip_mode").flatMap(SkipMode.init(rawValue:)) ?? skipMode
        let languages = string("subtitle_languages")?.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty } ?? []
        if !languages.isEmpty { subtitleLanguages = languages }
        autoSubtitles = bool("subtitles_on", autoSubtitles)
        // Left out when the video's own default is used.
        audioLanguage = string("audio_language")
        subtitleStyle = string("subtitle_style").flatMap(SubtitleStyle.init(rawValue:)) ?? subtitleStyle
        subtitleSize = string("subtitle_size").flatMap(SubtitleSize.init(rawValue:)) ?? subtitleSize
    }

    var raw: [String: Any] {
        var raw: [String: Any] = [
            "providers": providers.map(\.rawValue).joined(separator: ","),
            "indexer": indexer.rawValue,
            "debrid": debrid.rawValue,
            "external_player": externalPlayer,
            "play_mode": playMode.rawValue,
            "autoplay_next": autoplayNext,
            "skip_mode": skipMode.rawValue,
            "subtitle_languages": subtitleLanguages.joined(separator: ","),
            "subtitles_on": autoSubtitles,
            "subtitle_style": subtitleStyle.rawValue,
            "subtitle_size": subtitleSize.rawValue,
        ]
        if let audioLanguage { raw["audio_language"] = audioLanguage }
        return raw
    }
}

/**
 * The user's settings, saved as JSON in Application Support with the same keys
 * the Android app keeps in its shared preferences. Readable from any thread;
 * SwiftUI views that read [state] update when it changes.
 */
public final class Settings: Observable, @unchecked Sendable {
    private let file: URL?
    private let storage: Locked<Prefs>
    /** True while the saved file is there but can't be read, as before the device is first unlocked. Nothing is written over it then. */
    private let unread: Locked<Bool>
    private let registrar = ObservationRegistrar()

    /** [dir] nil keeps the settings in memory only (tests, previews). */
    public init(dir: URL?) {
        file = dir?.appendingPathComponent("settings.json")
        let saved = Self.read(file)
        unread = Locked(saved == nil)
        storage = Locked(saved ?? Prefs())
    }

    public var state: Prefs {
        registrar.access(self, keyPath: \.state)
        return storage.current
    }

    /** The saved settings, the defaults when there are none yet; nil when the file is there but can't be read now. */
    private static func read(_ file: URL?) -> Prefs? {
        guard let file else { return Prefs() }
        let data: Data
        do {
            data = try Data(contentsOf: file)
        } catch let e as CocoaError where e.code == .fileReadNoSuchFile || e.code == .fileNoSuchFile {
            return Prefs()
        } catch {
            return nil
        }
        guard let raw = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { return Prefs() }
        return Prefs(raw: raw, over: Prefs())
    }

    /** Reads the saved file if it couldn't be read before. */
    public func reread() {
        guard unread.current, let saved = Self.read(file) else { return }
        registrar.withMutation(of: self, keyPath: \.state) {
            unread.withLock { waiting in
                guard waiting else { return }
                waiting = false
                storage.withLock { $0 = saved }
            }
        }
    }

    private static func encode(_ p: Prefs) -> Data? {
        try? JSONSerialization.data(withJSONObject: p.raw, options: [.sortedKeys, .prettyPrinted])
    }

    public func update(_ transform: (Prefs) -> Prefs) {
        reread()
        let next = registrar.withMutation(of: self, keyPath: \.state) {
            storage.withLock { p -> Prefs in
                p = transform(p)
                return p
            }
        }
        if let file, !unread.current, let data = Self.encode(next) {
            try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
            try? data.write(to: file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        }
    }
}
