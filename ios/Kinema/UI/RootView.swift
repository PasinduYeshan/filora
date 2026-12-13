import KinemaCore
import SwiftUI

/// Four tabs along the top, Search and the Settings gear at their end, each tab with its own
/// stack of pages; Settings as a sheet over whatever is open; the player over everything.
struct RootView: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        @Bindable var app = app
        // The gear is a tab that never stays chosen: picking it opens Settings over the open tab.
        TabView(selection: Binding<Slot>(
            get: { .tab(app.tab) },
            set: { slot in
                switch slot {
                case .tab(let tab): app.tab = tab
                case .settings: app.openSettings()
                }
            }
        )) {
            ForEach(AppTab.allCases.filter { $0 != .search }) { tab in
                Tab(tab.rawValue, systemImage: tab.icon, value: Slot.tab(tab)) { stack(tab) }
            }
            Tab(value: Slot.tab(.search), role: .search) { stack(.search) }
            Tab(value: Slot.settings) {
                Color.clear
            } label: {
                Image(systemName: "gearshape").accessibilityLabel("Settings")
            }
        }
        .sheet(isPresented: $app.settingsOpen) {
            SettingsSheet()
                .presentationSizing(.page)
                .presentationBackground(Palette.background)
        }
        .fullScreenCover(item: $app.playing) { request in
            PlayerScreen(request: request)
        }
    }

    private func stack(_ tab: AppTab) -> some View {
        NavigationStack(path: Binding(get: { app.paths[tab] ?? [] }, set: { app.paths[tab] = $0 })) {
            page(tab)
                .navigationDestination(for: Route.self, destination: destination)
                .background(Palette.background.ignoresSafeArea())
        }
    }

    @ViewBuilder private func page(_ tab: AppTab) -> some View {
        switch tab {
        case .home: HomeScreen()
        case .movies: BrowseScreen(kind: .movie)
        case .shows: BrowseScreen(kind: .series)
        case .watchlist: LibraryScreen()
        case .search: SearchScreen()
        }
    }

    @ViewBuilder private func destination(_ route: Route) -> some View {
        Group {
            switch route {
            case .title(let ref): DetailScreen(ref: ref)
            case .resume(let ref): ResumeScreen(ref: ref)
            case .sources(let target, let autoPlay, let fromStart): SourcesScreen(target: target, autoPlay: autoPlay, fromStart: fromStart)
            case .category(let category, let kind): CategoryScreen(category: category, kind: kind)
            }
        }
        .background(Palette.background.ignoresSafeArea())
    }
}

/// What the tab bar can pick: a tab, or the gear that opens Settings.
private enum Slot: Hashable {
    case tab(AppTab)
    case settings
}
