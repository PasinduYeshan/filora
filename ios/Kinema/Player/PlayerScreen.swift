// Ported from android/.../ui/PlayerScreen.kt at 5570daf.
import AetherEngine
import KinemaCore
import SwiftUI

/**
 * Player: watch, with resume and next episode. A tap shows or hides the
 * controls; a double tap on either side seeks 10 s; a pinch out fills the screen, and a pinch in fits the whole picture again.
 */
struct PlayerScreen: View {
    let request: PlayRequest
    /// Takes the player off the screen.
    let closed: () -> Void

    @Environment(AppModel.self) private var app
    @Environment(\.scenePhase) private var scenePhase
    @State private var model: PlayerModel?
    @State private var bottomBar: CGFloat = 0
    /// A double tap on a side: which side, shown briefly.
    @State private var seekFlash: Double?

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if let model {
                content(model)
            }
        }
        // Under the pages while the video is in its small window: there to come back to, and out of reach.
        .disabled(app.floating)
        .allowsHitTesting(!app.floating)
        .accessibilityHidden(app.floating)
        .onAppear {
            guard model == nil else { return }
            let m = PlayerModel(app: app, request: request)
            m.onClose = closed
            model = m
            app.player = m
            m.pip.attach(m)
            #if os(iOS)
            // The app can be left while a source is prepared.
            m.start(paused: scenePhase == .background)
            #else
            m.start()
            #endif
        }
        .onDisappear {
            model?.pip.detach()
            model?.close()
            if app.player === model { app.player = nil }
            // The window closed with the video on: opened again, it shows the pages.
            closed()
        }
        #if os(iOS)
        .onChange(of: scenePhase) { _, phase in
            if phase == .background { model?.backgrounded() } else if phase == .active { model?.foregrounded() }
        }
        #endif
    }

    @ViewBuilder
    private func content(_ model: PlayerModel) -> some View {
        GeometryReader { geo in
            ZStack {
                AetherPlayerSurface(engine: model.engine)
                    .ignoresSafeArea()
                    // Black until the first picture is ready, so a new layer never shows a stale or empty frame.
                    .opacity(model.firstFrame ? 1 : 0)

                PlayerSubtitles(
                    model: model,
                    lift: model.overlay == .controls && bottomBar > 0 ? max(0, geo.frame(in: .global).maxY - bottomBar + 12) : 0,
                    covered: model.panel == nil ? 0 : PlayerSidePanel.width + geo.safeAreaInsets.trailing
                )
                .ignoresSafeArea()
                .opacity(model.overlay == .info || model.ended || model.error != nil ? 0 : 1)

                gestures(model, size: geo.size)

                if !model.firstFrame && model.error == nil {
                    loading(model)
                }

                if let flash = seekFlash {
                    Image(systemName: flash < 0 ? "gobackward.10" : "goforward.10")
                        .font(.system(size: 40, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(28)
                        .background(.black.opacity(0.45), in: Circle())
                        .frame(maxWidth: .infinity, alignment: flash < 0 ? .leading : .trailing)
                        .padding(.horizontal, geo.size.width * 0.12)
                        .allowsHitTesting(false)
                        .transition(.opacity)
                }

                overlays(model, screen: CGSize(width: geo.size.width + geo.safeAreaInsets.leading + geo.safeAreaInsets.trailing, height: geo.size.height + geo.safeAreaInsets.top + geo.safeAreaInsets.bottom))
            }
        }
        .animation(.easeOut(duration: 0.2), value: model.overlay)
        .animation(.easeOut(duration: 0.2), value: model.panel)
        .task(id: model.interaction) { await model.scheduleHide() }
        .task(id: model.playing) { await model.scheduleHide() }
    }

    #if os(macOS)
    private func gestures(_ model: PlayerModel, size: CGSize) -> some View {
        MacPlayerInput(model: model)
    }
    #else
    /// Taps, double taps on the sides, and pinch to fill.
    private func gestures(_ model: PlayerModel, size: CGSize) -> some View {
        Color.clear
            .contentShape(Rectangle())
            .ignoresSafeArea()
            .gesture(
                SpatialTapGesture(count: 2).onEnded { value in
                    if model.overlay == .upNext { turnAwayUpNext(model) }
                    guard model.overlay == .none || model.overlay == .controls else { return }
                    let back = value.location.x < size.width / 2
                    model.seekBy(back ? -PlayerTiming.seekStep : PlayerTiming.seekStep)
                    withAnimation(.easeOut(duration: 0.1)) { seekFlash = back ? -1 : 1 }
                    Task {
                        try? await Task.sleep(for: .milliseconds(600))
                        withAnimation(.easeOut(duration: 0.25)) { seekFlash = nil }
                    }
                }
                .exclusively(before: TapGesture().onEnded {
                    if model.panel != nil {
                        model.closePanel()
                        return
                    }
                    switch model.overlay {
                    case .none, .skip, .skipped: model.showControls()
                    case .controls: model.overlay = .none
                    case .upNext: turnAwayUpNext(model)
                    case .info: break
                    }
                })
            )
            .simultaneousGesture(
                MagnifyGesture().onEnded { value in
                    if value.magnification > 1.08, model.fit == .fit { model.fit = .fill } else if value.magnification < 0.92 { model.fit = .fit }
                }
            )
    }

    /// A touch while the next episode counts down wants the video: the countdown is over for good, as
    /// after Watch credits, and the controls show. The next episode is offered again at the end.
    private func turnAwayUpNext(_ model: PlayerModel) {
        model.dismissUpNext()
        model.showControls()
    }

    #endif

    @ViewBuilder
    private func loading(_ model: PlayerModel) -> some View {
        ZStack(alignment: .topLeading) {
            VStack(spacing: 14) {
                ProgressView().controlSize(.large).tint(.white)
                if let fraction = model.startup, fraction > 0 {
                    ProgressView(value: fraction).tint(Palette.accent).frame(width: 180)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .allowsHitTesting(false)
            // The close button works while it loads.
            if model.overlay != .controls {
                PlayerIconButton(symbol: "xmark", label: "Close", size: 18) { model.exit() }
                    .padding(.horizontal, 24).padding(.vertical, 16)
            }
        }
    }

    @ViewBuilder
    private func overlays(_ model: PlayerModel, screen: CGSize) -> some View {
        if let message = model.error {
            PlayerErrorScreen(model: model, message: message)
        } else if model.ended {
            PlayerFinishedScreen(model: model)
        } else {
            // A panel covers where the cards and buttons sit; what is due shows when it closes.
            switch model.panel == nil ? model.overlay : .none {
            case .controls:
                PlayerControls(model: model, bottomBar: $bottomBar)
            case .info:
                PlayerInfoPanel(model: model)
            case .upNext:
                if let next = model.next {
                    PlayerUpNextCard(model: model, next: next)
                        .padding(32)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                }
            case .skip:
                if let s = model.skipShownFor {
                    PlayerSkipPill(label: s.kind.skipLabel) { model.skip(s) }
                        .padding(32)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                }
            case .skipped:
                if let s = model.skipShownFor {
                    PlayerSkippedNote(kind: s.kind) { model.watchSkipped() }
                        .padding(32)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                }
            case .none:
                EmptyView()
            }

            if let panel = model.panel {
                PlayerSidePanel(model: model, panel: panel, screen: screen)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .trailing)
                    .transition(.opacity)
            }

            sourceNote(model)
                .padding(.top, 24).padding(.trailing, 24 + (model.panel == nil ? 0 : PlayerSidePanel.width))
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
        }
    }

    @ViewBuilder
    private func sourceNote(_ model: PlayerModel) -> some View {
        if let trying = model.trying {
            PlayerSourceNote(
                title: "Trying another source (\(model.tried) of \(model.fallbackTotal))",
                detail: "The one you picked didn't start. Now: \(model.sourceLabel(trying)).",
                action: "Choose a source"
            ) { model.toSources() }
        } else if model.fellBack {
            PlayerSourceNote(title: "Playing another source", detail: model.sourceLabel(model.stream))
        }
    }
}

/// The subtitles over the picture. It reads the clock itself, so each tick of the clock
/// redraws this view alone and not the whole player.
private struct PlayerSubtitles: View {
    let model: PlayerModel
    let lift: CGFloat
    let covered: CGFloat

    var body: some View {
        SubtitleOverlay(
            cues: model.cues,
            // A later offset shows each line as if the clock were that much behind.
            time: model.sourceTime - Double(model.subtitleOffsetMs) / 1000,
            style: model.prefs.subtitleStyle,
            size: model.prefs.subtitleSize,
            lift: lift,
            covered: covered,
            sample: model.sampling && model.panel == .subtitles ? "This is how subtitles look" : nil,
            fit: model.fit,
            video: model.videoSize
        )
    }
}
