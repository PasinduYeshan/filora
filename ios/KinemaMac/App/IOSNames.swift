import SwiftUI

// iOS-only SwiftUI names the shared screens use, as they should act on the Mac, so those
// screens stay free of #if. Each does the nearest thing here, or nothing where the Mac has no such part.

enum MacTitleDisplayMode { case automatic, inline, large }
enum MacAutocapitalization { case never, words, sentences, characters }

extension View {
    /// A Mac window has one title style.
    func navigationBarTitleDisplayMode(_ mode: MacTitleDisplayMode) -> some View { self }

    /// Typing on a Mac keyboard is never capitalised by the system.
    func textInputAutocapitalization(_ style: MacAutocapitalization?) -> some View { self }
}

extension ToolbarPlacement {
    static var navigationBar: ToolbarPlacement { .windowToolbar }
}

extension ToolbarItemPlacement {
    static var topBarLeading: ToolbarItemPlacement { .navigation }
    /// Only sheets use it, for Done: the Mac puts that at the foot of the sheet.
    static var topBarTrailing: ToolbarItemPlacement { .confirmationAction }
}

enum MacDrawerDisplayMode { case automatic, always }

extension SearchFieldPlacement {
    static func navigationBarDrawer(displayMode: MacDrawerDisplayMode) -> SearchFieldPlacement { .automatic }
}
