import SwiftUI

/// Filora's Graphite, shared with the TV app (android/.../ui/Theme.kt): neutral near-black and
/// greys with white text. Violet is kept small: progress, badges, labels and choices.
enum Palette {
    static let background = Color(hex: 0x0A0A0C)
    static let surface = Color(hex: 0x1C1C1E)
    static let surfaceHigh = Color(hex: 0x2C2C2E)
    static let text = Color(hex: 0xF5F5F7)
    static let muted = Color(hex: 0xA1A1A6)
    static let accent = Color(hex: 0x9D93F0)
    static let onAccent = Color(hex: 0x0A0A0C)
    /// Light violet, for violet text and marks that must stand out on dark surfaces.
    static let accentHigh = Color(hex: 0xB3ABF5)
    /// Dark content on a white fill, such as the Spotlight's Play.
    static let onFocus = Color(hex: 0x0A0A0C)
    /// Violet that reads on a white or light fill.
    static let accentOnLight = Color(hex: 0x4A3FB0)
    /// A faint violet wash behind accent text.
    static let accentWash = Color(hex: 0x242230)
    static let error = Color(hex: 0xFF8A80)
    static let ok = Color(hex: 0x7BD88F)
    /// A panel on the background (settings detail).
    static let panel = Color(hex: 0x141416)
    /// A card inside a panel.
    static let raised = Color(hex: 0x232325)
    static let outline = Color(hex: 0x3A3A3C)
    static let hairline = Color(hex: 0x2A2A2C)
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
