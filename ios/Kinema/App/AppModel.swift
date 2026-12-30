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

/// A source the player left; `failed` when it couldn't play.
struct Switched {
    let target: PlayTarget
    let stream: StreamCandidate
    let failed: Bool
    var failedKeys: Set<String> = []
}

/// Pages a tab can open on top of itself.
enum Route: Hashable {
    case title(TitleRef)
    case resume(TitleRef)
    /// The sources of a film or episode. `autoPlay`: start the best one at once (next-episode countdown).
    /// `choose`: only the list, even when Play is set to start a source by itself.
    case sources(PlayTarget, autoPlay: Bool = false, fromStart: Bool = false, choose: Bool = false)
    case category(Category, Kind?)
}

/// The tabs. Search is drawn apart, as the round button at the end of the tab bar;
/// Settings is not a tab but a sheet behind the gear on every tab's first page.
enum AppTab: String, CaseIterable, Identifiable {
    case home = "Home", movies = "Movies", shows = "Shows", watchlist = "Watchlist", search = "Search"
    var id: String { rawValue }
    var icon: String {
        switch self {
        case .home: "house"
        case .movies: "film"
        case .shows: "tv"
        case .watchlist: "bookmark"
        case .search: "magnifyingglass"
        }
    }
}

/// What the last check of a saved key found.
enum AccountCheck: Equatable {
    case checking, ok, failed(String)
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

    var tab: AppTab = .home
    /// Each tab's own stack of pages.
    var paths: [AppTab: [Route]] = [:]
    /// Settings, shown as a sheet over every tab, and the pages open in it. On the Mac it is a window
    /// of its own, and counts as open until the main window is in front again.
    var settingsOpen = false
    var settingsPath: [SettingsPage] = []
    /// Goes up each time a page asks for Settings, so a window already open behind comes to the front.
    private(set) var settingsAsked = 0
    /// Each saved key's last check, so the Settings list and the key's own page agree. Nil: not checked yet.
    var accountChecks: [Secret: AccountCheck] = [:]
    /// The video playing, shown full screen over everything, or in its small window while you browse.
    var playing: PlayRequest?
    /// The video goes on in the Picture in Picture window: the player is put away, and the pages are on show.
    var floating = false
    /// The player has the screen.
    var watching: Bool { playing != nil && !floating }

    /// The session of the video playing, for the menus on the Mac.
    var player: PlayerModel?
    /// What Unmute goes back to on the Mac, kept from one video to the next.
    @ObservationIgnored var volumeBeforeMute: Float = 1
    /// Set by a list opened from the player, with that page's own mark: Back carries on with the video.
    @ObservationIgnored var carryOn: (page: UUID, run: () -> Void)?

    /// The source the player left for the list (Other sources, or after it failed). Read once by that list.
    var switched: Switched?
    /// The audio and subtitle tracks of the episode just left for the next one, by title ID.
    var carriedTracks: (titleId: String, tracks: [Track])?
    /// The playback speed of the episode just left for the next one, by title ID.
    var carriedSpeed: (titleId: String, speed: Float)?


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

    /// No debrid account, or its last check failed: Filora can't play yet, and the way to Settings says so.
    var needsSetup: Bool {
        let _ = secrets.revision
        let secret = settings.state.debrid.secret
        if !secrets.has(secret) { return true }
        if case .failed = accountChecks[secret] { return true }
        return false
    }

    // MARK: Navigation

    /// Shows a tab; picking the one already open goes back to its first page.
    func go(_ tab: AppTab) {
        if self.tab == tab { paths[tab] = [] } else { self.tab = tab }
    }

    /// One page back on this tab.
    func back() {
        if let carryOn { return carryOn.run() }
        if paths[tab]?.isEmpty == false { paths[tab]?.removeLast() }
    }

    /// The Mac's window closed. Opened again it builds its pages anew, and a list of sources could
    /// start one by itself, so each tab is left at the page before.
    func windowClosed() {
        for (tab, path) in paths {
            guard case .sources? = path.last else { continue }
            var left = path
            PlayerModel.dropPlayPages(&left)
            paths[tab] = left
        }
    }

    /// Opens Settings, at `page` when one is given.
    func openSettings(_ page: SettingsPage? = nil) {
        settingsPath = page.map { [$0] } ?? []
        settingsOpen = true
        settingsAsked += 1
    }

    /// Checks a saved key with its service and keeps what it found in `accountChecks`.
    func checkAccount(_ secret: Secret) async {
        guard let token = secrets.get(secret), secrets.has(secret) else {
            accountChecks[secret] = nil
            return
        }
        accountChecks[secret] = .checking
        let found: AccountCheck?
        do {
            switch secret {
            case .realDebrid: try await playback.check(.realDebrid)
            case .allDebrid: try await playback.check(.allDebrid)
            case .torBox: try await playback.check(.torBox)
            case .tmdb: try await catalog.checkTmdb()
            case .openSubtitlesKey: try await openSubtitles.checkKey()
            case .openSubtitlesUser, .openSubtitlesPassword: break
            }
            found = .ok
        } catch is CancellationError {
            found = nil
        } catch {
            found = .failed(error.localizedDescription.isEmpty ? "The service didn't accept it." : error.localizedDescription)
        }
        // A key replaced while this one was checked gets its own check.
        if secrets.get(secret) == token { accountChecks[secret] = found }
    }

    /// Opens a page on this tab; the one already on top isn't opened twice.
    func open(_ route: Route) {
        let path = paths[tab] ?? []
        if case .title(let ref) = route {
            paths[tab] = opening(ref, on: path)
        } else if path.last != route {
            paths[tab] = path + [route]
        }
    }

    func openTitle(_ ref: TitleRef) { open(.title(ref)) }

    /// Another film of the open one's collection, in its page's place: Back leaves for where the first was opened.
    func swapTitle(_ ref: TitleRef) {
        var path = paths[tab] ?? []
        if case .title? = path.last { path.removeLast() }
        paths[tab] = opening(ref, on: path)
    }

    /// A title already open on this stack is gone back to, as it was left, and not opened a second
    /// time. Lists and details can know it by different IDs, so the ones they resolve to are compared.
    func opening(_ ref: TitleRef, on path: [Route]) -> [Route] {
        let id = catalog.resolved(ref).id
        let at = path.lastIndex { route in
            guard case .title(let open) = route else { return false }
            return catalog.resolved(open).id == id
        }
        guard let at else { return path + [.title(ref)] }
        return Array(path[...at])
    }

    /// Every video plays on the one engine, so one still in the small window ends first, and its place is saved.
    func play(_ request: PlayRequest) {
        player?.close()
        floating = false
        playing = request
    }

    /// The player of `request` is done. Another video may have taken its place already.
    func playerClosed(_ request: PlayRequest) {
        guard playing?.id == request.id else { return }
        playing = nil
        floating = false
    }

    /// Starts loading a title, so opening it is quick.
    func prefetch(_ ref: TitleRef) {
        guard !catalog.hasDetail(ref) else { return }
        catalog.prefetch(ref) { _ in }
    }
}
