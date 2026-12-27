import SwiftUI

// What the shared screens need from the system under one name on iOS and the Mac.

#if canImport(UIKit)
import UIKit

typealias PlatformImage = UIImage

extension Image {
    init(platformImage: PlatformImage) { self.init(uiImage: platformImage) }
}

extension PlatformImage {
    /// About how much memory the decoded picture takes.
    var decodedBytes: Int { Int(size.width * size.height * scale * scale * 4) }
}
#else
import AppKit

typealias PlatformImage = NSImage

extension Image {
    init(platformImage: PlatformImage) { self.init(nsImage: platformImage) }
}

extension PlatformImage {
    /// One point a pixel, as a UIImage made from a CGImage has.
    convenience init(cgImage: CGImage) {
        self.init(cgImage: cgImage, size: NSSize(width: cgImage.width, height: cgImage.height))
    }

    /// About how much memory the decoded picture takes.
    var decodedBytes: Int { Int(size.width * size.height * 4) }
}
#endif

extension View {
    /// The size of a sheet on the Mac, where one shrinks to fit what is in it. iOS sizes its own.
    @ViewBuilder func macSheet(width: CGFloat, height: CGFloat) -> some View {
        #if os(macOS)
        frame(width: width, height: height)
        #else
        self
        #endif
    }
}

/// A row that scrolls sideways. A mouse has no sideways swipe, so on the Mac the row
/// gets an arrow at each end it can still move to, shown while the pointer is over it.
struct RowScroll<Content: View>: View {
    @ViewBuilder let content: () -> Content

    #if os(macOS)
    @State private var position = ScrollPosition(edge: .leading)
    @State private var place = Place()
    @State private var hovering = false

    private struct Place: Equatable {
        var x: CGFloat = 0, width: CGFloat = 0, content: CGFloat = 0
        var before: Bool { x > 4 }
        var after: Bool { x + width < content - 4 }
    }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false, content: content)
            .scrollPosition($position)
            .onScrollGeometryChange(for: Place.self) { geo in
                Place(x: geo.contentOffset.x.rounded(), width: geo.containerSize.width, content: geo.contentSize.width)
            } action: { _, now in place = now }
            .overlay(alignment: .leading) { if hovering, place.before { arrow("chevron.left", "Scroll back", by: -0.8) } }
            .overlay(alignment: .trailing) { if hovering, place.after { arrow("chevron.right", "Scroll on", by: 0.8) } }
            .onHover { hovering = $0 }
            .animation(.easeOut(duration: 0.15), value: hovering)
    }

    private func arrow(_ symbol: String, _ label: String, by pages: CGFloat) -> some View {
        Button {
            let x = min(max(0, place.x + place.width * pages), max(0, place.content - place.width))
            withAnimation(.easeInOut(duration: 0.35)) { position.scrollTo(x: x) }
        } label: {
            Image(systemName: symbol)
                .font(.system(size: 14, weight: .bold))
                .foregroundStyle(Palette.text)
                .frame(width: 34, height: 34)
                .background(Palette.surfaceHigh, in: Circle())
                .overlay(Circle().stroke(Palette.outline))
                .shadow(color: .black.opacity(0.5), radius: 6, y: 2)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 6)
        .accessibilityLabel(label)
        .transition(.opacity)
    }
    #else
    var body: some View {
        ScrollView(.horizontal, showsIndicators: false, content: content)
    }
    #endif
}
