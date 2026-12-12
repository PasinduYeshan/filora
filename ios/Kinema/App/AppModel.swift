import AetherEngine
import Foundation
import KinemaCore
import KinemaServices
import Observation

/**
 * What the player needs. `url` is the debrid link: memory only, never logged,
 * saved or put in a route. `fallbacks` are the sources to try in turn if this
 * one won't start; `triedBefore` how many were tried before this one, and
 * `failed` the keys of those that wouldn't start.
 */
struct PlayRequest: Identifiable {
    let id = UUID()
    let target: PlayTarget
    let url: URL
    let stream: StreamCandidate
    let fileName: String
    var fromStart = false
    var fallbacks: [StreamCandidate] = []
    var triedBefore = 0
    var failed: Set<String> = []
}

/// One source of one torrent: its info hash and file index.
func streamKey(_ s: StreamCandidate) -> String { "\(s.infoHash):\(s.fileIndex.map(String.init) ?? "nil")" }

/// A source the player left: `stream` is its `streamKey`; `failed` when it couldn't play.
struct Switched {
    let target: PlayTarget
    let stream: String
    let failed: Bool
    var failedKeys: Set<String> = []
}

/// Pages a tab can open on top of itself.
enum Route: Hashable {
    case title(TitleRef)
    case resume(TitleRef)
    /// The sources of a film or episode. `autoPlay`: start the best one at once (next-episode countdown).
    case sources(PlayTarget, autoPlay: Bool = false, fromStart: Bool = false)
    case category(Category, Kind?)
    case find(Filters, Kind, Sort?)
}

enum Tab: String, CaseIterable, Identifiable {
    case home = "Home", movies = "Movies", shows = "Shows", search = "Search", watchlist = "Watchlist", settings = "Settings"
    var id: String { rawValue }
    var icon: String {
        switch self {
        case .home: "house"
        case .movies: "film"
        case .shows: "tv"
        case .search: "magnifyingglass"
        case .watchlist: "bookmark"
        case .settings: "gearshape"
        }
    }
}

/// The app's single instances, and what screens hand each other. There is no DI framework.
@MainActor
@Observable
final class AppModel {
    let secrets: SecretStore
    let settings: Settings
    let library: Library
    let catalog: Catalog
    let recentSearches: RecentSearches
    let playback: Playback
    let openSubtitles: OpenSubtitles
    let introDb = IntroDb()
    /// One engine for the app's lifetime, as AetherEngine asks.
    let engine: AetherEngine

    var tab: Tab = .home
    /// Each tab's own stack of pages.
    var paths: [Tab: [Route]] = [:]
    /// The video playing, shown full screen over everything.
    var playing: PlayRequest?

    /// The source the player left for the list (Other sources, or after it failed). Read once by that list.
    var switched: Switched?
    /// The audio and subtitle tracks of the episode just left for the next one, by title ID.
    var carriedTracks: (titleId: String, tracks: [Track])?

    @ObservationIgnored private var prefetching: [String: Task<Void, Never>] = [:]

    init() {
        let support = (try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true))
            .map { $0.appendingPathComponent("Kinema", isDirectory: true) }
        if let support { try? FileManager.default.createDirectory(at: support, withIntermediateDirectories: true) }
        let secrets = SecretStore()
        let settings = Settings(dir: support)
        self.secrets = secrets
        self.settings = settings
        library = Library(dir: support)
        catalog = Catalog(settings: settings, secrets: secrets)
        recentSearches = RecentSearches(dir: support)
        playback = Playback(settings: settings, secrets: secrets)
        openSubtitles = OpenSubtitles(
            apiKey: { secrets.get(.openSubtitlesKey) },
            login: {
                guard let user = secrets.get(.openSubtitlesUser), !user.isEmpty,
                      let password = secrets.get(.openSubtitlesPassword), !password.isEmpty else { return nil }
                return (user, password)
            }
        )
        do {
            engine = try AetherEngine()
        } catch {
            fatalError("The video engine could not start: \(error)")
        }
        // The Keychain is slow to answer the first time; read the keys off the main thread.
        Task.detached(priority: .utility) { secrets.warm() }
    }

    // MARK: Navigation

    func open(_ route: Route, in tab: Tab? = nil) {
        paths[tab ?? self.tab, default: []].append(route)
    }

    func openTitle(_ ref: TitleRef) { open(.title(ref)) }

    func play(_ request: PlayRequest) { playing = request }

    /// Starts loading a title shown on screen, after a moment, so opening it is quick.
    func prefetchSoon(_ ref: TitleRef) {
        guard prefetching[ref.id] == nil, !catalog.hasDetail(ref) else { return }
        prefetching[ref.id] = Task { [catalog] in
            try? await Task.sleep(for: .milliseconds(400))
            guard !Task.isCancelled else { return }
            catalog.prefetch(ref) { _ in }
        }
    }
}
