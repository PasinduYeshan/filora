import KinemaCore
import KinemaServices
import SwiftUI

/// Home: pick something to watch. Ported from HomeScreen in android/.../ui/HomeScreens.kt.
struct HomeScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.pageShown) private var shown
    // Genre rows leave out what the Popular rows already show, as on the Shows and Movies tabs.
    @State private var popularShows: Set<String> = []
    @State private var popularMovies: Set<String> = []
    @State private var removing: TitleRef?
    // Trending lists feed the Spotlight and the Top 10 rows: loaded once here.
    @State private var trendingMovies: [TitleRef] = []
    @State private var trendingShows: [TitleRef] = []
    // Details give the backdrops, episode names and new episodes; most are cached already.
    @State private var details: [String: TitleDetail] = [:]
    /// Saved from the Spotlight itself: they stay in it, so the page doesn't change under the finger.
    @State private var savedHere: Set<String> = []
    @State private var now = Int(Date().timeIntervalSince1970 * 1000)

    var body: some View {
        let library = app.library.state
        let providers = app.settings.state.providers
        let continuing = library.continueWatching()
        // Series left after a finished episode: their details say whether there is a next one.
        let finished = library.finishedSeries()
        let continuingIds = Set(continuing.map(\.id))
        let saved = library.titles.map(\.title)
        let savedShows = saved.filter { $0.kind == .series }
        // Saved titles already in Up next are left out of Watchlist, so a title shows once.
        let savedRest = saved.filter { !continuingIds.contains($0.id) }
        let fresh = savedShows.filter { !continuingIds.contains($0.id) && watchlistInfo(library, $0, details[$0.id], now).highlight }
        let trending = app.catalog.listingSource(.trending) != nil
        let topRated = app.catalog.listingSource(.topRated) != nil
        let categories = app.catalog.categories()
        let inLibrary = Set(saved.map(\.id)).subtracting(savedHere).union(continuingIds)
        // A trending title counts by the ID its details give too, which is the one the library has.
        let isNew: (TitleRef) -> Bool = { !inLibrary.contains($0.id) && !inLibrary.contains(details[$0.id]?.ref.id ?? $0.id) }
        let picks = spotlightPicks(
            continuing: continuing, fresh: fresh,
            movies: trending ? trendingMovies.filter(isNew) : [], shows: trending ? trendingShows.filter(isNew) : []
        )
        // Rows from what was watched: titles like the last one, and the genres watched most.
        let watched = library.historyTitles()
        let genreRows = library.genreRows()
        let popular: (Kind) -> Set<String> = { $0 == .movie ? popularMovies : popularShows }
        let wanted = (picks.map(\.title) + continuing + finished + savedShows).reduce(into: [TitleRef]()) { list, t in
            if !list.contains(where: { $0.id == t.id }) { list.append(t) }
        }

        ScrollView {
            LazyVStack(alignment: .leading, spacing: Spacing.section) {
                if !picks.isEmpty {
                    Spotlight(picks: picks, details: details) { savedHere.insert($0.id); app.library.toggle($0) }
                }
                if !continuing.isEmpty {
                    UpNextShelf(items: continuing, details: details, onRemove: { removing = $0 })
                }
                if !fresh.isEmpty {
                    Shelf(title: "New episodes", items: fresh, open: app.openTitle, info: { watchlistInfo(library, $0, details[$0.id], now) }) { WatchlistMenu(title: $0) }
                }
                if trending, !trendingMovies.isEmpty {
                    RankedShelf(title: "Top 10 movies this week", items: trendingMovies)
                }
                if let last = watched.first, app.catalog.extrasActive {
                    SimilarShelf(title: last).id("because-\(last.id)")
                }
                if !savedRest.isEmpty {
                    Shelf(title: "Watchlist", items: savedRest, open: app.openTitle, info: { watchlistInfo(library, $0, details[$0.id], now) }) { WatchlistMenu(title: $0) }
                }
                if trending, !trendingShows.isEmpty {
                    RankedShelf(title: "Top 10 shows this week", items: trendingShows)
                }
                if let row = genreRows.first {
                    CatalogShelf(title: row.title, kind: row.kind, genre: row.genre, exclude: popular(row.kind)).id("taste-\(row.genre)-\(row.kind)")
                }
                if !categories.isEmpty {
                    CategoryRow(categories: categories)
                }
                CatalogShelf(title: "Popular movies", kind: .movie, onLoaded: { popularMovies = Set($0.map(\.id)) })
                if genreRows.count > 1 {
                    let row = genreRows[1]
                    CatalogShelf(title: row.title, kind: row.kind, genre: row.genre, exclude: popular(row.kind)).id("taste-\(row.genre)-\(row.kind)")
                }
                CatalogShelf(title: "Popular shows", kind: .series, onLoaded: { popularShows = Set($0.map(\.id)) })
                if topRated {
                    CatalogShelf(title: "Top rated movies", kind: .movie, listing: .topRated)
                    CatalogShelf(title: "Top rated shows", kind: .series, listing: .topRated)
                }
                CatalogCredit()
            }
            .padding(.top, picks.isEmpty ? Spacing.firstRow : 0)
            .padding(.bottom, 16)
        }
        // The Spotlight runs edge to edge under the tab bar, as on the TV.
        .ignoresSafeArea(edges: picks.isEmpty ? [] : .top)
        .pageTitle("Filora")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(picks.isEmpty || !shown ? .automatic : .hidden, for: .navigationBar)
        .onAppear { now = Int(Date().timeIntervalSince1970 * 1000) }
        .onChange(of: shown) { now = Int(Date().timeIntervalSince1970 * 1000) }
        .task(id: "\(providers.map(\.rawValue))|\(trending)") {
            guard trending else { return }
            let catalog = app.catalog
            if let m = try? await catalog.listing(.movie, .trending) { trendingMovies = m }
            if let s = try? await catalog.listing(.series, .trending) { trendingShows = s }
        }
        .task(id: wanted.map(\.id)) {
            for t in wanted where details[t.id] == nil {
                if let d = try? await app.catalog.detail(t) {
                    details[t.id] = d
                    app.library.adopt(t.id, d.ref)
                }
            }
        }
        .onChange(of: NextKey(progress: library.progress, titles: library.titles, known: finished.count { details[$0.id] != nil }), initial: true) {
            app.library.noteNext(details)
        }
        .task(id: watched.map(\.id)) {
            // Genres of titles played before they were kept: one light request each, once.
            for ref in watched where app.library.state.genres[ref.id] == nil {
                guard let genres = try? await app.catalog.genresOf(ref) else { continue }
                app.library.noteGenres(ref.id, genres)
            }
        }
        .confirmationDialog(
            removing.map { "Remove \($0.name)?" } ?? "",
            isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
            titleVisibility: .visible,
            presenting: removing
        ) { title in
            Button("Remove", role: .destructive) { app.library.hideFromContinue(title.id) }
            Button("Keep it", role: .cancel) {}
        } message: { _ in
            Text("It leaves Up next but keeps its place and watched episodes. Playing it brings it back.")
        }
    }
}

/// When the next episodes of the finished series are looked at again.
private struct NextKey: Equatable {
    let progress: [String: WatchProgress]
    let titles: [SavedTitle]
    let known: Int
}

/// Titles like the last one watched, from TMDB. Left out until it has some.
private struct SimilarShelf: View {
    let title: TitleRef
    @Environment(AppModel.self) private var app
    @State private var items: [TitleRef]?

    var body: some View {
        let library = app.library.state
        let saved = Set(library.titles.map(\.title.id))
        let list = items?.filter { $0.id != title.id && !saved.contains(app.catalog.resolved($0).id) } ?? []
        Group {
            if !list.isEmpty {
                Shelf(title: "Because you watched \(title.name)", items: list, open: app.openTitle, info: { resumeInfo(library, $0) }) { WatchlistMenu(title: $0) }
            }
        }
        .task(id: title.id) {
            items = (try? await app.catalog.similar(title)) ?? []
        }
    }
}
