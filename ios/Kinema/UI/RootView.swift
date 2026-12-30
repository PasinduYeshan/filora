import KinemaCore
import KinemaServices
import SwiftUI

/// Four tabs along the top and Search as the round button at their end, each with its own
/// stack of pages; Settings as a sheet from the gear on each tab's first page. A video has the whole
/// screen. Its player lies under the pages, which give way to it: with the video in its small window
/// they cover it again, and the picture keeps its place on the screen, which that window needs.
struct RootView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.scenePhase) private var phase

    var body: some View {
        ZStack {
            if let request = app.playing {
                PlayerScreen(request: request) { app.playerClosed(request) }
                    .id(request.id)
            }
            pages
                .background(Palette.background.ignoresSafeArea())
                .disabled(app.watching)
                .allowsHitTesting(!app.watching)
                .accessibilityHidden(app.watching)
                .animation(.easeOut(duration: 0.25)) { $0.opacity(app.watching ? 0 : 1) }
        }
        // Not while the app is left: opened again with no status bar, an iPad gives the pages no room for it.
        .statusBarHidden(app.watching && phase == .active)
        .persistentSystemOverlays(app.watching ? .hidden : .automatic)
        .onChange(of: app.watching) { _, on in
            ScreenTurn.setPlaying(on)
            // Typing in Search ends when the player comes back over it.
            if on { UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil) }
        }
    }

    @ViewBuilder private var pages: some View {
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
    }

    private func stack(_ tab: AppTab) -> some View {
        NavigationStack(path: Binding(get: { app.paths[tab] ?? [] }, set: { app.paths[tab] = $0 })) {
            RootPage(tab: tab)
                .toolbar { SettingsGear(needsSetup: app.needsSetup) { app.openSettings() } }
                .navigationDestination(for: Route.self) { RoutePage(route: $0) }
                .background(Palette.background.ignoresSafeArea())
        }
    }
}

/// The gear on each tab's first page. The bar would put it in the screen's corner;
/// it sits in from the edge instead, in line with the page's content. A white dot on it
/// says playing still needs a debrid account.
private struct SettingsGear: ToolbarContent {
    let needsSetup: Bool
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
            .accessibilityLabel(needsSetup ? "Settings, debrid account not connected" : "Settings")
            .overlay(alignment: .topTrailing) {
                if needsSetup {
                    Circle()
                        .fill(Palette.accent)
                        .frame(width: 10, height: 10)
                        .overlay(Circle().stroke(Palette.background, lineWidth: 2))
                        // On the round button's rim, not in the corner of its square frame.
                        .offset(x: -8, y: 6)
                        .allowsHitTesting(false)
                }
            }
    }
}
