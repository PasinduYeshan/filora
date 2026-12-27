import KinemaCore
import SwiftUI

/// A tab's first page.
struct RootPage: View {
    let tab: AppTab

    var body: some View {
        switch tab {
        case .home: HomeScreen()
        case .movies: BrowseScreen(kind: .movie)
        case .shows: BrowseScreen(kind: .series)
        case .watchlist: LibraryScreen()
        case .search: SearchScreen()
        }
    }
}

/// A page opened on top of a tab.
struct RoutePage: View {
    let route: Route

    var body: some View {
        Group {
            switch route {
            case .title(let ref): DetailScreen(ref: ref)
            case .resume(let ref): ResumeScreen(ref: ref)
            case .sources(let target, let autoPlay, let fromStart, let choose): SourcesScreen(target: target, autoPlay: autoPlay, fromStart: fromStart, choose: choose)
            case .category(let category, let kind): CategoryScreen(category: category, kind: kind)
            }
        }
        .background(Palette.background.ignoresSafeArea())
        // A page that takes another's place in the stack, as the next episode's sources do,
        // starts afresh instead of carrying on with what the page before it had loaded.
        .id(route)
    }
}
