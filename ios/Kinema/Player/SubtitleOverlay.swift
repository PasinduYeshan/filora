import AetherEngine
import KinemaCore
import KinemaServices
import SwiftUI

/**
 * Draws the subtitles in the chosen style, ignoring the file's own fonts and
 * sizes so every video looks the same (italics and colours stay). Text lines sit
 * on the picture, not in the bars of a letterboxed film. `lift` raises them above
 * whatever sits along the bottom of the screen, such as the controls; `covered` is how much
 * of the right side a panel takes, which they keep clear of.
 */
struct SubtitleOverlay: View {
    let cues: [SubtitleCue]
    let time: Double
    let style: SubtitleStyle
    let size: SubtitleSize
    var lift: CGFloat = 0
    var covered: CGFloat = 0
    /// A line to show while no other is up, so a new size or style can be seen.
    var sample: String?
    var fit: PictureFit = .fit
    /// The picture's shape, nil when unknown: then the whole screen counts as picture.
    var video: CGSize?

    var body: some View {
        GeometryReader { geo in
            let showing = cues.filter { $0.startTime <= time && time < $0.endTime }
            let base = max(18, min(geo.size.width, geo.size.height * 16 / 9) * 0.032) * size.scale
            let area = clear(fit.pictureArea(screen: geo.size, video: video), of: geo.size)
            let sampled = showing.isEmpty ? sample : nil
            ZStack {
                if let sampled { line(Text(sampled), base: base, placement: nil, area: area, in: geo.size) }
                ForEach(showing) { cue in
                    switch cue.body {
                    case .image(let image):
                        picture(image, in: geo.size)
                    case .text(let text):
                        line(Text(text), base: base, placement: cue.placement, area: area, in: geo.size)
                    case .richText(let runs):
                        line(runs.reduce(Text("")) { $0 + styled($1) }, base: base, placement: cue.placement, area: area, in: geo.size)
                    }
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .allowsHitTesting(false)
        .animation(.easeOut(duration: 0.2), value: lift)
        .animation(.easeOut(duration: 0.2), value: covered)
    }

    /// The part of `area` left of a panel.
    private func clear(_ area: CGRect, of size: CGSize) -> CGRect {
        var area = area
        area.size.width = max(0, min(area.maxX, size.width - covered) - area.minX)
        return area
    }

    private func styled(_ run: SubtitleTextRun) -> Text {
        var t = Text(run.text)
        if run.isItalic { t = t.italic() }
        if run.isUnderlined { t = t.underline() }
        if run.isStruckThrough { t = t.strikethrough() }
        if let c = run.color, !(c.r == 255 && c.g == 255 && c.b == 255) {
            t = t.foregroundColor(Color(red: Double(c.r) / 255, green: Double(c.g) / 255, blue: Double(c.b) / 255))
        }
        return t
    }

    @ViewBuilder
    private func line(_ text: Text, base: CGFloat, placement: SubtitleTextPlacement?, area: CGRect, in size: CGSize) -> some View {
        let top = placement?.alignment.map { $0 >= 7 } ?? false
        let styledText = text
            .font(.system(size: base, weight: style == .shadow ? .bold : .medium))
            .foregroundStyle(.white)
            .multilineTextAlignment(.center)
            .lineSpacing(base * 0.08)
        VStack {
            if !top { Spacer(minLength: 0) }
            Group {
                switch style {
                case .shadow:
                    styledText
                        .shadow(color: .black.opacity(0.85), radius: 2, x: 0, y: 1)
                        .shadow(color: .black.opacity(0.6), radius: 6)
                case .box:
                    styledText
                        .padding(.horizontal, base * 0.35)
                        .padding(.vertical, base * 0.12)
                        .background(Color.black, in: RoundedRectangle(cornerRadius: 3))
                }
            }
            .frame(maxWidth: area.width * 0.86)
            if top { Spacer(minLength: 0) }
        }
        // A margin inside the picture's edge, or above the controls when they reach higher.
        .padding(.bottom, top ? 0 : max(lift, size.height - area.maxY + area.height * 0.06))
        .padding(.top, top ? area.minY + area.height * 0.06 : 0)
        .frame(width: area.width, height: size.height)
        .position(x: area.midX, y: size.height / 2)
    }

    /// A picture subtitle (PGS, VobSub) where the disc put it. Its place is a fraction of the
    /// disc's frame, which is as wide as the video and may be taller, when the video's own bars
    /// were cut off. On the whole picture whatever the fit, so a crop never cuts it.
    private func picture(_ image: SubtitleImage, in size: CGSize) -> some View {
        let canvas = image.canvasSize.width > 0 && image.canvasSize.height > 0 ? image.canvasSize : video ?? size
        let shown = PictureFit.fit.pictureArea(screen: size, video: video ?? canvas)
        let height = shown.width * canvas.height / canvas.width
        let frame = CGRect(x: shown.minX, y: shown.midY - height / 2, width: shown.width, height: height)
        let at = image.position
        var rect = CGRect(x: frame.minX + at.minX * frame.width, y: frame.minY + at.minY * frame.height, width: at.width * frame.width, height: at.height * frame.height)
        if covered > 0, size.width > covered {
            // Drawn smaller beside a panel, with its bottom edge where it was.
            let f = (size.width - covered) / size.width
            rect = CGRect(x: rect.minX * f, y: rect.maxY - rect.height * f, width: rect.width * f, height: rect.height * f)
        }
        // On the screen, and above the controls while they show.
        rect.origin.y = max(0, min(rect.minY, size.height - lift - rect.height))
        return Image(decorative: image.cgImage, scale: 1)
            .resizable()
            .frame(width: rect.width, height: rect.height)
            .position(x: rect.midX, y: rect.midY)
    }
}
