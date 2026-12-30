import AppKit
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
                .background { if app.floating { Palette.background.ignoresSafeArea() } }
                .opacity(app.watching ? 0 : 1)
                .disabled(app.watching)
                .accessibilityHidden(app.watching)
            if let request = app.playing {
                // With the video in its small window the pages cover the player: that window needs
                // the picture to keep its place in this one.
                PlayerScreen(request: request) { app.playerClosed(request) }
                    .id(request.id)
                    .zIndex(app.floating ? -1 : 1)
            }
        }
        .toolbarVisibility(app.watching ? .hidden : .automatic, for: .windowToolbar)
        // Settings asked for by a page, such as one that needs a key, opens the Settings window, or brings it to the front.
        .onChange(of: app.settingsAsked) { openWindow(id: MacWindow.settingsId) }
        // A list waits with starting a source by itself from the time Settings is in front until this window is again.
        .onReceive(NotificationCenter.default.publisher(for: NSWindow.didBecomeKeyNotification)) { note in
            guard let front = note.object as? NSWindow else { return }
            if front === MacWindow.main { app.settingsOpen = false } else if front === MacWindow.settings { app.settingsOpen = true }
        }
        .onDisappear { app.windowClosed() }
    }

    private var browser: some View {
        NavigationSplitView {
            Sidebar(needsSetup: app.needsSetup)
                .navigationSplitViewColumnWidth(min: 170, ideal: 200, max: 260)
        } detail: {
            Pages()
        }
    }
}

/**
 * Every tab's pages, one on top of the other, with only the one on show to be seen and used. The
 * rest stay as they were left: search text, filters, how far they were scrolled, a list of sources.
 * A NavigationStack can't do this here: a split view's column holds one, and it forgets its
 * pages when another takes its place. A tab is built when it is first opened.
 */
private struct Pages: View {
    @Environment(AppModel.self) private var app
    @State private var opened: Set<AppTab> = []

    var body: some View {
        ZStack {
            ForEach(AppTab.allCases.filter { $0 == app.tab || opened.contains($0) }) { tab in
                let path = app.paths[tab] ?? []
                RootPage(tab: tab).modifier(PageLayer(shown: tab == app.tab && path.isEmpty))
                ForEach(Array(path.enumerated()), id: \.offset) { i, route in
                    RoutePage(route: route).modifier(PageLayer(shown: tab == app.tab && i == path.count - 1))
                }
            }
        }
        .toolbar {
            if app.paths[app.tab]?.isEmpty == false {
                ToolbarItem(placement: .navigation) {
                    Button { app.back() } label: { Label("Back", systemImage: "chevron.left") }
                        .help("Back (⌘[)")
                }
            }
        }
        .onChange(of: app.tab, initial: true) { _, tab in opened.insert(tab) }
    }
}

/// One page of the pile: on show, or out of sight and out of reach.
private struct PageLayer: ViewModifier {
    let shown: Bool

    func body(content: Content) -> some View {
        content
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Palette.background.ignoresSafeArea())
            .environment(\.pageShown, shown)
            .opacity(shown ? 1 : 0)
            .disabled(!shown)
            .allowsHitTesting(shown)
            .accessibilityHidden(!shown)
    }
}

private struct Sidebar: View {
    let needsSetup: Bool
    @Environment(AppModel.self) private var app
    /// The click that opened a page, so that same click doesn't count as one on the page already open.
    @State private var opening: Int?

    var body: some View {
        List(selection: Binding<AppTab?>(get: { app.tab }, set: { if let tab = $0 { opening = click; app.go(tab) } })) {
            ForEach(AppTab.allCases) { tab in
                Label(tab.rawValue, systemImage: tab.icon)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .contentShape(Rectangle())
                    // The list says nothing when its selected row is clicked: that goes to the page's first page.
                    .simultaneousGesture(TapGesture().onEnded {
                        if app.tab == tab, let click, click != opening { app.go(tab) }
                    })
                    .tag(tab)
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

    /// The number of the mouse click being handled: the same from its press to its release.
    private var click: Int? {
        guard let event = NSApp.currentEvent, [.leftMouseDown, .leftMouseUp].contains(event.type) else { return nil }
        return event.eventNumber
    }
}
