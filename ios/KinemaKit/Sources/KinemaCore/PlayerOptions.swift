// Ported from android/shared/.../core/PlayerOptions.kt.

import Foundation

/// How much later (positive) or earlier (negative) subtitles show than the file says, in
/// steps of 0.25 s up to 10 s either way. Kept in milliseconds so steps add up exactly.
public enum SubtitleOffset {
    public static let stepMs = 250
    public static let maxMs = 10_000

    /// `offsetMs` moved by `steps` of 0.25 s, kept in range and on the 0.25 s grid.
    public static func step(_ offsetMs: Int, _ steps: Int) -> Int {
        let at = Int((Double(offsetMs) / Double(stepMs)).rounded()) + steps
        return min(max(at * stepMs, -maxMs), maxMs)
    }

    /// "+0.50 s", "−1.25 s" (a real minus sign), or "0.00 s".
    public static func label(_ offsetMs: Int) -> String {
        let hundredths = Int((Double(abs(offsetMs)) / 10).rounded())
        let sign = hundredths == 0 ? "" : offsetMs > 0 ? "+" : "\u{2212}"
        return "\(sign)\(hundredths / 100).\(String(format: "%02d", hundredths % 100)) s"
    }

    /// What the offset does, in words: "As in the file", "0.50 s later", "1.25 s earlier".
    public static func describe(_ offsetMs: Int) -> String {
        let text = label(offsetMs)
        if text == "0.00 s" { return "As in the file" }
        return String(text.dropFirst()) + (offsetMs > 0 ? " later" : " earlier")
    }
}

/// How the picture meets the screen.
public enum PictureFit: String, CaseIterable, Sendable {
    /// The whole picture, with bars where its shape differs from the screen's.
    case fit = "Fit"
    /// Covers the screen, cropping the picture's edges.
    case fill = "Fill"
    /// Fill and then closer, for black bars that are part of the video itself.
    case zoom = "Zoom"

    /// A 2.39:1 film inside a 16:9 frame, enlarged until its own bars leave a 16:9 screen.
    public static let zoomFactor: Double = 1.345

    public var label: String { rawValue }

    public var detail: String {
        switch self {
        case .fit: "The whole picture"
        case .fill: "Fills the screen, crops the edges"
        case .zoom: "Also crops black bars inside the video"
        }
    }

    /// The picture's size on a `screenW` × `screenH` screen for a picture `aspect` wide
    /// (width / height), centred; larger than the screen when cropped.
    public func size(aspect: Double, screenW: Double, screenH: Double) -> (width: Double, height: Double) {
        let wider = aspect > screenW / screenH
        if self == .fit { return wider ? (screenW, screenW / aspect) : (screenH * aspect, screenH) }
        let cover = wider ? (screenH * aspect, screenH) : (screenW, screenW / aspect)
        let z = self == .zoom ? PictureFit.zoomFactor : 1
        return (cover.0 * z, cover.1 * z)
    }
}
