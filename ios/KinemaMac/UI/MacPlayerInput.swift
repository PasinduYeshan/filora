import AppKit
import SwiftUI

/**
 * The mouse and the keys over the video. Moving shows the controls; a click plays or pauses,
 * a double click goes full screen. Escape leaves full screen first, then closes the video.
 * The other keys are in PlayerCommand; they work whatever button was used last.
 */
struct MacPlayerInput: View {
    let model: PlayerModel

    @State private var keys: Any?
    @State private var last: CGPoint?
    /// A click waiting to see whether a second one makes it a double click.
    @State private var click: Task<Void, Never>?
    /// The click just made has played or paused already.
    @State private var toggled = false

    var body: some View {
        GeometryReader { geo in
            Color.clear
                .contentShape(Rectangle())
                .onContinuousHover { phase in
                    guard case .active(let at) = phase else { return }
                    // The pointer resting where the video opened is no move.
                    defer { last = at }
                    guard let last, hypot(at.x - last.x, at.y - last.y) > 1 else { return }
                    // On the way to the skip button, which the controls would move from under the pointer.
                    if model.overlay == .skip, at.x > geo.size.width - 280, at.y > geo.size.height - 140 { return }
                    model.pointerMoved()
                }
                .onTapGesture { clicked(count: NSApp.currentEvent?.clickCount ?? 1) }
                .simultaneousGesture(
                    MagnifyGesture().onEnded { value in
                        if value.magnification > 1.08, model.fit == .fit { model.fit = .fill } else if value.magnification < 0.92 { model.fit = .fit }
                    }
                )
        }
        .ignoresSafeArea()
        .onAppear {
            keys = NSEvent.addLocalMonitorForEvents(matching: .keyDown) { event in
                MainActor.assumeIsolated { handled(event) } ? nil : event
            }
        }
        .onChange(of: chromeShown, initial: true) { _, shown in
            // Only the picture while it plays: the window's buttons and the pointer go with the controls.
            MacWindow.showButtons(shown)
            if !shown { NSCursor.setHiddenUntilMouseMoves(true) }
        }
        .onDisappear {
            click?.cancel()
            if let keys { NSEvent.removeMonitor(keys) }
            keys = nil
            MacWindow.showButtons(true)
            NSCursor.setHiddenUntilMouseMoves(false)
        }
    }

    private var chromeShown: Bool {
        if model.app.floating { return true }
        return switch model.overlay {
        case .none, .skip, .skipped: !model.firstFrame || model.ended || model.error != nil
        default: true
        }
    }

    /// A click plays or pauses after a short wait, so a double click goes full screen without a stop in the video.
    private func clicked(count: Int) {
        click?.cancel()
        click = nil
        if count > 1 {
            if count == 2 {
                // A slower double click: its first click had stopped or started the video, so that is put back.
                if toggled { model.togglePause() }
                MacWindow.toggleFullScreen()
            }
            toggled = false
            return
        }
        toggled = false
        if model.panel != nil {
            model.closePanel()
            return
        }
        click = Task {
            try? await Task.sleep(for: .seconds(min(NSEvent.doubleClickInterval, 0.25)))
            guard !Task.isCancelled, model.firstFrame, model.overlay != .info, !model.ended else { return }
            model.togglePause()
            toggled = true
            model.pointerMoved()
        }
    }

    /// The player's keys, taken before any view sees them: the button used last would keep the
    /// space bar for itself. Not while a sheet is open, which has its own use for them, nor
    /// while the pages are on show with the video in its small window.
    private func handled(_ event: NSEvent) -> Bool {
        guard !model.app.floating, let window = event.window, window === MacWindow.main, window.attachedSheet == nil else { return false }
        let held = event.modifierFlags.intersection([.command, .control, .option])
        if held == .command, event.charactersIgnoringModifiers == "." {
            model.exit()
            return true
        }
        guard held.isEmpty else { return false }
        if event.keyCode == 53 {
            escape()
            return true
        }
        guard let command = PlayerCommand(event) else { return false }
        if !event.isARepeat || command.repeats { command.run(on: model) }
        return true
    }

    private func escape() {
        if model.panel != nil {
            model.leavePanel()
        } else if model.overlay == .info {
            model.resume()
        } else if MacWindow.isFullScreen {
            MacWindow.toggleFullScreen()
        } else {
            model.exit()
        }
    }
}

/// How loud the video is, beside the other buttons at the top: the speaker mutes, the slider sets it.
struct MacVolume: View {
    let model: PlayerModel

    var body: some View {
        HStack(spacing: 2) {
            PlayerIconButton(symbol: symbol, label: model.volume == 0 ? "Unmute" : "Mute", size: 16) { model.toggleMute() }
            Slider(value: Binding(get: { model.volume }, set: { model.setVolume($0) }), in: 0...1)
                .controlSize(.small)
                .tint(.white)
                .frame(width: 90)
                .accessibilityLabel("Volume")
        }
    }

    private var symbol: String {
        switch model.volume {
        case 0: "speaker.slash.fill"
        case ..<0.34: "speaker.wave.1.fill"
        case ..<0.67: "speaker.wave.2.fill"
        default: "speaker.wave.3.fill"
        }
    }
}
