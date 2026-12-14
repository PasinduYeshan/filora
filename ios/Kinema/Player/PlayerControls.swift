import AetherEngine
import KinemaCore
import SwiftUI

/// Round icon button on the video.
struct PlayerIconButton: View {
    let symbol: String
    let label: String
    var size: CGFloat = 22
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: size, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: size * 2.2, height: size * 2.2)
                .contentShape(Circle())
        }
        .buttonStyle(PressStyle())
        .accessibilityLabel(label)
    }
}

/**
 * The controls over the video: close, title and episode at the top with the
 * actions on the right; play/pause and ±10 s in the middle; the scrubber,
 * times and "Ends at" along the bottom.
 */
struct PlayerControls: View {
    @Bindable var model: PlayerModel
    let pip: PictureInPicture
    /// The top edge of the bottom bar, so subtitles can sit above it.
    @Binding var bottomBar: CGFloat

    @State private var scrubbing: Double?
    @State private var thumbnail: CGImage?
    @State private var thumbTask: Task<Void, Never>?

    var body: some View {
        ZStack {
            LinearGradient(colors: [.black.opacity(0.65), .clear, .clear, .black.opacity(0.75)], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea()
                .allowsHitTesting(false)

            VStack(spacing: 0) {
                top
                Spacer()
                bottom
            }
            .padding(.horizontal, 24)
            .padding(.vertical, 16)

            center
        }
        .transition(.opacity)
    }

    private var top: some View {
        HStack(alignment: .center, spacing: 8) {
            PlayerIconButton(symbol: "xmark", label: "Close", size: 18) { model.exit() }
            Button { model.openInfo() } label: {
                VStack(alignment: .leading, spacing: 2) {
                    Text(model.target.title.name)
                        .font(.headline)
                        .foregroundStyle(.white)
                        .lineLimit(1)
                    if let line = playerEpisodeLine(model.target, model.detail) {
                        Text(line).font(.subheadline).foregroundStyle(.white.opacity(0.8)).lineLimit(1)
                    }
                }
            }
            .buttonStyle(.plain)
            Spacer()
            AirPlayButton().frame(width: 44, height: 44)
            if pip.possible {
                PlayerIconButton(symbol: pip.active ? "pip.exit" : "pip.enter", label: "Picture in Picture", size: 18) { pip.toggle() }
            }
        }
    }

    /// Speed and how fast it plays now; opens the list of speeds above it.
    private var speedPill: some View {
        PlayerActionPill(symbol: "gauge.with.dots.needle.67percent", label: "Speed", value: speedLabel(model.speed), active: model.showSpeed) {
            model.showSpeed = true
            model.touch()
        }
        .popover(isPresented: $model.showSpeed, arrowEdge: .bottom) {
            PlayerSpeedPanel(model: model)
                .presentationCompactAdaptation(.popover)
                .presentationBackground(Palette.panel)
        }
    }

    private var center: some View {
        HStack(spacing: 56) {
            PlayerIconButton(symbol: "gobackward.10", label: "Back 10 seconds", size: 30) { model.seekBy(-PlayerTiming.seekStep) }
            Group {
                if model.phase == .loading || model.phase == .rebuffering || model.phase == .seeking || isStalled {
                    ProgressView().controlSize(.large).tint(.white).frame(width: 88, height: 88)
                } else {
                    PlayerIconButton(symbol: model.playing ? "pause.fill" : "play.fill", label: model.playing ? "Pause" : "Play", size: 40) { model.togglePause() }
                }
            }
            PlayerIconButton(symbol: "goforward.10", label: "Forward 10 seconds", size: 30) { model.seekBy(PlayerTiming.seekStep) }
        }
    }

    private var isStalled: Bool {
        if case .stalled = model.phase { return true }
        return false
    }

    private var bottom: some View {
        VStack(spacing: 12) {
            if let skip = model.active, skip.kind != .credits, model.overlay == .controls {
                HStack {
                    PlayerSkipPill(label: skip.kind.skipLabel) { model.skip(skip) }
                    Spacer()
                }
            }
            scrubber
            HStack {
                Text(playerTime(scrubbing ?? model.position))
                Spacer()
                Text(([model.endsAt] + ["-" + playerTime(max(0, model.duration - (scrubbing ?? model.position)))]).compactMap { $0 }.joined(separator: "  ·  "))
            }
            .font(.caption.monospacedDigit())
            .foregroundStyle(.white.opacity(0.85))
            HStack(spacing: 10) {
                PlayerActionPill(symbol: "captions.bubble", label: "Subtitles", value: model.subtitleNow) {
                    model.showTracks = true
                    model.touch()
                }
                speedPill
                if model.target.title.kind == .series {
                    PlayerActionPill(symbol: "list.bullet", label: "Episodes") { model.toTitle() }
                }
                Spacer(minLength: 0)
                if let next = model.next {
                    Button { model.goNext(next) } label: {
                        Label("Next episode", systemImage: "forward.end.fill")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 16)
                            .frame(height: 44)
                            .overlay(Capsule().stroke(.white.opacity(0.4)))
                            .contentShape(Capsule())
                    }
                    .buttonStyle(PressStyle())
                }
            }
        }
        .background(GeometryReader { geo in
            Color.clear.onAppear { bottomBar = geo.frame(in: .global).minY }
                .onChange(of: geo.frame(in: .global).minY) { _, y in bottomBar = y }
        })
    }

    private var scrubber: some View {
        GeometryReader { geo in
            let duration = max(model.duration, 0.001)
            let shown = scrubbing ?? model.position
            let fraction = min(max(shown / duration, 0), 1)
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.25)).frame(height: scrubbing == nil ? 5 : 8)
                Capsule().fill(Palette.accent).frame(width: geo.size.width * fraction, height: scrubbing == nil ? 5 : 8)
                Circle().fill(.white).frame(width: scrubbing == nil ? 14 : 22)
                    .offset(x: geo.size.width * fraction - (scrubbing == nil ? 7 : 11))
                if let seconds = scrubbing {
                    preview(seconds)
                        .offset(x: min(max(geo.size.width * fraction - 90, 0), geo.size.width - 180), y: -86)
                }
            }
            .frame(height: 28)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        let at = min(max(value.location.x / geo.size.width, 0), 1) * duration
                        scrubbing = at
                        model.touch()
                        requestThumbnail(at)
                    }
                    .onEnded { _ in
                        if let at = scrubbing { model.seek(to: at) }
                        scrubbing = nil
                        thumbnail = nil
                    }
            )
            .animation(.easeOut(duration: 0.12), value: scrubbing == nil)
        }
        .frame(height: 28)
    }

    @ViewBuilder
    private func preview(_ seconds: Double) -> some View {
        VStack(spacing: 4) {
            if let thumbnail {
                Image(decorative: thumbnail, scale: 1).resizable().aspectRatio(contentMode: .fit)
                    .frame(width: 180).clipShape(RoundedRectangle(cornerRadius: 6))
            }
            Text(playerTime(seconds)).font(.caption.monospacedDigit().weight(.semibold)).foregroundStyle(.white)
                .padding(.horizontal, 8).padding(.vertical, 3)
                .background(.black.opacity(0.7), in: Capsule())
        }
        .frame(width: 180)
        .allowsHitTesting(false)
    }

    /// One still at a time; a newer position replaces a request still waiting.
    private func requestThumbnail(_ seconds: Double) {
        guard model.engine.supportsCacheBackedStills else { return }
        thumbTask?.cancel()
        let engine = model.engine
        thumbTask = Task {
            try? await Task.sleep(for: .milliseconds(60))
            guard !Task.isCancelled else { return }
            let image = await engine.scrubThumbnail(atSeconds: seconds)
            guard !Task.isCancelled, scrubbing != nil else { return }
            if let image { thumbnail = image }
        }
    }
}

/// A labelled action under the scrubber, with what is set now beside its name. White while its menu is open.
struct PlayerActionPill: View {
    let symbol: String
    let label: String
    var value: String? = nil
    var active = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 8) {
                Image(systemName: symbol).font(.system(size: 16, weight: .semibold))
                Text(label).font(.subheadline.weight(.semibold))
                if let value {
                    Text(value).font(.subheadline.monospacedDigit())
                        .foregroundStyle(active ? Palette.accentOnLight : .white.opacity(0.7))
                        .lineLimit(1)
                }
            }
            .foregroundStyle(active ? Palette.background : .white)
            .padding(.horizontal, 16)
            .frame(height: 44)
            .background(active ? Color.white : Color.white.opacity(0.14), in: Capsule())
            .contentShape(Capsule())
        }
        .buttonStyle(PressStyle())
        .accessibilityLabel(label)
        .accessibilityValue(value ?? "")
    }
}

/// Speed in steps of 0.05: − and + either side of it, a slider, and quick choices that pick and close.
struct PlayerSpeedPanel: View {
    let model: PlayerModel

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Playback speed").font(.headline).foregroundStyle(Palette.text)
            HStack(spacing: 12) {
                stepButton("minus", "Slower", -1, enabled: model.speed > PlayerTiming.speedRange.lowerBound)
                Text(speedLabel(model.speed))
                    .font(.title2.weight(.semibold).monospacedDigit())
                    .foregroundStyle(Palette.text)
                    .frame(maxWidth: .infinity)
                    .contentTransition(.numericText())
                stepButton("plus", "Faster", 1, enabled: model.speed < PlayerTiming.speedRange.upperBound)
            }
            Slider(
                value: Binding(get: { Double(model.speed) }, set: { model.setSpeed(speedStep(Float($0), 0)) }),
                in: Double(PlayerTiming.speedRange.lowerBound)...Double(PlayerTiming.speedRange.upperBound),
                step: 0.05
            )
            .tint(Palette.accent)
            .accessibilityLabel("Playback speed")
            .accessibilityValue(speedLabel(model.speed))
            HStack(spacing: 8) {
                ForEach(PlayerTiming.speedChoices, id: \.self) { s in
                    let on = Int((s * 100).rounded()) == Int((model.speed * 100).rounded())
                    Button {
                        model.setSpeed(s)
                        model.showSpeed = false
                    } label: {
                        Text(speedLabel(s))
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(on ? Palette.background : Palette.text)
                            .padding(.horizontal, 12)
                            .frame(minWidth: 44, minHeight: 36)
                            .background(on ? Palette.accentHigh : Palette.raised, in: Capsule())
                            .contentShape(Capsule())
                    }
                    .buttonStyle(PressStyle())
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
            Text("The sound keeps its pitch.").font(.footnote).foregroundStyle(Palette.muted)
        }
        .padding(16)
        .frame(width: 360)
    }

    private func stepButton(_ symbol: String, _ label: String, _ steps: Int, enabled: Bool) -> some View {
        Button {
            model.setSpeed(speedStep(model.speed, steps))
        } label: {
            Image(systemName: symbol)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(Palette.text.opacity(enabled ? 1 : 0.3))
                .frame(width: 44, height: 44)
                .background(Palette.raised, in: Circle())
        }
        .buttonStyle(PressStyle())
        .disabled(!enabled)
        .accessibilityLabel(label)
    }
}

/// "Skip intro" over the video, bottom left.
struct PlayerSkipPill: View {
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Label(label, systemImage: "forward.fill")
                .font(.subheadline.weight(.semibold))
                .padding(.horizontal, 16).padding(.vertical, 10)
                .foregroundStyle(Palette.background)
                .background(.white, in: Capsule())
        }
        .buttonStyle(PressStyle())
    }
}
