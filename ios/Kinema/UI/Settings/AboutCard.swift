// Settings › About, from android/.../ui/AboutGroup.kt at 5570daf. Links in place of the TV's QR code.
import SwiftUI

private let SITE = URL(string: "https://kinematv.yeshandev.com")!
private let SOURCE = URL(string: "https://github.com/PasinduYeshan/kinema-tv")!

/// The app and its version, who made it, credits, and where to find help.
struct AboutCard: View {
    var body: some View {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "–"
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 16) {
                Text("K")
                    .font(.system(size: 30, weight: .heavy))
                    .foregroundStyle(Palette.onAccent)
                    .frame(width: 56, height: 56)
                    .background(Palette.accent, in: RoundedRectangle(cornerRadius: 14))
                VStack(alignment: .leading, spacing: 6) {
                    Text("Kinema for iPad").font(.title3.weight(.semibold)).foregroundStyle(Palette.text)
                    HStack(spacing: 8) {
                        Text("Version \(version)")
                            .font(.caption.weight(.medium))
                            .padding(.horizontal, 10).padding(.vertical, 3)
                            .background(Palette.surfaceHigh, in: Capsule())
                        Text("Free and open source · Apache 2.0").font(.footnote).foregroundStyle(Palette.muted)
                    }
                }
            }
            LabeledContent("Made by", value: "Pasindu Yeshan")
            Link(destination: SOURCE) { LabeledContent("Source code", value: "PasinduYeshan/kinema-tv") }
            Link(destination: SITE) { LabeledContent("Help and updates", value: "kinematv.yeshandev.com") }
            VStack(alignment: .leading, spacing: 4) {
                Text("CREDITS").font(.caption2.weight(.semibold)).foregroundStyle(Palette.muted)
                Text("Inspired by Kinema by ThilinaTLM · Catalog from Cinemeta and TMDB · Subtitles from OpenSubtitles.com · Skip times from IntroDB · Player by AetherEngine")
                    .font(.footnote).foregroundStyle(Palette.muted)
                Text("This product uses the TMDB API but is not endorsed or certified by TMDB.")
                    .font(.caption).foregroundStyle(Palette.muted)
            }
        }
        .padding(.vertical, 6)
    }
}
