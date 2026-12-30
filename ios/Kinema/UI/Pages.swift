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

extension EnvironmentValues {
    /// Whether this page is the one on show. The Mac keeps the pages under it and those of the other
    /// tabs alive, and only the one on show may use the window's bar or start anything by itself.
    @Entry var pageShown = true
}

extension View {
    /// A page's name, in the bar and in the list the Back button opens. `hidden` leaves it out of
    /// the bar, for a page whose own large title says it.
    func pageTitle(_ title: String, hidden: Bool = false) -> some View {
        modifier(PageTitle(title: title, hidden: hidden))
    }
}

private struct PageTitle: ViewModifier {
    let title: String
    let hidden: Bool
    #if os(macOS)
    @Environment(\.pageShown) private var shown

    /// Said from behind the page, so a page that isn't on show can leave it out and keep its state.
    func body(content: Content) -> some View {
        content.background { if shown { Color.clear.navigationTitle(hidden ? "" : title) } }
    }
    #else
    func body(content: Content) -> some View {
        content
            .navigationTitle(title)
            .toolbar { if hidden { ToolbarItem(placement: .principal) { Text("") } } }
    }
    #endif
}
