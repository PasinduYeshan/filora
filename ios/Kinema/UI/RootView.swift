import KinemaCore
import SwiftUI

/// Four tabs along the top and Search as the round button at their end, each with its own
/// stack of pages; Settings as a sheet from the gear on each tab's first page; the player over everything.
struct RootView: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        @Bindable var app = app
        TabView(selection: $app.tab) {
            ForEach(AppTab.allCases.filter { $0 != .search }) { tab in
                Tab(tab.rawValue, systemImage: tab.icon, value: tab) { stack(tab) }
            }
            Tab(value: AppTab.search, role: .search) { stack(.search) }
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
                .toolbar { SettingsGear { app.openSettings() } }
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

/// The gear on each tab's first page. The bar would put it in the screen's corner;
/// it sits in from the edge instead, in line with the page's content.
private struct SettingsGear: ToolbarContent {
    let open: () -> Void
    private let inset = Spacing.page - 12

    var body: some ToolbarContent {
        if #available(iOS 26, *) {
            ToolbarItem(placement: .topBarTrailing) {
                gear.buttonStyle(.glass).buttonBorderShape(.circle).controlSize(.large).padding(.trailing, inset)
            }
            .sharedBackgroundVisibility(.hidden)
        } else {
            ToolbarItem(placement: .topBarTrailing) { gear.padding(.trailing, inset) }
        }
    }

    private var gear: some View {
        Button(action: open) { Image(systemName: "gearshape") }
            .accessibilityLabel("Settings")
    }
}
