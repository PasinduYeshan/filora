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
    /// How the page under the player was turned when the video opened.
    private static var before = UIInterfaceOrientation.portrait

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
            if on {
                before = scene.effectiveGeometry.interfaceOrientation
                scene.requestGeometryUpdate(.iOS(interfaceOrientations: .landscape))
            } else {
                scene.requestGeometryUpdate(.iOS(interfaceOrientations: afterVideo))
            }
        }
    }

    /// The way the phone is held. Lying flat it has no such way, and goes back to `before`.
    private static var afterVideo: UIInterfaceOrientationMask {
        let held = UIDevice.current.orientation
        if held.isPortrait { return .portrait }
        return held.isLandscape || before.isLandscape ? .landscape : .portrait
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        ScreenTurn.allowed
    }
}
