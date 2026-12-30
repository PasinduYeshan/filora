import AppKit

/// The main window, for what SwiftUI has no words for.
@MainActor
enum MacWindow {
    static let mainId = "main"
    static let settingsId = "settings"

    static var main: NSWindow? { window(mainId) }
    static var settings: NSWindow? { window(settingsId) }

    private static func window(_ id: String) -> NSWindow? {
        NSApp.windows.first { $0.identifier?.rawValue.hasPrefix(id) == true }
    }

    /// In front of everything, also from the Dock.
    static func bringForward() {
        NSApp.activate()
        main?.deminiaturize(nil)
        main?.makeKeyAndOrderFront(nil)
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
