// Ported from android/shared/.../core/PlayerOptions.kt.

import CoreGraphics
import Foundation

/// The two values the player's Sync panel moves, each later (positive) or earlier (negative)
/// than the file says, in its own steps: subtitles by 0.25 s up to 10 s, and audio by 0.05 s up
/// to 2 s, since lip sync needs finer steps and a file is rarely off by more.
public enum SyncKind: Sendable {
    case subtitles, audio

    public var stepMs: Int { self == .subtitles ? 250 : 50 }
    public var maxMs: Int { self == .subtitles ? 10_000 : 2_000 }
}

public enum SyncOffset {
    /// Held this many repeats, a button moves `fastSteps` steps at a time.
    public static let fastAfter = 5
    public static let fastSteps = 4

    /// Steps for one press, or one repeat of a held one (`count` from 0).
    public static func stepsFor(_ count: Int) -> Int { count >= fastAfter ? fastSteps : 1 }

    /// `offsetMs` moved by `steps` of `kind`'s step, kept in range and on its grid.
    public static func step(_ kind: SyncKind, _ offsetMs: Int, _ steps: Int) -> Int {
        let at = Int((Double(offsetMs) / Double(kind.stepMs)).rounded()) + steps
        return min(max(at * kind.stepMs, -kind.maxMs), kind.maxMs)
    }

    /// "+0.50 s", "−1.25 s" (a real minus sign), or "0.00 s".
    public static func label(_ offsetMs: Int) -> String {
        let hundredths = Int((Double(abs(offsetMs)) / 10).rounded())
        let sign = hundredths == 0 ? "" : offsetMs > 0 ? "+" : "\u{2212}"
        return "\(sign)\(hundredths / 100).\(String(format: "%02d", hundredths % 100)) s"
    }

    /// What the offset does, in words: "As in the file", "Shown 0.50 s later", "Heard 0.15 s sooner".
    public static func describe(_ kind: SyncKind, _ offsetMs: Int) -> String {
        let text = label(offsetMs)
        if text == "0.00 s" { return "As in the file" }
        let amount = String(text.dropFirst())
        switch kind {
        case .subtitles: return "Shown \(amount) " + (offsetMs > 0 ? "later" : "earlier")
        case .audio: return "Heard \(amount) " + (offsetMs > 0 ? "later" : "sooner")
        }
    }

    /// "Sync +0.50 s" for the controls while anything is moved, the subtitles' value first; nil when nothing is.
    public static func badge(_ subtitleMs: Int, _ audioMs: Int) -> String? {
        if subtitleMs != 0 { return "Sync \(label(subtitleMs))" }
        if audioMs != 0 { return "Sync \(label(audioMs))" }
        return nil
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

    /// Where the picture sits on a screen of [screen], for placing text subtitles on it rather than
    /// in the black bars. Fill and Zoom cover the whole screen, as does a picture of unknown size.
    public func pictureArea(screen: CGSize, video: CGSize?) -> CGRect {
        let whole = CGRect(origin: .zero, size: screen)
        guard self == .fit, let video, video.width > 0, video.height > 0, screen.width > 0, screen.height > 0 else {
            return whole
        }
        let scale: CGFloat = min(screen.width / video.width, screen.height / video.height)
        let size = CGSize(width: video.width * scale, height: video.height * scale)
        let origin = CGPoint(x: (screen.width - size.width) / 2, y: (screen.height - size.height) / 2)
        return CGRect(origin: origin, size: size)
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
