import SwiftUI

/// Colours shared with the TV app (android/.../ui/Theme.kt).
enum Palette {
    static let background = Color(hex: 0x0E0F13)
    static let surface = Color(hex: 0x1A1C22)
    static let surfaceHigh = Color(hex: 0x262932)
    static let text = Color(hex: 0xEDEEF2)
    static let muted = Color(hex: 0xA9ADB8)
    static let accent = Color(hex: 0xE8B04A)
    static let onAccent = Color(hex: 0x1B1405)
    static let error = Color(hex: 0xFF8A80)
    static let ok = Color(hex: 0x7BD88F)
    /// A panel on the background (settings detail).
    static let panel = Color(hex: 0x15171C)
    /// A card inside a panel.
    static let raised = Color(hex: 0x1F2229)
    static let outline = Color(hex: 0x3A3E49)
    static let hairline = Color(hex: 0x2C2F38)
}

/// Shared gaps: the same kind of thing is spaced the same on every screen.
enum Spacing {
    /// Between buttons, chips and tabs in a row, and between rows of chips.
    static let buttons: CGFloat = 12
    /// The page's side margin.
    static let page: CGFloat = 28
    /// Between cards in a row.
    static let cards: CGFloat = 14
    /// Between sections of a page.
    static let section: CGFloat = 28
}

extension Color {
    init(hex: UInt32, opacity: Double = 1) {
        self.init(
            .sRGB,
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255,
            opacity: opacity
        )
    }
}
