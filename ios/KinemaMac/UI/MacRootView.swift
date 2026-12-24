import KinemaCore
import KinemaServices
import SwiftUI

/// The pages in a sidebar with their stack beside it, and the player over the whole window.
struct MacRootView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.openWindow) private var openWindow

    var body: some View {
        ZStack {
            // It stays under the player, so each page is as it was left when the video closes.
            browser
                .opacity(app.playing == nil ? 1 : 0)
                .disabled(app.playing != nil)
                .accessibilityHidden(app.playing != nil)
            if let request = app.playing {
                PlayerScreen(request: request, closed: { closePlayer(request) })
                    .id(request.id)
            }
        }
        .toolbarVisibility(app.playing == nil ? .automatic : .hidden, for: .windowToolbar)
        // Settings asked for by a page, such as one that needs a key, opens the Settings window.
        .onChange(of: app.settingsOpen) { _, open in
            guard open else { return }
            app.settingsOpen = false
            openWindow(id: MacWindow.settingsId)
        }
    }

    private func closePlayer(_ request: PlayRequest) {
        guard app.playing?.id == request.id else { return }
        app.playing = nil
        app.playerGone()
    }

    private var browser: some View {
        NavigationSplitView {
            Sidebar(needsSetup: app.needsSetup)
                .navigationSplitViewColumnWidth(min: 170, ideal: 200, max: 260)
        } detail: {
            NavigationStack(path: Binding(get: { app.paths[app.tab] ?? [] }, set: { app.paths[app.tab] = $0 })) {
                RootPage(tab: app.tab)
                    .navigationDestination(for: Route.self) { RoutePage(route: $0) }
                    .background(Palette.background.ignoresSafeArea())
            }
            // Each page keeps its own stack; without an identity of its own, one page's state would carry into the next.
            .id(app.tab)
        }
    }
}

private struct Sidebar: View {
    let needsSetup: Bool
    @Environment(AppModel.self) private var app

    var body: some View {
        List(selection: Binding<AppTab?>(get: { app.tab }, set: { if let tab = $0 { app.go(tab) } })) {
            ForEach(AppTab.allCases) { tab in
                Label(tab.rawValue, systemImage: tab.icon).tag(tab)
            }
        }
        .listStyle(.sidebar)
        .safeAreaInset(edge: .bottom) {
            Button { app.openSettings(needsSetup ? .debrid : nil) } label: {
                HStack(spacing: 8) {
                    Image(systemName: "gearshape").frame(width: 18)
                    Text(needsSetup ? "Connect debrid" : "Settings").lineLimit(1)
                    Spacer(minLength: 0)
                    if needsSetup { Circle().fill(Palette.accent).frame(width: 8, height: 8) }
                }
                .padding(.horizontal, 10).padding(.vertical, 8)
                .contentShape(Rectangle())
            }
            .buttonStyle(PressStyle())
            .foregroundStyle(needsSetup ? Palette.text : Palette.muted)
            .padding(8)
            .help(needsSetup ? "Filora plays through your own debrid account" : "Settings (⌘,)")
        }
    }
}
