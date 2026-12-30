import AppKit
import SwiftUI

/// Filora on the Mac: one window to browse and watch in, a Settings window, and
/// menus for the pages and the player. The screens are the iPad's (../Kinema).
@main
struct FiloraMacApp: App {
    @NSApplicationDelegateAdaptor private var delegate: MacAppDelegate
    @State private var app = AppModel()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        Window("Filora", id: MacWindow.mainId) {
            MacRootView()
                .environment(app)
                .preferredColorScheme(.dark)
                .tint(Palette.accent)
                .frame(minWidth: 820, minHeight: 540)
                .onAppear { delegate.app = app }
        }
        .defaultSize(width: 1280, height: 820)
        .windowResizability(.contentMinSize)
        .windowToolbarStyle(.unified)
        .onChange(of: phase, initial: true) { _, now in
            // Data the Mac couldn't read at launch, such as with the Keychain locked, is read again.
            if now == .active {
                app.library.reread()
                app.settings.reread()
                app.secrets.reread()
            }
        }
        .commands {
            CommandGroup(replacing: .newItem) {}
            CommandGroup(replacing: .appSettings) { SettingsItem() }
            CommandGroup(before: .sidebar) { PagesMenu(app: app) }
            CommandMenu("Playback") {
                // A video in its small window is played from that window's own buttons.
                let player = app.watching ? app.player : nil
                PlaybackMenu(player: player, playing: player?.playing == true, muted: player?.volume == 0, hasNext: player?.next != nil)
            }
            CommandGroup(replacing: .help) {
                Link("Filora Guide", destination: URL(string: "https://filora.yeshandev.com/guide/")!)
            }
        }

        // A plain window: the system's own Settings scene centres the toolbar, and with it the back button.
        Window("Settings", id: MacWindow.settingsId) {
            SettingsSheet()
                .environment(app)
                .preferredColorScheme(.dark)
                .frame(width: 620)
                .frame(minHeight: 480)
        }
        .defaultSize(width: 620, height: 700)
        .windowResizability(.contentSize)
        .windowToolbarStyle(.unified)
        .defaultLaunchBehavior(.suppressed)
        .restorationBehavior(.disabled)
        .commandsRemoved()
    }
}

final class MacAppDelegate: NSObject, NSApplicationDelegate {
    @MainActor weak var app: AppModel?

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }

    /// Quitting in the middle of a video keeps its place, and a change made just before is saved.
    func applicationWillTerminate(_ notification: Notification) {
        app?.player?.close()
        app?.library.flush()
    }
}

private struct SettingsItem: View {
    @Environment(\.openWindow) private var openWindow

    var body: some View {
        Button("Settings…") { openWindow(id: MacWindow.settingsId) }.keyboardShortcut(",")
    }
}

/// Go to a page, in the View menu. A menu catches up with the app only when it is opened, and an
/// item it still has as off swallows its key, so these are never off: over a video they do nothing.
private struct PagesMenu: View {
    let app: AppModel

    var body: some View {
        ForEach(Array(AppTab.allCases.filter { $0 != .search }.enumerated()), id: \.element) { i, tab in
            Button(tab.rawValue) { browse { app.go(tab) } }
                .keyboardShortcut(KeyEquivalent(Character("\(i + 1)")), modifiers: .command)
        }
        Button("Search") { browse { app.go(.search) } }
            .keyboardShortcut("f")
        Divider()
        Button("Back", action: back)
            .keyboardShortcut("[")
        Divider()
    }

    /// Not over a video, nor under a sheet, which would stay over another page.
    private func browse(_ go: () -> Void) {
        if !app.watching && MacWindow.main?.attachedSheet == nil { go() }
    }

    /// Back in the window in front: Settings has pages of its own. A sheet or a panel in front has none.
    private func back() {
        guard let front = NSApp.keyWindow else { return }
        if front === MacWindow.settings {
            if front.attachedSheet == nil && !app.settingsPath.isEmpty { app.settingsPath.removeLast() }
        } else if front === MacWindow.main {
            browse { app.back() }
        }
    }
}

/// The player's actions with their keys, off with no video. What it shows is read in the app's
/// body and handed in, so it is right each time the menu opens.
private struct PlaybackMenu: View {
    let player: PlayerModel?
    let playing: Bool
    let muted: Bool
    let hasNext: Bool

    var body: some View {
        Group {
            item(playing ? "Pause" : "Play", .playPause)
            item("Back 10 Seconds", .back)
            item("Forward 10 Seconds", .forward)
            Divider()
            item("Volume Up", .louder)
            item("Volume Down", .quieter)
            item(muted ? "Unmute" : "Mute", .mute)
            Divider()
            item("Slower", .slower)
            item("Faster", .faster)
            Button("Normal Speed") { player?.setSpeed(1) }
            Divider()
            item("Subtitles", .subtitles)
            item("Audio", .audio)
            item("Speed and Picture", .playback)
            item("Next Episode", .next).disabled(!hasNext)
            Divider()
            item("Full Screen Video", .fullScreen)
            Button("Close Video") { player?.exit() }.keyboardShortcut(".", modifiers: .command)
        }
        .disabled(player == nil)
    }

    private func item(_ title: String, _ command: PlayerCommand) -> some View {
        Button(title) { if let player { command.run(on: player) } }
            .keyboardShortcut(command.key, modifiers: [])
    }
}
