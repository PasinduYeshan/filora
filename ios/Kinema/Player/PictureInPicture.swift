import AetherEngine
import AVKit
import Combine
import SwiftUI

/**
 * Picture in Picture on whichever route the engine picked: around its own
 * AVPlayerLayer on the native route, or the controller it builds on the
 * software route (rebuilt on every change). Tells the engine when the window
 * is up, which keeps the pipeline alive in the background, and the player when
 * to make way for the pages and when to come back.
 */
@MainActor
@Observable
final class PictureInPicture: NSObject, AVPictureInPictureControllerDelegate {
    private(set) var possible = false
    private(set) var active = false
    @ObservationIgnored private var controller: AVPictureInPictureController?
    @ObservationIgnored private var possibleWatch: NSKeyValueObservation?
    @ObservationIgnored private var bag = Set<AnyCancellable>()
    @ObservationIgnored private weak var player: PlayerModel?
    /// What the controller was built around: the native layer or the software source.
    @ObservationIgnored private var builtFor: AnyObject?
    /// The window was asked for with the player's button, and not opened by leaving the app.
    @ObservationIgnored private var asked = false
    /// The window is closing because the video goes back to the player.
    @ObservationIgnored private var returning = false

    func attach(_ player: PlayerModel) {
        self.player = player
        let engine = player.engine
        guard AVPictureInPictureController.isPictureInPictureSupported() else { return }
        Publishers.CombineLatest(engine.$videoRoute, engine.$softwarePiPSource.map { $0 != nil })
            .receive(on: RunLoop.main)
            .sink { [weak self] _, _ in self?.rebuild() }
            .store(in: &bag)
        engine.$hasFirstFrameReadyForDisplay
            .receive(on: RunLoop.main)
            .filter { $0 }
            .sink { [weak self] _ in self?.rebuild() }
            .store(in: &bag)
    }

    func detach() {
        controller?.stopPictureInPicture()
        controller = nil
        builtFor = nil
        possibleWatch = nil
        bag.removeAll()
        player?.engine.pictureInPictureActive = false
        player = nil
        active = false
        possible = false
    }

    private func rebuild() {
        guard let engine = player?.engine else { return }
        // Only a new layer or source gets a new controller: AVKit keeps observing the old one's
        // layer, and releasing a controller it still observes crashes.
        let basis: AnyObject? = engine.nativePlayerLayer ?? engine.softwarePiPSource
        if basis === builtFor { return }
        builtFor = basis
        let next: AVPictureInPictureController?
        if let layer = engine.nativePlayerLayer {
            next = AVPictureInPictureController(playerLayer: layer)
        } else if let source = engine.softwarePiPSource {
            next = source.makePictureInPictureController()
        } else {
            next = nil
        }
        controller = next
        next?.delegate = self
        #if os(iOS)
        next?.canStartPictureInPictureAutomaticallyFromInline = true
        #endif
        possibleWatch = next?.observe(\.isPictureInPicturePossible, options: [.initial, .new]) { [weak self] c, _ in
            let value = c.isPictureInPicturePossible
            Task { @MainActor in self?.possible = value }
        }
        if next == nil { possible = false }
        // The window went with the picture it showed, and the controller let go here never says so.
        stopped()
    }

    func toggle() {
        guard let controller else { return }
        if controller.isPictureInPictureActive {
            returning = true
            controller.stopPictureInPicture()
        } else {
            asked = true
            controller.startPictureInPicture()
        }
    }

    /// The app is open again, and the window that leaving it opened goes back to the player.
    func bringBack() {
        guard active, !returning, let controller else { return }
        returning = true
        controller.stopPictureInPicture()
    }

    /// The window has gone: the video is back in the player, or the viewer closed it.
    private func stopped() {
        guard active else { return }
        active = false
        let back = returning
        returning = false
        if !back { player?.pipClosed() }
    }

    nonisolated func pictureInPictureControllerWillStartPictureInPicture(_ controller: AVPictureInPictureController) {
        MainActor.assumeIsolated {
            player?.engine.pictureInPictureActive = true
            active = true
            returning = false
        }
    }

    nonisolated func pictureInPictureControllerDidStartPictureInPicture(_ controller: AVPictureInPictureController) {
        MainActor.assumeIsolated {
            if asked { player?.putAway() }
            asked = false
        }
    }

    #if os(macOS)
    // On the Mac the engine is told before the window goes: a change to the picture while the window
    // is taken down crashes the system's process that draws it.
    nonisolated func pictureInPictureControllerWillStopPictureInPicture(_ controller: AVPictureInPictureController) {
        MainActor.assumeIsolated { player?.engine.pictureInPictureActive = false }
    }
    #endif

    nonisolated func pictureInPictureControllerDidStopPictureInPicture(_ controller: AVPictureInPictureController) {
        MainActor.assumeIsolated {
            #if os(iOS)
            player?.engine.pictureInPictureActive = false
            #endif
            stopped()
        }
    }

    nonisolated func pictureInPictureController(_ controller: AVPictureInPictureController, failedToStartPictureInPictureWithError error: Error) {
        MainActor.assumeIsolated {
            player?.engine.pictureInPictureActive = false
            active = false
            asked = false
        }
    }

    nonisolated func pictureInPictureController(
        _ controller: AVPictureInPictureController,
        restoreUserInterfaceForPictureInPictureStopWithCompletionHandler completionHandler: @escaping (Bool) -> Void
    ) {
        MainActor.assumeIsolated {
            returning = true
            player?.comeBack()
        }
        completionHandler(true)
    }
}

#if os(iOS)
/// The system's AirPlay button.
struct AirPlayButton: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let view = AVRoutePickerView()
        view.tintColor = .white
        view.activeTintColor = UIColor(Palette.accent)
        view.prioritizesVideoDevices = true
        return view
    }

    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {}
}
#else
/// The AirPlay button while the system's player shows the video; there is nothing to send on the engine's own route.
struct MacAirPlay: View {
    let engine: AetherEngine
    @State private var player: AVPlayer?

    var body: some View {
        ZStack {
            if let player { AirPlayButton(player: player).frame(width: 44, height: 44) }
        }
        .onReceive(engine.$currentAVPlayer.receive(on: RunLoop.main)) { player = $0 }
    }
}

/// The system's AirPlay button. On the Mac it sends the player it is given.
private struct AirPlayButton: NSViewRepresentable {
    let player: AVPlayer

    func makeNSView(context: Context) -> AVRoutePickerView {
        let view = AVRoutePickerView()
        view.isRoutePickerButtonBordered = false
        view.setRoutePickerButtonColor(.white, for: .normal)
        view.setRoutePickerButtonColor(NSColor(Palette.accent), for: .active)
        view.player = player
        return view
    }

    func updateNSView(_ nsView: AVRoutePickerView, context: Context) {
        if nsView.player !== player { nsView.player = player }
    }
}
#endif
