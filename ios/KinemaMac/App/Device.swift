import Foundation

/// The Mac's answers to what the shared screens ask of the device (App/Device.swift on iOS).
@MainActor
enum Device {
    static let isPhone = false
    static let name = "Mac"
    /// How the text says to pick something, and to open its menu.
    static let tap = "click"
    static let hold = "Control-click"

    private static var activity: NSObjectProtocol?

    /// Keeps the display and the Mac awake while a video plays.
    static func keepAwake(_ on: Bool) {
        if on, activity == nil {
            activity = ProcessInfo.processInfo.beginActivity(options: [.userInitiated, .idleDisplaySleepDisabled, .idleSystemSleepDisabled], reason: "Playing a video")
        } else if !on, let running = activity {
            ProcessInfo.processInfo.endActivity(running)
            activity = nil
        }
    }
}
