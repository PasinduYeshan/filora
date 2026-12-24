import AppKit

/// The main window, for what SwiftUI has no words for.
@MainActor
enum MacWindow {
    static let mainId = "main"
    static let settingsId = "settings"

    static var main: NSWindow? {
        NSApp.windows.first { $0.identifier?.rawValue.hasPrefix(mainId) == true }
    }

    static var isFullScreen: Bool { main?.styleMask.contains(.fullScreen) ?? false }

    static func toggleFullScreen() { main?.toggleFullScreen(nil) }

    /// The close, minimise and zoom buttons, which come and go with the player's controls.
    static func showButtons(_ on: Bool) {
        guard let window = main else { return }
        for kind in [NSWindow.ButtonType.closeButton, .miniaturizeButton, .zoomButton] {
            window.standardWindowButton(kind)?.animator().alphaValue = on ? 1 : 0
        }
    }
}
