import KinemaCore
import KinemaServices
import SwiftUI

/**
 * Movies or Shows: the filters, popular, trending and top rated titles, then
 * one row per genre. Ported from BrowseScreen in android/.../ui/HomeScreens.kt.
 */
struct BrowseScreen: View {
    let kind: Kind

    @Environment(AppModel.self) private var app
    // Genre rows leave out what the Popular row already shows, so rows don't repeat.
    @State private var popularIds: Set<String> = []

    var body: some View {
        let _ = app.settings.state.providers
        let noun = kind == .movie ? "movies" : "shows"
        let trending = app.catalog.listingSource(.trending) != nil
        let topRated = app.catalog.listingSource(.topRated) != nil
        let sorts = app.catalog.findSorts(kind, Filters())
        ScrollView {
            LazyVStack(alignment: .leading, spacing: Spacing.section) {
                // The filters, as on the Find page: a pick opens it with that set.
                FilterBar(
                    kind: kind, filters: Filters(), sorts: sorts, sort: sorts.first,
                    onFilters: { app.open(.find($0, kind, nil)) },
                    onSort: { app.open(.find(Filters(), kind, $0)) }
                )
                CatalogShelf(title: "Popular \(noun)", kind: kind, onLoaded: { popularIds = Set($0.map(\.id)) })
                if trending { CatalogShelf(title: "Trending \(noun)", kind: kind, listing: .trending) }
                if topRated { CatalogShelf(title: "Top rated \(noun)", kind: kind, listing: .topRated) }
                ForEach(Genre.rows(kind), id: \.self) { genre in
                    CatalogShelf(title: genre.label, kind: kind, genre: genre, exclude: popularIds)
                }
                CatalogCredit()
            }
            .padding(.vertical, 16)
        }
        .navigationTitle(kindLabel(kind))
    }
}
