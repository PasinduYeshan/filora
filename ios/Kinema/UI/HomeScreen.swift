import KinemaCore
import KinemaServices
import SwiftUI

/// Home: pick something to watch. Ported from HomeScreen in android/.../ui/HomeScreens.kt.
struct HomeScreen: View {
    @Environment(AppModel.self) private var app
    // Genre rows leave out what the Popular rows already show, as on the Shows and Movies tabs.
    @State private var popularShows: Set<String> = []
    @State private var popularMovies: Set<String> = []
    @State private var removing: TitleRef?

    var body: some View {
        let library = app.library.state
        let _ = app.settings.state.providers
        let continuing = library.continueWatching()
        let saved = library.titles.map(\.title)
        // Trending and Top rated need a provider that has them (TMDB); without one they are left out.
        let trending = app.catalog.listingSource(.trending) != nil
        let topRated = app.catalog.listingSource(.topRated) != nil
        let categories = app.catalog.categories()
        // Rows from what was watched: titles like the last one, and the genres watched most.
        let watched = library.historyTitles()
        let genreRows = library.genreRows()
        let popular: (Kind) -> Set<String> = { $0 == .movie ? popularMovies : popularShows }

        ScrollView {
            LazyVStack(alignment: .leading, spacing: Spacing.section) {
                if !continuing.isEmpty {
                    // A card opens the Resume screen, not the title page.
                    Shelf(title: "Continue watching", items: continuing, open: { app.open(.resume($0)) }, info: { resumeInfo(library, $0) }) { title in
                        Button(role: .destructive) {
                            removing = title
                        } label: {
                            Label("Remove from Continue watching", systemImage: "xmark.circle")
                        }
                        Button {
                            app.openTitle(title)
                        } label: {
                            Label("Episodes and more", systemImage: "info.circle")
                        }
                    }
                }
                if !saved.isEmpty {
                    Shelf(title: "Watchlist", items: saved, open: app.openTitle, info: { resumeInfo(library, $0) }) { WatchlistMenu(title: $0) }
                }
                if !categories.isEmpty {
                    CategoryRow(categories: categories)
                }
                if trending {
                    CatalogShelf(title: "Trending shows", kind: .series, listing: .trending)
                    CatalogShelf(title: "Trending movies", kind: .movie, listing: .trending)
                }
                if let last = watched.first, app.catalog.extrasActive {
                    SimilarShelf(title: last).id("because-\(last.id)")
                }
                CatalogShelf(title: "Popular shows", kind: .series, onLoaded: { popularShows = Set($0.map(\.id)) })
                if let row = genreRows.first {
                    CatalogShelf(title: row.title, kind: row.kind, genre: row.genre, exclude: popular(row.kind)).id("taste-\(row.genre)-\(row.kind)")
                }
                CatalogShelf(title: "Popular movies", kind: .movie, onLoaded: { popularMovies = Set($0.map(\.id)) })
                if genreRows.count > 1 {
                    let row = genreRows[1]
                    CatalogShelf(title: row.title, kind: row.kind, genre: row.genre, exclude: popular(row.kind)).id("taste-\(row.genre)-\(row.kind)")
                }
                if topRated {
                    CatalogShelf(title: "Top rated shows", kind: .series, listing: .topRated)
                    CatalogShelf(title: "Top rated movies", kind: .movie, listing: .topRated)
                }
                CatalogCredit()
            }
            .padding(.vertical, 16)
        }
        .navigationTitle("Kinema")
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
            Text("It leaves Continue watching but keeps its place and watched episodes. Playing it brings it back.")
        }
    }
}

/// Titles like the last one watched, from TMDB. Left out until it has some.
private struct SimilarShelf: View {
    let title: TitleRef
    @Environment(AppModel.self) private var app
    @State private var items: [TitleRef]?

    var body: some View {
        let library = app.library.state
        let saved = Set(library.titles.map(\.title.id))
        let list = items?.filter { $0.id != title.id && !saved.contains($0.id) } ?? []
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
