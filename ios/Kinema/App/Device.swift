import UIKit

/// The kind of device Filora runs on, for what a size class can't say: its name in the
/// text, and the phone's own layout, which holds in landscape too.
@MainActor
enum Device {
    static let isPhone = UIDevice.current.userInterfaceIdiom == .phone
    static let name = isPhone ? "iPhone" : "iPad"
    /// How the text says to pick something, and to open its menu.
    static let tap = "tap"
    static let hold = "Touch and hold"

    /// Keeps the screen on while a video plays.
    static func keepAwake(_ on: Bool) { UIApplication.shared.isIdleTimerDisabled = on }
}

/// Which way the screen may turn. An iPad turns freely. An iPhone does too while you browse,
/// and stays in landscape while a video plays, even with the rotation lock on.
@MainActor
enum ScreenTurn {
    fileprivate(set) static var playing = false

    static var allowed: UIInterfaceOrientationMask {
        guard Device.isPhone else { return .all }
        return playing ? .landscape : .allButUpsideDown
    }

    /// The player opened, or left.
    static func setPlaying(_ on: Bool) {
        guard Device.isPhone, playing != on else { return }
        playing = on
        for case let scene as UIWindowScene in UIApplication.shared.connectedScenes {
            for window in scene.windows {
                var top = window.rootViewController
                while let next = top?.presentedViewController { top = next }
                top?.setNeedsUpdateOfSupportedInterfaceOrientations()
                window.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
            }
            if on { scene.requestGeometryUpdate(.iOS(interfaceOrientations: .landscape)) }
        }
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        ScreenTurn.allowed
    }
}
