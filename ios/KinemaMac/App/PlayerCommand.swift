import AppKit
import SwiftUI

/// What a plain key does while a video plays. The Playback menu lists them; the player acts on
/// the keys itself (MacPlayerInput), because a menu that hasn't been opened yet doesn't know a
/// video started and would swallow them.
enum PlayerCommand: CaseIterable {
    case playPause, back, forward, louder, quieter, mute, slower, faster, subtitles, audio, playback, next, fullScreen

    var key: KeyEquivalent {
        switch self {
        case .playPause: .space
        case .back: .leftArrow
        case .forward: .rightArrow
        case .louder: .upArrow
        case .quieter: .downArrow
        case .mute: "m"
        case .slower: "["
        case .faster: "]"
        case .subtitles: "t"
        case .audio: "a"
        case .playback: "p"
        case .next: "n"
        case .fullScreen: "f"
        }
    }

    /// The command of a key press, nil for any other key.
    init?(_ event: NSEvent) {
        guard let typed = event.charactersIgnoringModifiers?.lowercased().first,
              let found = Self.allCases.first(where: { $0.key.character == typed }) else { return nil }
        self = found
    }

    /// Whether holding the key down repeats it, as with a jump or the volume.
    var repeats: Bool {
        switch self {
        case .back, .forward, .louder, .quieter, .slower, .faster: true
        default: false
        }
    }

    @MainActor func run(on player: PlayerModel) {
        // The menu can still know a player that has made way for the pages.
        guard player.app.watching else { return }
        if self == .fullScreen {
            MacWindow.toggleFullScreen()
            return
        }
        // The end and error screens have their own buttons, and nothing is playing under them.
        guard !player.ended, player.error == nil else { return }
        switch self {
        case .playPause:
            if player.overlay == .info { player.resume() } else { player.togglePause() }
        case .back: player.seekBy(-PlayerTiming.seekStep)
        case .forward: player.seekBy(PlayerTiming.seekStep)
        case .louder: player.changeVolume(by: 0.05)
        case .quieter: player.changeVolume(by: -0.05)
        case .mute: player.toggleMute()
        case .slower: player.setSpeed(speedStep(player.speed, -1))
        case .faster: player.setSpeed(speedStep(player.speed, 1))
        case .subtitles: toggle(.subtitles, on: player)
        case .audio: toggle(.audio, on: player)
        case .playback: toggle(.playback, on: player)
        case .next: if let next = player.next { player.goNext(next) }
        case .fullScreen: break
        }
        player.pointerMoved()
    }

    /// The key that opened a panel closes it again.
    @MainActor private func toggle(_ panel: PlayerPanel, on player: PlayerModel) {
        if player.panel == panel || player.panel?.parent == panel { player.closePanel() } else { player.openPanel(panel) }
    }
}
