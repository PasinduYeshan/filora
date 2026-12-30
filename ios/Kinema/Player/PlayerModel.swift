// Ported from android/.../ui/PlayerScreen.kt at 5570daf: the player's state and rules, apart from drawing.
import AetherEngine
import AVFoundation
import Combine
import KinemaCore
import KinemaServices
import MediaPlayer
import SwiftUI

/// What is drawn over the video. Skip: a skip button. Skipped: the note after a part was skipped automatically.
enum PlayerOverlay: Equatable { case none, controls, info, upNext, skip, skipped }

/// A panel at the side of the video. More languages and the online search open from Subtitles.
enum PlayerPanel: Equatable {
    case subtitles, languages, search, audio, playback

    /// The panel this one was opened from.
    var parent: PlayerPanel? { self == .languages || self == .search ? .subtitles : nil }
}

/// The OpenSubtitles search from the Subtitles panel.
enum SubtitleSearchState: Equatable {
    case idle
    case searching
    case failed(String, settings: Bool = false)
    case found([Subtitle], downloading: UInt64? = nil, error: String? = nil)
}

enum PlayerTiming {
    static let seekStep: Double = 10
    static let controlsTimeout: Duration = .seconds(4)
    /// Without known credit times, the next-episode card shows this long before the end.
    static let upNextBeforeEnd: Double = 30
    static let upNextSeconds = 10
    /// How long the "Intro skipped" note stays.
    static let skippedNote: Duration = .seconds(6)
    /// How long "Playing another source" stays after a source tried in place of another starts.
    static let fellBackNote: Duration = .seconds(5)
    static let saveEvery: Duration = .seconds(10)
    /// Speed runs from 0.25× to 2× in steps of 0.05, as on YouTube; the engine plays video at up to 2×.
    static let speedRange: ClosedRange<Float> = 0.25...2
    /// The usual speeds, listed to pick from; any other is reached in steps.
    static let speedChoices: [Float] = [0.5, 1, 1.25, 1.5, 2]
    /// How long a sample line shows after the subtitles' size or style changes with nothing said.
    static let sampleLine: Duration = .seconds(3)
}

/// [speed] moved by [steps] of 0.05, kept in range and on the 0.05 grid.
func speedStep(_ speed: Float, _ steps: Int) -> Float {
    let at = Int((speed * 20).rounded()) + steps
    let low = Int((PlayerTiming.speedRange.lowerBound * 20).rounded()), high = Int((PlayerTiming.speedRange.upperBound * 20).rounded())
    return Float(min(max(at, low), high)) / 20
}

/// "Normal" at 1×, otherwise "1.05×", with no trailing zeros.
func speedLabel(_ speed: Float) -> String {
    let hundredths = Int((speed * 100).rounded())
    if hundredths == 100 { return "Normal" }
    var text = String(format: "%d.%02d", hundredths / 100, hundredths % 100)
    while text.hasSuffix("0") { text.removeLast() }
    if text.hasSuffix(".") { text.removeLast() }
    return text + "×"
}

/**
 * One playback session on the app's engine: where to start, saving the
 * position, tracks and their carry-over, subtitles, skip times, the next
 * episode, and trying other sources when one won't start.
 */
@MainActor
@Observable
final class PlayerModel {
    let app: AppModel
    let engine: AetherEngine
    let target: PlayTarget

    // The source playing now: the one picked, or one tried after it wouldn't start.
    private(set) var stream: StreamCandidate
    /// The debrid link: memory only.
    @ObservationIgnored private var url: URL
    private(set) var fallbacks: [StreamCandidate]
    private(set) var failedKeys: Set<String>
    let fallbackTotal: Int
    private(set) var tried: Int
    /// The source being prepared after one wouldn't start.
    private(set) var trying: StreamCandidate?
    /// A source tried in place of another is playing: said in a corner for a few seconds.
    private(set) var fellBack = false

    private(set) var detail: TitleDetail?
    private(set) var next: PlayTarget?

    var overlay: PlayerOverlay = .none {
        didSet { if overlay != oldValue { overlayChanged(from: oldValue) } }
    }
    private(set) var panel: PlayerPanel?
    /// A line to show the subtitles' new size or style with, while nothing is said.
    private(set) var sampling = false
    /// How fast it plays: carried to the next episode of the same show, Normal for anything else.
    private(set) var speed: Float = 1

    // Engine state, copied for the views.
    private(set) var playing = false
    private(set) var position: Double = 0
    private(set) var duration: Double = 0
    private(set) var sourceTime: Double = 0
    private(set) var phase: PlaybackPhase = .idle
    private(set) var firstFrame = false
    private(set) var startup: Double?
    private(set) var tracks: [Track] = []
    private(set) var cues: [SubtitleCue] = []
    /// The picture's shape as shown, so text subtitles sit on it and not in the bars; nil when unknown.
    private(set) var videoSize: CGSize?
    private(set) var error: String?
    private(set) var ended = false
    /// How the picture meets the screen: Fit for every new title.
    var fit: PictureFit = .fit { didSet { if fit != oldValue { applyFit() } } }
    /// How much later (positive) or earlier subtitles show, and the sound is heard; kept for the
    /// title, so every episode of a show has them.
    private(set) var subtitleOffsetMs = 0
    private(set) var audioOffsetMs = 0
    /// The last step, so a held button moves faster.
    @ObservationIgnored private var lastStep: (kind: SyncKind, up: Bool, at: Date, count: Int)?

    // Skip times from IntroDB, the one playing now, and what was done with them.
    private(set) var segments: [Segment] = []
    private(set) var active: Segment?
    private(set) var skipShownFor: Segment?
    @ObservationIgnored private var autoSkipped: Set<Segment> = []
    private var creditsDismissed = false

    // The next-episode card: seconds left, and whether it was turned away.
    private(set) var upNextLeft = PlayerTiming.upNextSeconds
    private var upNextDismissed = false

    var search: SubtitleSearchState = .idle
    @ObservationIgnored private var hash: UInt64?
    @ObservationIgnored private var hashTried = false
    /// Files added from OpenSubtitles: the engine's track ID and where it came from.
    @ObservationIgnored private var added: [Int: String] = [:]

    /// Choices to restore once the tracks are known, carried from the previous episode.
    @ObservationIgnored private var restore: [Track]?
    /// Whether this load has had its chance at a forced subtitle, with auto subtitles off.
    @ObservationIgnored private var forcedChecked = false
    @ObservationIgnored private var startAt: Double = 0
    @ObservationIgnored private var leaving = false
    @ObservationIgnored private var closed = false
    /// Play from beginning was asked for: it holds until something has played.
    @ObservationIgnored private let fromStart: Bool
    /// The app was left with the video paused: nothing that finishes meanwhile starts it.
    @ObservationIgnored private var away = false
    /// The app was left, with the video paused or in its small window.
    @ObservationIgnored private var inBackground = false
    /// The video is being rebuilt after a while away, and whether Play was pressed meanwhile.
    @ObservationIgnored private var restoring = false
    @ObservationIgnored private var playAfterRestore = false
    /// Left for the next episode while the credits ran: this one was watched.
    @ObservationIgnored private var leftAtCredits = false
    /// Left for another source: near its end too, the next one carries on from here.
    @ObservationIgnored private var changingSource = false
    /// After a seek away from the end, the next-episode card waits for the player to catch up.
    @ObservationIgnored private var upNextFrom = Date.distantPast
    @ObservationIgnored private var bag = Set<AnyCancellable>()
    @ObservationIgnored private var tasks: [String: Task<Void, Never>] = [:]
    /// Bumped on every touch, so the controls stay up while you use them.
    private(set) var interaction = 0

    /// Called when the player should go away; the screen dismisses itself.
    @ObservationIgnored var onClose: (() -> Void)?

    let pip = PictureInPicture()
    /// The tab the video was started from: leaving the player changes that tab's pages, whichever is on show.
    @ObservationIgnored private let tab: AppTab
    /// The pages were on show with the video in its small window. The ones it was started from have
    /// been cleared away by then, and what is there now is the viewer's own.
    @ObservationIgnored private var browsed = false

    init(app: AppModel, request: PlayRequest) {
        self.app = app
        engine = app.engine
        target = request.target
        tab = app.tab
        stream = request.stream
        url = request.url
        fallbacks = request.fallbacks
        failedKeys = request.failed
        fallbackTotal = request.triedBefore + request.fallbacks.count
        tried = request.triedBefore
        fromStart = request.fromStart
        volume = app.engine.volume
        if let carried = app.carriedTracks, carried.titleId == request.target.title.id { restore = carried.tracks }
        app.carriedTracks = nil
        if let carried = app.carriedSpeed, carried.titleId == request.target.title.id { speed = carried.speed }
        app.carriedSpeed = nil
        let saved = app.library.progress(target.title.id, season: target.season, episode: target.episode)
        if !request.fromStart, let saved, !saved.watched, saved.positionMs > 5_000 { startAt = Double(saved.positionMs) / 1000 }
    }

    var prefs: Prefs { app.settings.state }

    // MARK: Session

    /// [paused]: started while the app is away, where sound would play with no picture.
    func start(paused: Bool = false) {
        guard tasks["load"] == nil else { return }
        away = paused
        #if os(iOS)
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        #endif
        engine.nativeAudioSessionActivationEnabled = true
        engine.ownsVideoNowPlayingSession = true
        engine.ownsVideoNowPlayingCommands = true
        engine.ownsSoftwareNowPlaying = true
        // The engine outlives a session: a new title starts with the whole picture, and its own timing.
        engine.videoGravity = .resizeAspect
        engine.setFillPictureArea(nil)
        let sync = app.library.state.sync[target.title.id] ?? SyncOffsets()
        subtitleOffsetMs = sync.subtitleMs
        audioOffsetMs = sync.audioMs
        engine.setSoftwareSubtitleDelay(Double(sync.subtitleMs) / 1000)
        engine.setAudioDelay(Double(sync.audioMs) / 1000)
        engine.setNowPlayingInfo([
            MPMediaItemPropertyTitle: [target.title.name, playerEpisodeLabel(target.season, target.episode)].compactMap { $0 }.joined(separator: " · "),
            MPNowPlayingInfoPropertyMediaType: MPNowPlayingInfoMediaType.video.rawValue,
        ])
        observe()
        tasks["load"] = Task { await load(url, at: startAt) }
        tasks["detail"] = Task { await loadDetail() }
        tasks["segments"] = Task { await loadSegments() }
        tasks["save"] = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: PlayerTiming.saveEvery)
                guard let self, !Task.isCancelled else { return }
                if self.playing { self.save() }
            }
        }
        tasks["upNextWatch"] = Task { [weak self] in await self?.watchForUpNext() }
    }

    /// Ends the session: the position is saved and the engine stops.
    func close() {
        guard !closed else { return }
        closed = true
        save()
        app.library.setSync(target.title.id, SyncOffsets(subtitleMs: subtitleOffsetMs, audioMs: audioOffsetMs))
        for task in tasks.values { task.cancel() }
        tasks.removeAll()
        bag.removeAll()
        engine.pictureInPictureActive = false
        engine.stop()
        engine.videoGravity = .resizeAspect
        engine.setFillPictureArea(nil)
        engine.setSoftwareSubtitleDelay(0)
        engine.setAudioDelay(0)
        Device.keepAwake(false)
        SubtitleFiles.clear()
    }

    private func load(_ link: URL, at start: Double) async {
        forcedChecked = false
        var options = LoadOptions()
        if let audio = prefs.audioLanguage { options.preferredAudioLanguages = [audio] }
        if prefs.autoSubtitles { options.preferredSubtitleLanguages = prefs.subtitleLanguages }
        // PiP and AirPlay can't show Kinema's own subtitle overlay; the engine hands them WebVTT.
        options.prepareNativeSubtitles = true
        options.nativeSubtitlePreferredLanguages = prefs.subtitleLanguages
        options.autoplay = !away
        do {
            try await engine.load(url: link, startPosition: start > 0 ? start : nil, options: options)
            // A new source starts at 1× in the engine; the speed belongs to this session.
            if speed != 1 { engine.setRate(speed) }
            if away { engine.pause() }
        } catch is CancellationError {
            return
        } catch {
            guard !closed else { return }
            failed(error.localizedDescription)
        }
    }

    private func observe() {
        engine.$state.receive(on: RunLoop.main).sink { [weak self] state in self?.stateChanged(state) }.store(in: &bag)
        engine.$playbackPhase.receive(on: RunLoop.main).sink { [weak self] in self?.phase = $0 }.store(in: &bag)
        engine.$startupProgress.receive(on: RunLoop.main).sink { [weak self] in self?.startup = $0.map { Double($0.fraction) } }.store(in: &bag)
        engine.$duration.receive(on: RunLoop.main).sink { [weak self] in self?.duration = $0 }.store(in: &bag)
        engine.$hasFirstFrameReadyForDisplay.receive(on: RunLoop.main).sink { [weak self] ready in
            if ready { self?.firstFrameShown() }
        }.store(in: &bag)
        engine.clock.$currentTime.receive(on: RunLoop.main).sink { [weak self] time in self?.tick(time) }.store(in: &bag)
        engine.clock.$sourceTime.receive(on: RunLoop.main).sink { [weak self] in self?.sourceTime = $0 }.store(in: &bag)
        engine.$subtitleCues.receive(on: RunLoop.main).sink { [weak self] in self?.cues = $0 }.store(in: &bag)
        engine.$softwareDisplaySize.receive(on: RunLoop.main).sink { [weak self] in self?.videoSize = $0 }.store(in: &bag)
        Publishers.MergeMany(
            engine.$audioTracks.map { _ in () }.eraseToAnyPublisher(),
            engine.$subtitleTracks.map { _ in () }.eraseToAnyPublisher(),
            engine.$activeAudioTrackIndex.map { _ in () }.eraseToAnyPublisher(),
            engine.$activeSubtitleTrackIndex.map { _ in () }.eraseToAnyPublisher(),
            engine.$isSubtitleActive.map { _ in () }.eraseToAnyPublisher()
        )
        .debounce(for: .milliseconds(50), scheduler: RunLoop.main)
        .sink { [weak self] in self?.tracksChanged() }
        .store(in: &bag)
    }

    private func stateChanged(_ state: PlaybackState) {
        let isPlaying = state == .playing
        if isPlaying != playing {
            playing = isPlaying
            Device.keepAwake(isPlaying)
            if !isPlaying { save() }
        }
        switch state {
        case .ended:
            guard !ended else { return }
            save()
            app.library.record(target.title, season: target.season, episode: target.episode, positionMs: Int(duration * 1000), durationMs: duration > 0 ? Int(duration * 1000) : nil, watched: true, next: upNext)
            // The card is counting down: play the next episode now instead of the end screen.
            if overlay == .upNext, !pip.active, let next {
                goNext(next, auto: true)
                return
            }
            overlay = .none
            closePanel()
            ended = true
        case .error(let message):
            failed(message)
        default:
            break
        }
    }

    /// Wouldn't start: the next source is tried in place, or after earlier tries, the list opens with them marked.
    private func failed(_ message: String) {
        if !firstFrame && (!fallbacks.isEmpty || tried > 0) {
            overlay = .none
            tryNext()
            return
        }
        save()
        overlay = .none
        closePanel()
        // Choosing it again asks for a new link.
        app.playback.forget(stream)
        error = describe(engine.errorInfo?.kind, message)
    }

    private func describe(_ kind: PlaybackErrorKind?, _ message: String) -> String {
        switch kind {
        case .sourceOpenFailed?, .sourceRefused?, .sourceCertificateRejected?, .sourceFabricatesRanges?:
            return "The stream stopped responding. The link may have expired: go back and choose the source again."
        case .dolbyVisionRequiresHardware?, .hlsFormatUnsupported?:
            return "This \(Device.name) can't play this file's video or audio. Try a different source."
        default:
            return "Playback failed. Try a different source."
        }
    }

    private func firstFrameShown() {
        guard !firstFrame else { return }
        firstFrame = true
        trying = nil
        if tried > 0 {
            fellBack = true
            tasks["fellBack"] = Task { [weak self] in
                try? await Task.sleep(for: PlayerTiming.fellBackNote)
                self?.fellBack = false
            }
        }
        if overlay == .none { showControls() }
    }

    private func tick(_ time: Double) {
        let jumped = abs(time - position) > 2
        position = time
        if !segments.isEmpty { updateActive(jumped: jumped) }
    }

    /// The episode after this one, for Up next once this one is finished.
    private var upNext: NextEpisode? {
        guard let s = next?.season, let e = next?.episode else { return nil }
        return NextEpisode(season: s, episode: e)
    }

    func save() {
        let p = engine.currentTime
        let d = engine.duration > 0 ? engine.duration : nil
        // Left before there was a picture: what was saved before stands.
        guard p > 0 || (d != nil && firstFrame), !ended else { return }
        let positionMs = Int(p * 1000), durationMs = d.map { Int($0 * 1000) }
        app.library.record(target.title, season: target.season, episode: target.episode, positionMs: positionMs, durationMs: durationMs, watched: !changingSource && (leftAtCredits || qualifiesWatched(positionMs, durationMs)), next: upNext)
    }

    // MARK: Sources

    /**
     * The source that was playing wouldn't start: prepare the next fallback and play it
     * from the same place. When none is left, the list opens with them all marked.
     */
    private func tryNext() {
        app.playback.forget(stream)
        failedKeys.insert(streamKey(stream))
        tasks["try"]?.cancel()
        tasks["try"] = Task { [weak self] in
            guard let self else { return }
            while !Task.isCancelled {
                guard let candidate = fallbacks.first else {
                    trying = nil
                    toSources()
                    return
                }
                fallbacks.removeFirst()
                tried += 1
                trying = candidate
                do {
                    let resolved = try await app.playback.resolve(target, candidate)
                    guard let link = URL(string: resolved.url) else { throw PlaybackException("Not a link.") }
                    app.library.rememberRelease(target.title.id, SavedRelease(name: candidate.name, fileName: candidate.filename ?? resolved.fileName, size: Int(clamping: resolved.file.size)))
                    stream = candidate
                    url = link
                    hash = nil
                    hashTried = false
                    added = [:]
                    await load(link, at: startAt)
                    return
                } catch is CancellationError {
                    return
                } catch {
                    failedKeys.insert(streamKey(candidate))
                }
            }
        }
    }

    /// The playing source's quality for the Sources button: 4K, 1080p…, nil when unknown.
    var qualityNow: String? {
        (stream.quality ?? app.playback.info(stream).resolution).map { $0 == "2160p" ? "4K" : $0 }
    }

    /// A source in a few words for a note: quality, where it came from, audio.
    func sourceLabel(_ s: StreamCandidate) -> String {
        let info = app.playback.info(s)
        let quality = (s.quality ?? info.resolution).map { $0 == "2160p" ? "4K" : $0 }
        let parts = [quality, info.source, info.audio].compactMap { $0 }
        return parts.isEmpty ? String(s.name.split(separator: "\n").first ?? "") : parts.joined(separator: " · ")
    }

    // MARK: Leaving

    /// Back to the page before Play: the Sources page is gone, as on the TV, and the Resume
    /// page gives way to the title's page. After browsing with the video in its small window, the
    /// page on show stays.
    func exit() {
        leave(to: app.tab) { path in if !browsed { Self.dropPlayPages(&path) } }
    }

    /// The list in place of the player; the source picked there resumes where this one was.
    func toSources(failedNow: Bool = false) {
        guard !leaving else { return }
        changingSource = true
        var failed = failedKeys
        if failedNow { failed.insert(streamKey(stream)) }
        let target = self.target
        // Play from beginning holds until some of it has played; then the next source carries on.
        let startOver = fromStart && !firstFrame
        let list = Route.sources(target, fromStart: startOver, choose: true)
        leave(to: tab) { path in
            if !browsed { Self.dropPlayPages(&path) }
            // The viewer can have opened this same list with the video in its small window.
            if path.last != list { path.append(list) }
        }
        // After the pages change, so the page this list takes the place of can't read it first.
        app.switched = Switched(target: target, stream: stream, failed: failed.contains(streamKey(stream)), failedKeys: failed)
    }

    /// Leaves for the title's page: the one under the player, which can know the title by another ID,
    /// else one opened in place of the Resume page.
    func toTitle() {
        let ref = target.title
        leave(to: tab) { path in
            if !browsed {
                Self.dropPlayPages(&path)
                if case .title? = path.last { return }
            }
            path = app.opening(ref, on: path)
        }
    }

    /// [auto]: from the countdown card, which starts a release like this one without asking.
    func goNext(_ n: PlayTarget, auto: Bool = false) {
        guard !leaving else { return }
        leftAtCredits = active?.kind == .credits
        engine.pause()
        save()
        app.carriedTracks = (target.title.id, tracks)
        app.carriedSpeed = (target.title.id, speed)
        leave(to: tab) { path in
            if !browsed { Self.dropPlayPages(&path) }
            path.append(.sources(n, autoPlay: auto))
        }
    }

    /// The sources and Resume pages under the player, so Back from the next page never comes round to them.
    static func dropPlayPages(_ path: inout [Route]) {
        while let last = path.last {
            switch last {
            case .sources: path.removeLast()
            case .resume(let ref):
                path.removeLast()
                if case .title(let shown) = path.last, shown.id == ref.id { continue }
                path.append(.title(ref))
                return
            default: return
            }
        }
    }

    private func leave(to tab: AppTab, _ change: (inout [Route]) -> Void) {
        guard !leaving else { return }
        leaving = true
        close()
        changePages(of: tab, change)
        // The player goes once the new page is in place.
        let dismiss = onClose
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(60))
            dismiss?()
        }
    }

    /// The stack changes while the player still covers it, without animation, so the page
    /// that was under the player (Sources, saying Starting) is never seen on the way out.
    private func changePages(of tab: AppTab, _ change: (inout [Route]) -> Void) {
        var path = app.paths[tab] ?? []
        change(&path)
        var quiet = Transaction()
        quiet.disablesAnimations = true
        withTransaction(quiet) {
            app.paths[tab] = path
            app.tab = tab
        }
    }

    // MARK: Picture in Picture

    /// The viewer opened the small window: the player makes way for the pages, and waits under them.
    func putAway() {
        guard !closed else { return }
        closePanel()
        overlay = .none
        if !browsed { changePages(of: tab) { Self.dropPlayPages(&$0) } }
        browsed = true
        app.floating = true
    }

    /// The small window's own button: the player is back over the pages, as it was.
    func comeBack() {
        guard app.floating, !closed else { return }
        app.floating = false
        #if os(macOS)
        MacWindow.bringForward()
        #else
        // The player can't show under a sheet.
        app.settingsOpen = false
        #endif
    }

    /// The viewer closed the small window: the video ends where it was, and the page on show stays.
    /// With the player still in the app, it is paused there, as when the app is left without a window.
    func pipClosed() {
        guard !closed else { return }
        if app.floating { exit() } else if inBackground { backgrounded() }
    }

    // MARK: Transport

    func showControls() {
        overlay = .controls
        touch()
    }

    func touch() { interaction += 1 }

    func togglePause() {
        if ended { return }
        if restoring {
            playAfterRestore.toggle()
            touch()
            return
        }
        if playing { engine.pause() } else { engine.play() }
        touch()
    }

    /// The furthest a seek goes is a second before the end, and the last second plays out: the engine
    /// parks a seek to the very end, so the video would never finish, and Play would start it over.
    private func reachable(_ seconds: Double) -> Double {
        max(0, duration > 0 ? min(seconds, duration - 1) : seconds)
    }

    func seek(to seconds: Double) {
        let to = reachable(seconds)
        position = to
        leaveUpNext(to)
        Task { await engine.seek(to: to) }
        touch()
    }

    /// After a seek to [to]: back in the episode, the countdown to the next one stops, and is offered again at the end.
    private func leaveUpNext(_ to: Double) {
        guard overlay == .upNext, duration - to > PlayerTiming.upNextBeforeEnd else { return }
        let part = SkipRule.activeAt(SkipRule.usable(segments, Int(duration * 1000)), Int(to * 1000))
        if part?.kind == .credits { return }
        active = part
        upNextFrom = Date().addingTimeInterval(2)
        overlay = .none
    }

    /// Paused, the speed waits for the next play; the sound keeps its pitch.
    func setSpeed(_ s: Float) {
        speed = s
        engine.setRate(s)
        touch()
    }

    /// How loud the video plays, apart from the system's volume: 0 to 1, kept for the next video.
    private(set) var volume: Float

    func setVolume(_ v: Float) {
        volume = min(max(v, 0), 1)
        engine.volume = volume
        // What Unmute goes back to: something that can be heard, also when the slider was dragged to nothing.
        if volume >= 0.1 { app.volumeBeforeMute = volume }
        touch()
    }

    func changeVolume(by step: Float) {
        // On the 5% grid, so up and down come back to the same place.
        setVolume(((volume + step) * 20).rounded() / 20)
        pointerMoved()
    }

    func toggleMute() {
        setVolume(volume > 0 ? 0 : app.volumeBeforeMute)
        pointerMoved()
    }

    /// The pointer moved over the video, or a key was used: the controls show, and stay while it goes on.
    func pointerMoved() {
        guard firstFrame, !ended, error == nil, panel == nil else { return }
        switch overlay {
        case .none, .skip: showControls()
        case .controls:
            // The pointer reports far more often than the wait needs starting again.
            let now = Date()
            if now.timeIntervalSince(lastPointer) > 0.5 { lastPointer = now; touch() }
        default: break
        }
    }

    @ObservationIgnored private var lastPointer = Date.distantPast

    func seekBy(_ seconds: Double) { seek(to: engine.currentTime + seconds) }

    func restart() {
        overlay = .none
        seek(to: 0)
        engine.play()
    }

    func openInfo() {
        engine.pause()
        save()
        overlay = .info
    }

    func resume() {
        overlay = .none
        engine.play()
    }

    /// The minute the video would end if played on from here.
    var endsAt: String? {
        guard duration > 0 else { return nil }
        // At another speed the rest takes longer or shorter in clock time.
        let end = Date().addingTimeInterval(max(0, duration - position) / Double(speed))
        return "Ends at " + end.formatted(date: .omitted, time: .shortened)
    }

    private func overlayChanged(from old: PlayerOverlay) {
        tasks["overlay"]?.cancel()
        switch overlay {
        case .upNext:
            tasks["overlay"] = Task { [weak self] in await self?.countDown() }
        case .skipped:
            tasks["overlay"] = Task { [weak self] in
                try? await Task.sleep(for: PlayerTiming.skippedNote)
                guard !Task.isCancelled, self?.overlay == .skipped else { return }
                self?.overlay = .none
            }
        case .none:
            segmentChanged()
        default:
            break
        }
    }

    /// Controls hide themselves after a few seconds of playback with no touches.
    func scheduleHide() async {
        guard overlay == .controls, playing else { return }
        try? await Task.sleep(for: PlayerTiming.controlsTimeout)
        guard !Task.isCancelled, overlay == .controls, playing else { return }
        withAnimation(.easeOut(duration: 0.2)) { overlay = .none }
    }

    // MARK: Title and next episode

    private func loadDetail() async {
        guard let d = try? await app.catalog.around(target.title, season: target.season, episode: target.episode) else { return }
        detail = d
        if let s = target.season, let e = target.episode, let after = d.playableAfter(s, e) {
            next = PlayTarget(title: target.title, season: after.season, episode: after.episode)
        }
    }

    var nextEpisode: EpisodeInfo? {
        guard let next else { return nil }
        return detail?.episodes.first { $0.season == next.season && $0.episode == next.episode }
    }

    /// Near the end of an episode, offer the next one with a countdown, unless turned off or away.
    private func watchForUpNext() async {
        while !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(500))
            // Not while a panel covers the card.
            // Nor with the video in its small window, where the card can't be seen: the end screen offers the next one.
            guard next != nil, prefs.autoplayNext, !upNextDismissed, !ended, error == nil, panel == nil, !pip.active, Date() >= upNextFrom else { continue }
            let d = duration
            let nearEnd = d > PlayerTiming.upNextBeforeEnd * 4 && d - position <= PlayerTiming.upNextBeforeEnd
            let credits = active?.kind == .credits
            if (credits || nearEnd) && playing && (overlay == .none || overlay == .skip || overlay == .controls) {
                upNextLeft = PlayerTiming.upNextSeconds
                overlay = .upNext
            }
        }
    }

    /// The countdown runs while the video plays (it stops if paused), then plays the next episode.
    private func countDown() async {
        // The next episode's skip times, ready before it starts.
        if let n = next, prefs.skipMode != .off {
            let introDb = app.introDb
            Task.detached { _ = try? await introDb.segments(n.title, season: n.season, episode: n.episode) }
        }
        while upNextLeft > 0 {
            try? await Task.sleep(for: .seconds(1))
            if Task.isCancelled || overlay != .upNext { return }
            // The small window opened over the card: it is offered again once the video is back.
            if pip.active {
                overlay = .none
                return
            }
            if playing && upNextLeft > 0 { upNextLeft -= 1 }
        }
        if let next { goNext(next, auto: true) }
    }

    /// Watch credits: the card goes and doesn't come back for this video.
    func dismissUpNext() {
        upNextDismissed = true
        creditsDismissed = true
        overlay = .none
    }

    func watchAgain() {
        ended = false
        upNextDismissed = false
        creditsDismissed = false
        let link = url
        Task { await load(link, at: 0) }
    }

    // MARK: Skip times

    /// Skip times for this film or episode. They arrive in the background while it plays;
    /// without them (none known, no IMDb ID, IntroDB slow or down) nothing changes.
    private func loadSegments() async {
        guard prefs.skipMode != .off else { return }
        segments = (try? await app.introDb.segments(target.title, season: target.season, episode: target.episode)) ?? []
    }

    private func updateActive(jumped: Bool) {
        guard duration > 0 else { return }
        let usable = SkipRule.usable(segments, Int(duration * 1000))
        let now = SkipRule.activeAt(usable, Int(position * 1000))
        if now != active || jumped {
            active = now
            segmentChanged()
        }
    }

    /// What a segment shows: a skip button, or for credits the next-episode card (started by
    /// its own watch). In Skip automatically, an intro or recap is skipped the first time it
    /// plays, with a note offering to watch it.
    private func segmentChanged() {
        let s = active
        if overlay == .skip && skipShownFor != s {
            overlay = .none
            return
        }
        guard let s, !ended, error == nil else { return }
        if s.kind == .credits {
            if overlay != .none || creditsDismissed { return }
            if next != nil && prefs.autoplayNext && !upNextDismissed { return }
            skipShownFor = s
            overlay = .skip
            return
        }
        let auto = prefs.skipMode == .auto && !autoSkipped.contains(s)
        if auto && (overlay == .none || overlay == .controls) {
            autoSkipped.insert(s)
            skipShownFor = s
            Task { await engine.seek(to: reachable(Double(s.endMs) / 1000)) }
            overlay = .skipped
        } else if overlay == .none {
            skipShownFor = s
            overlay = .skip
        }
    }

    func skip(_ s: Segment) {
        // Credits: to the end, the finished screen, as if they had played.
        let to = reachable(s.kind == .credits && duration > 0 ? duration : Double(s.endMs) / 1000)
        overlay = .none
        Task {
            await engine.seek(to: to)
            engine.play()
        }
    }

    /// After an automatic skip: back to the start of the part, which now gets a button.
    func watchSkipped() {
        guard let s = skipShownFor else { return }
        overlay = .none
        Task { await engine.seek(to: Double(s.startMs) / 1000) }
    }

    // MARK: Tracks

    private func tracksChanged() {
        let list = playerTracks(engine, added: added)
        tracks = list
        guard !list.isEmpty else { return }
        var audioChanging = false
        if let previous = restore {
            restore = nil
            let plan = carryTracks(previous, list)
            if let audio = plan.audio, audio != engine.activeAudioTrackIndex {
                engine.selectAudioTrack(index: audio)
                audioChanging = true
            }
            if let subtitle = plan.subtitle {
                engine.selectSubtitleTrack(index: subtitle)
                forcedChecked = true
            } else {
                // Turned off by hand in the last episode, so they stay off.
                let subtitles = previous.filter { $0.role == .subtitle }
                if prefs.autoSubtitles, !subtitles.isEmpty, !subtitles.contains(where: \.selected) { engine.clearSubtitle() }
            }
        }
        // Auto subtitles off still shows a forced track for dialogue in another language, as on Android.
        if !forcedChecked, !audioChanging, !prefs.autoSubtitles, list.contains(where: { $0.role == .audio && $0.selected }) {
            forcedChecked = true
            if let id = forcedSubtitle(list) { engine.selectSubtitleTrack(index: id) }
        }
    }

    func selectAudio(_ id: Int) {
        guard id != engine.activeAudioTrackIndex else { return }
        engine.selectAudioTrack(index: id)
    }

    func selectSubtitle(_ id: Int?) {
        if let id { engine.selectSubtitleTrack(index: id) } else { engine.clearSubtitle() }
    }

    /// The subtitles showing now, by name, or Off.
    var subtitleNow: String {
        labels(.subtitle).first { $0.track.selected }?.label.primary ?? "Off"
    }

    func labels(_ role: Role) -> [(track: Track, label: TrackLabel)] {
        let of = tracks.filter { $0.role == role }
        let episodeName = detail?.episodes.first { $0.season == target.season && $0.episode == target.episode }?.title
        let labels = trackLabels(role, of, target.title.name, episodeName)
        return Array(zip(of, labels)).map { (track: $0.0, label: $0.1) }
    }

    func setSubtitleStyle(_ style: SubtitleStyle) {
        app.settings.update { p in
            var p = p
            p.subtitleStyle = style
            return p
        }
        showSample()
    }

    /// Fill crops the frame to cover the screen; Zoom covers the screen with the middle of the
    /// frame, enlarged by `PictureFit.zoomFactor`, so black bars inside the video leave too.
    private func applyFit() {
        switch fit {
        case .fit:
            engine.setFillPictureArea(nil)
            engine.videoGravity = .resizeAspect
        case .fill:
            engine.setFillPictureArea(nil)
            engine.videoGravity = .resizeAspectFill
        case .zoom:
            let side = 1 / PictureFit.zoomFactor
            engine.setFillPictureArea(CGRect(x: (1 - side) / 2, y: (1 - side) / 2, width: side, height: side), scaling: .cover)
        }
    }

    /// Moves subtitles or the sound later (+1) or earlier (−1) by one step; presses in quick
    /// succession (a held button repeats) move several steps at a time.
    func stepSync(_ kind: SyncKind, _ direction: Int) {
        let now = Date()
        let up = direction > 0
        var count = 0
        if let last = lastStep, last.kind == kind, last.up == up, now.timeIntervalSince(last.at) < 0.25 { count = last.count + 1 }
        lastStep = (kind, up, now, count)
        let steps = SyncOffset.stepsFor(count) * (up ? 1 : -1)
        switch kind {
        case .subtitles: setSubtitleOffset(SyncOffset.step(.subtitles, subtitleOffsetMs, steps))
        case .audio: setAudioOffset(SyncOffset.step(.audio, audioOffsetMs, steps))
        }
    }

    // MARK: Panels

    /// A panel takes the side of the screen, so the controls step aside for it. The
    /// next-episode card is counting down, and stays.
    func openPanel(_ p: PlayerPanel) {
        guard !ended, error == nil, overlay != .upNext else { return }
        panel = p
        if overlay == .controls || overlay == .info { overlay = .none }
        if p == .search {
            if case .found = search {} else { runSearch() }
        }
    }

    func closePanel() {
        panel = nil
        sampling = false
    }

    /// Back to the panel this one was opened from, or to the video.
    func leavePanel() {
        if let parent = panel?.parent { panel = parent } else { closePanel() }
    }

    /// The overlay applies it to the clock; the engine applies it to what it draws for Picture in Picture.
    func setSubtitleOffset(_ ms: Int) {
        subtitleOffsetMs = ms
        engine.setSoftwareSubtitleDelay(Double(ms) / 1000)
        saveSync()
        touch()
    }

    /// The engine re-anchors playback for each change, so a run of steps is applied once, when it stops.
    func setAudioOffset(_ ms: Int) {
        audioOffsetMs = ms
        tasks["audioDelay"]?.cancel()
        tasks["audioDelay"] = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(500))
            guard let self, !Task.isCancelled else { return }
            self.engine.setAudioDelay(Double(self.audioOffsetMs) / 1000)
        }
        saveSync()
        touch()
    }

    private func saveSync() {
        tasks["syncSave"]?.cancel()
        tasks["syncSave"] = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(800))
            guard let self, !Task.isCancelled else { return }
            self.app.library.setSync(self.target.title.id, SyncOffsets(subtitleMs: self.subtitleOffsetMs, audioMs: self.audioOffsetMs))
        }
    }

    func setSubtitleSize(_ size: SubtitleSize) {
        app.settings.update { p in
            var p = p
            p.subtitleSize = size
            return p
        }
        showSample()
    }

    private func showSample() {
        sampling = true
        tasks["sample"]?.cancel()
        tasks["sample"] = Task { [weak self] in
            try? await Task.sleep(for: PlayerTiming.sampleLine)
            if !Task.isCancelled { self?.sampling = false }
        }
    }

    // MARK: Subtitle search

    func runSearch() {
        search = .searching
        tasks["search"]?.cancel()
        tasks["search"] = Task { [weak self] in
            guard let self else { return }
            let result: SubtitleSearchState
            if !app.secrets.has(.openSubtitlesKey) {
                result = .failed("Add your OpenSubtitles API key in Settings › Subtitles and audio to search for subtitles.", settings: true)
            } else {
                do {
                    let languages = prefs.subtitleLanguages
                    let at = target.title.imdbId.flatMap { id in try? subtitleTarget(Target(imdbId: id, season: target.season, episode: target.episode)) }
                    if !hashTried {
                        hash = await playerStreamHash(url)
                        hashTried = true
                    }
                    let query = SubtitleQuery(
                        imdb: at?.imdb,
                        season: at?.season,
                        episode: at?.episode,
                        text: at == nil ? target.title.name : nil,
                        languages: languages,
                        movieHash: hash
                    )
                    var seen = Set<UInt64>()
                    // One row per file.
                    let unique = try await app.openSubtitles.search(query).filter { seen.insert($0.fileId).inserted }
                    result = .found(Array(rankSubtitles(unique, languages).prefix(60)))
                } catch is CancellationError {
                    return
                } catch {
                    result = .failed(error.localizedDescription.isEmpty ? "The search failed. Try again." : error.localizedDescription)
                }
            }
            guard !Task.isCancelled else { return }
            search = result
        }
    }

    func addSubtitle(_ sub: Subtitle) {
        guard case .found(let results, _, _) = search else { return }
        search = .found(results, downloading: sub.fileId)
        tasks["download"] = Task { [weak self] in
            guard let self else { return }
            do {
                let file = try await app.openSubtitles.download(sub.fileId)
                var ext = file.fileName.flatMap { name -> String? in
                    guard let dot = name.lastIndex(of: ".") else { return nil }
                    let e = name[name.index(after: dot)...].lowercased()
                    return !e.isEmpty && e.allSatisfy({ $0.isLetter || $0.isNumber }) ? e : nil
                }
                if ext == nil { ext = sub.format?.lowercased() }
                if let reason = subtitleRejection(ext, UInt64(file.bytes.count)) { throw PlaybackException(reason) }
                guard let ext, playerSubtitleExtensionOK(ext) else {
                    throw PlaybackException("The player can't show \(ext?.uppercased() ?? "these") subtitles. Pick another.")
                }
                let saved = try SubtitleFiles.save(file.bytes, fileId: sub.fileId, ext: ext)
                let name = file.fileName ?? (sub.release.trimmingCharacters(in: .whitespaces).isEmpty ? nil : sub.release)
                let track = engine.addExternalSubtitleTrack(ExternalSubtitleTrack(url: saved, name: name, language: sub.language, isHearingImpaired: sub.hearingImpaired))
                added[track.id] = "OpenSubtitles"
                engine.selectSubtitleTrack(index: track.id)
                search = .found(results)
                closePanel()
                if !away { engine.play() }
            } catch is CancellationError {
                return
            } catch {
                search = .found(results, error: (error as? PlaybackException)?.message ?? "The download failed. Try another.")
            }
        }
    }

    // MARK: App lifecycle

    /// Leaving the app pauses, so the film doesn't play on unseen and the position is saved,
    /// unless it carries on in Picture in Picture.
    func backgrounded() {
        inBackground = true
        guard !engine.pictureInPictureActive else { return }
        away = true
        engine.pause()
        save()
    }

    /// Back in the app: a video paused by leaving stays paused until Play.
    /// After a while away the engine has let go of the video; it is rebuilt where it was.
    func foregrounded() {
        if inBackground, !app.floating { pip.bringBack() }
        inBackground = false
        away = false
        guard !closed, !ended, error == nil, !restoring, engine.needsForegroundVideoRestore else { return }
        restoring = true
        playAfterRestore = false
        tasks["restore"] = Task { [weak self] in
            guard let self else { return }
            defer { restoring = false }
            do {
                try await engine.reloadAtCurrentPosition()
                guard !closed else { return }
                if speed != 1 { engine.setRate(speed) }
                if playAfterRestore && !away { engine.play() } else { engine.pause() }
            } catch is CancellationError {
                return
            } catch {
                if !closed { failed(error.localizedDescription) }
            }
        }
    }
}
