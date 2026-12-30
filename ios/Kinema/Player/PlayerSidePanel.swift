// Ported from android/phone/.../ui/PlayerPanels.kt.
import KinemaCore
import KinemaServices
import SwiftUI

/**
 * A panel at the side with the video in view beside it: Subtitles (with More languages and the
 * online search), Audio, or Playback. A pick or a step shows on the video at once and the panel
 * stays open; a tap on the video closes it.
 */
struct PlayerSidePanel: View {
    static let width: CGFloat = 340

    let model: PlayerModel
    let panel: PlayerPanel
    /// The screen's shape, to tell when Fill would look like Fit.
    let screen: CGSize

    var body: some View {
        VStack(spacing: 0) {
            header
            ScrollViewReader { list in
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) { rows }
                        .padding(.horizontal, 8).padding(.bottom, 16)
                }
                .onAppear {
                    // Only where the list starts: picking another track must not move it.
                    if panel == .languages, let on = model.labels(.subtitle).first(where: { $0.track.selected }) { list.scrollTo(on.track.id, anchor: .center) }
                }
            }
            .id(panel)
        }
        .frame(maxWidth: Self.width, maxHeight: .infinity)
        .background(Palette.background.opacity(0.92), ignoresSafeAreaEdges: .all)
        // Taps between the rows are not taps on the video.
        .contentShape(Rectangle())
        .onTapGesture {}
        .accessibilityElement(children: .contain)
        .accessibilityAction(.escape) { model.leavePanel() }
    }

    private var title: String {
        switch panel {
        case .subtitles: "Subtitles"
        case .languages: "More languages"
        case .search: "Find online"
        case .audio: "Audio"
        case .playback: "Playback"
        }
    }

    private var header: some View {
        HStack(spacing: 0) {
            if panel.parent != nil {
                PlayerIconButton(symbol: "chevron.left", label: "Back to subtitles", size: 18) { model.leavePanel() }
                    .keyboardShortcut(.cancelAction)
            }
            Text(title).font(.title3.weight(.bold)).foregroundStyle(Palette.text).lineLimit(1)
                .padding(.leading, panel.parent == nil ? 12 : 4)
                .accessibilityAddTraits(.isHeader)
            Spacer(minLength: 0)
            if panel.parent == nil {
                closeButton.keyboardShortcut(.cancelAction)
            } else {
                closeButton
            }
        }
        .padding(.horizontal, 4)
        .frame(minHeight: 52)
    }

    private var closeButton: some View {
        PlayerIconButton(symbol: "xmark", label: "Close", size: 18) { model.closePanel() }
    }

    @ViewBuilder private var rows: some View {
        switch panel {
        case .subtitles: SubtitleRows(model: model)
        case .languages: LanguageRows(model: model)
        case .search: SearchRows(model: model)
        case .audio: AudioRows(model: model)
        case .playback: PlaybackRows(model: model, screen: screen)
        }
    }
}

/// Subtitle tracks named together, so tracks that would read the same are numbered across both lists.
@MainActor
private func subtitleLists(_ model: PlayerModel) -> (first: [(track: Track, label: TrackLabel)], others: [(track: Track, label: TrackLabel)]) {
    let all = model.labels(.subtitle)
    let split = splitSubtitles(all.map(\.track), model.prefs.subtitleLanguages)
    let others = split.others.map { all[$0] }.sorted { $0.label.primary.localizedStandardCompare($1.label.primary) == .orderedAscending }
    return (split.first.map { all[$0] }, others)
}

/**
 * The tracks in the viewer's languages, More languages for the others, the online search, then
 * size, style and timing, which change on the video at once.
 */
private struct SubtitleRows: View {
    let model: PlayerModel

    var body: some View {
        let lists = subtitleLists(model)
        let all = lists.first + lists.others
        let other = lists.others.first { $0.track.selected }
        PickRow(label: "Off", selected: all.allSatisfy { !$0.track.selected }) { model.selectSubtitle(nil) }
        ForEach(lists.first, id: \.track.id) { row in
            PickRow(label: row.label.primary, value: row.track.source, selected: row.track.selected) { model.selectSubtitle(row.track.id) }
        }
        if !lists.others.isEmpty {
            OpenRow(label: "More languages", value: other?.label.primary ?? "\(lists.others.count)", selected: other != nil) { model.openPanel(.languages) }
        }
        OpenRow(label: "Find online") { model.openPanel(.search) }
        PanelDivider()
        if all.contains(where: { $0.track.selected && $0.track.isPictures }) {
            PanelNote("This track's subtitles are pictures, so their size and style can't change.")
        } else {
            ChoiceStep(label: "Size", choices: SubtitleSize.allCases, value: model.prefs.subtitleSize, name: \.label, less: "Smaller subtitles", more: "Larger subtitles") { model.setSubtitleSize($0) }
            ChoiceStep(label: "Style", choices: SubtitleStyle.allCases, value: model.prefs.subtitleStyle, name: \.label, less: "Previous style", more: "Next style") { model.setSubtitleStyle($0) }
        }
        TimingStep(model: model, kind: .subtitles, offset: model.subtitleOffsetMs) { model.setSubtitleOffset(0) }
    }
}

private struct LanguageRows: View {
    let model: PlayerModel

    var body: some View {
        ForEach(subtitleLists(model).others, id: \.track.id) { row in
            PickRow(label: row.label.primary, value: row.track.source, selected: row.track.selected) { model.selectSubtitle(row.track.id) }
                .id(row.track.id)
        }
    }
}

/// Audio tracks and their timing.
private struct AudioRows: View {
    let model: PlayerModel

    var body: some View {
        let tracks = model.labels(.audio)
        if tracks.isEmpty { PanelNote("No audio tracks this \(Device.name) can play.") }
        ForEach(tracks, id: \.track.id) { row in
            PickRow(label: row.label.primary, value: row.label.detail, selected: row.track.selected) { model.selectAudio(row.track.id) }
        }
        PanelDivider()
        TimingStep(model: model, kind: .audio, offset: model.audioOffsetMs) { model.setAudioOffset(0) }
    }
}

/// The usual speeds to pick from, then a finer speed and the picture's fit.
private struct PlaybackRows: View {
    let model: PlayerModel
    let screen: CGSize

    var body: some View {
        Text("Speed").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.muted)
            .padding(.leading, 8).padding(.bottom, 4)
            .accessibilityAddTraits(.isHeader)
        ForEach(PlayerTiming.speedChoices, id: \.self) { s in
            PickRow(label: speedLabel(s), selected: speedLabel(s) == speedLabel(model.speed)) { model.setSpeed(s) }
        }
        PanelDivider()
        StepRow(
            label: "Fine-tune", value: speedLabel(model.speed), less: "Slower", more: "Faster",
            canLess: model.speed > PlayerTiming.speedRange.lowerBound, canMore: model.speed < PlayerTiming.speedRange.upperBound
        ) { model.setSpeed(speedStep(model.speed, $0)) }
        ChoiceStep(label: "Picture", choices: PictureFit.allCases, value: model.fit, name: \.label, less: "Show more of the picture", more: "Crop more of the picture") { model.fit = $0 }
        PanelNote(model.fit == .fill && fillSameAsFit ? "Same as Fit for this video." : "\(model.fit.detail). For this video only.")
    }

    /// The video has the screen's shape.
    private var fillSameAsFit: Bool {
        guard let video = model.videoSize, video.width > 0, video.height > 0, screen.width > 0, screen.height > 0 else { return false }
        func size(_ fit: PictureFit) -> (width: Double, height: Double) { fit.size(aspect: video.width / video.height, screenW: screen.width, screenH: screen.height) }
        let whole = size(.fit), filled = size(.fill)
        return abs(whole.width - filled.width) < 2 && abs(whole.height - filled.height) < 2
    }
}

/// OpenSubtitles results for what is playing, best first. A tap downloads and shows one.
private struct SearchRows: View {
    let model: PlayerModel

    var body: some View {
        let languages = model.prefs.subtitleLanguages.map { languageName($0) ?? $0 }.joined(separator: ", ")
        VStack(alignment: .leading, spacing: 10) {
            Text("From OpenSubtitles in \(languages)").font(.footnote).foregroundStyle(Palette.muted)
            switch model.search {
            case .idle, .searching:
                HStack(spacing: 10) { ProgressView(); Text("Searching…").foregroundStyle(Palette.text) }
            case .failed(let message, let settings):
                Text(message).foregroundStyle(Palette.error)
                if !settings { Button("Try again") { model.runSearch() } }
            case .found(let results, _, let error):
                if let error { Text(error).foregroundStyle(Palette.error) }
                if results.isEmpty {
                    Text("No subtitles found in these languages. Add languages in Settings › Subtitles and audio.").foregroundStyle(Palette.text)
                }
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.horizontal, 8).padding(.bottom, 8)
        if case .found(let results, let downloading, _) = model.search {
            LazyVStack(alignment: .leading, spacing: 0) {
                ForEach(results, id: \.fileId) { s in
                    Button { if downloading == nil { model.addSubtitle(s) } } label: {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(resultTitle(s)).foregroundStyle(Palette.text)
                            Text(downloading == s.fileId ? "Downloading…" : resultDetail(s)).font(.footnote).foregroundStyle(Palette.muted).lineLimit(2)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 8).padding(.vertical, 9)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(PlayerRowStyle())
                    .disabled(downloading != nil && downloading != s.fileId)
                }
            }
        }
    }

    private func resultTitle(_ s: Subtitle) -> String {
        var parts = [languageName(s.language) ?? s.language.uppercased()]
        if s.hearingImpaired { parts.append("SDH") }
        if s.foreignPartsOnly { parts.append("Foreign parts only") }
        if s.moviehashMatch { parts.append("Matches this file") }
        return parts.joined(separator: " · ")
    }

    private func resultDetail(_ s: Subtitle) -> String {
        var parts: [String] = []
        let release = s.release.trimmingCharacters(in: .whitespaces)
        if let name = release.isEmpty ? s.fileName : release { parts.append(name) }
        if s.aiTranslated { parts.append("AI translated") }
        let n = s.downloadCount
        parts.append(n >= 1_000_000 ? "\(n / 1_000_000)M downloads" : n >= 1_000 ? "\(n / 1_000)k downloads" : "\(n) downloads")
        return parts.joined(separator: " · ")
    }
}

// MARK: Rows

/// Rows are at least this tall, to be easy to tap.
private let rowHeight: CGFloat = 44
/// Where a row's name starts, past the tick.
private let nameStart: CGFloat = 38

private struct PanelDivider: View {
    var body: some View {
        Rectangle().fill(Palette.text.opacity(0.2)).frame(height: 1).padding(.horizontal, 8).padding(.vertical, 6)
    }
}

/// A line about the row above it, in line with the names.
private struct PanelNote: View {
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text).font(.footnote).foregroundStyle(Palette.muted)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.leading, nameStart).padding(.trailing, 8).padding(.top, 2).padding(.bottom, 8)
    }
}

/// A row to pick, with a tick on the one in use.
private struct PickRow: View {
    let label: String
    var value: String?
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) { RowLine(label: label, value: value, ticked: selected, opens: false) }
            .buttonStyle(PlayerRowStyle())
            .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// A row that opens another panel; the value and the tick show when the one in use is in there.
private struct OpenRow: View {
    let label: String
    var value: String?
    var selected = false
    let action: () -> Void

    var body: some View {
        Button(action: action) { RowLine(label: label, value: value, ticked: selected, opens: true) }
            .buttonStyle(PlayerRowStyle())
            .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

private struct RowLine: View {
    let label: String
    let value: String?
    let ticked: Bool
    let opens: Bool

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "checkmark").font(.subheadline.weight(.bold)).foregroundStyle(Palette.accent)
                .frame(width: 20).opacity(ticked ? 1 : 0).accessibilityHidden(true)
            Text(label).fontWeight(ticked ? .semibold : .regular).foregroundStyle(Palette.text).lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let value { Text(value).font(.subheadline).foregroundStyle(Palette.muted).lineLimit(1).frame(maxWidth: 130, alignment: .trailing).fixedSize(horizontal: true, vertical: false) }
            if opens { Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Palette.muted).accessibilityHidden(true) }
        }
        .padding(.horizontal, 8).padding(.vertical, 6)
        .frame(minHeight: rowHeight)
        .contentShape(Rectangle())
    }
}

/// A row with a value between two arrows: a tap moves one step; held, an arrow keeps moving.
private struct StepRow: View {
    let label: String
    let value: String
    let less: String
    let more: String
    let canLess: Bool
    let canMore: Bool
    let step: (Int) -> Void

    var body: some View {
        HStack(spacing: 0) {
            Text(label).foregroundStyle(Palette.text).lineLimit(1)
            Spacer(minLength: 4)
            arrow("chevron.left", less, -1, enabled: canLess)
            Text(value).font(.subheadline.monospacedDigit()).foregroundStyle(Palette.text).lineLimit(1).minimumScaleFactor(0.8)
                .frame(width: 92)
            arrow("chevron.right", more, 1, enabled: canMore)
        }
        .padding(.leading, nameStart)
        .frame(minHeight: rowHeight)
    }

    private func arrow(_ symbol: String, _ name: String, _ side: Int, enabled: Bool) -> some View {
        Button { step(side) } label: {
            Image(systemName: symbol).font(.body.weight(.semibold)).foregroundStyle(Palette.text.opacity(enabled ? 1 : 0.25))
                .frame(width: rowHeight, height: rowHeight)
                .contentShape(Rectangle())
        }
        .buttonStyle(PlayerRowStyle())
        .buttonRepeatBehavior(.enabled)
        .disabled(!enabled)
        .accessibilityLabel(name)
        .accessibilityValue(value)
    }
}

/// A `StepRow` over a few named choices.
private struct ChoiceStep<T: Equatable>: View {
    let label: String
    let choices: [T]
    let value: T
    let name: (T) -> String
    let less: String
    let more: String
    let pick: (T) -> Void

    var body: some View {
        let i = choices.firstIndex(of: value) ?? 0
        StepRow(label: label, value: name(value), less: less, more: more, canLess: i > 0, canMore: i < choices.count - 1) { side in
            let to = min(max(i + side, 0), choices.count - 1)
            if to != i { pick(choices[to]) }
        }
    }
}

/// A `StepRow` that moves the subtitles or the sound, what that does in words, and a way back once moved.
private struct TimingStep: View {
    let model: PlayerModel
    let kind: SyncKind
    let offset: Int
    let reset: () -> Void

    var body: some View {
        StepRow(
            label: "Timing", value: SyncOffset.label(offset),
            less: kind == .audio ? "Audio sooner" : "Subtitles earlier", more: kind == .audio ? "Audio later" : "Subtitles later",
            canLess: offset > -kind.maxMs, canMore: offset < kind.maxMs
        ) { model.stepSync(kind, $0) }
        HStack(spacing: 8) {
            Text(offset == 0 ? "As in the file. Hold an arrow to move faster." : SyncOffset.describe(kind, offset))
                .font(.footnote).foregroundStyle(Palette.muted)
                .frame(maxWidth: .infinity, alignment: .leading)
            if offset != 0 {
                Button(action: reset) {
                    Text("Reset").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.text)
                        .padding(.horizontal, 14).frame(height: rowHeight).contentShape(Rectangle())
                }
                .buttonStyle(PlayerRowStyle())
            }
        }
        // As tall with the button as without, so nothing moves when it appears.
        .frame(minHeight: rowHeight)
        .padding(.leading, nameStart)
    }
}
