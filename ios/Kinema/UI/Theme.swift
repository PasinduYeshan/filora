import SwiftUI

/// Filora's look, shared with the TV app (android/.../ui/Theme.kt): neutral charcoal with white
/// text, progress, badges and choices. There is no brand hue, so the colour comes from the artwork.
enum Palette {
    static let background = Color(hex: 0x0F0F0F)
    static let surface = Color(hex: 0x242424)
    static let surfaceHigh = Color(hex: 0x343434)
    static let text = Color(hex: 0xF5F5F5)
    static let muted = Color(hex: 0xA6A6A6)
    /// Progress, badges, ticks and choices.
    static let accent = Color(hex: 0xF0F0F0)
    static let onAccent = Color(hex: 0x0F0F0F)
    /// Small labels, a step quieter than `text`.
    static let accentHigh = Color(hex: 0xC8C8C8)
    /// Dark content on a white fill, such as the Spotlight's Play.
    static let onFocus = Color(hex: 0x0F0F0F)
    /// The accent's stand-in on a white or light fill.
    static let accentOnLight = Color(hex: 0x5A5A5A)
    /// A lighter fill behind accent text.
    static let accentWash = Color(hex: 0x3A3A3A)
    /// A switch that is on: its knob is white, so the accent would hide it.
    static let switchOn = Color.green
    static let error = Color(hex: 0xFF8A80)
    static let ok = Color(hex: 0x7BD88F)
    /// A panel on the background (settings detail).
    static let panel = Color(hex: 0x1A1A1A)
    /// A card inside a panel.
    static let raised = Color(hex: 0x2B2B2B)
    static let outline = Color(hex: 0x484848)
    static let hairline = Color(hex: 0x303030)
}

/// Shared gaps: the same kind of thing is spaced the same on every screen.
@MainActor
enum Spacing {
    /// Between buttons, chips and tabs in a row, and between rows of chips.
    static let buttons: CGFloat = 12
    /// The page's side margin.
    static let page: CGFloat = Device.isPhone ? 16 : 28
    /// Above a page's first row: a Mac window's toolbar sits right on it.
    #if os(macOS)
    static let firstRow: CGFloat = 12
    #else
    static let firstRow: CGFloat = 0
    #endif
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
