import KinemaCore
import SwiftUI

/// Tabs along the top (a sidebar when the iPad offers one), each with its own stack of pages,
/// and the player over everything.
struct RootView: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        @Bindable var app = app
        TabView(selection: $app.tab) {
            ForEach(Tab.allCases) { tab in
                NavigationStack(path: Binding(get: { app.paths[tab] ?? [] }, set: { app.paths[tab] = $0 })) {
                    page(tab)
                        .navigationDestination(for: Route.self, destination: destination)
                        .background(Palette.background.ignoresSafeArea())
                }
                .tabItem { Label(tab.rawValue, systemImage: tab.icon) }
                .tag(tab)
            }
        }
        .fullScreenCover(item: $app.playing) { request in
            PlayerScreen(request: request)
        }
    }

    @ViewBuilder private func page(_ tab: Tab) -> some View {
        switch tab {
        case .home: HomeScreen()
        case .movies: BrowseScreen(kind: .movie)
        case .shows: BrowseScreen(kind: .series)
        case .search: SearchScreen()
        case .watchlist: LibraryScreen()
        case .settings: SettingsScreen()
        }
    }

    @ViewBuilder private func destination(_ route: Route) -> some View {
        Group {
            switch route {
            case .title(let ref): DetailScreen(ref: ref)
            case .resume(let ref): ResumeScreen(ref: ref)
            case .sources(let target, let autoPlay, let fromStart): SourcesScreen(target: target, autoPlay: autoPlay, fromStart: fromStart)
            case .category(let category, let kind): CategoryScreen(category: category, kind: kind)
            case .find(let filters, let kind, let sort): FindScreen(filters: filters, kind: kind, sort: sort)
            }
        }
        .background(Palette.background.ignoresSafeArea())
    }
}
