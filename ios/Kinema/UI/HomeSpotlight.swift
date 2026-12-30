import KinemaCore
import KinemaServices
import SwiftUI

// The top of Home and its new rows. Ported from android/.../ui/HomeSpotlight.kt.

/// Why a title is in the Spotlight, which decides its buttons.
enum SpotlightReason {
    case continuing, newEpisode, trending

    var label: String {
        switch self {
        case .continuing: "Pick up where you left off"
        case .newEpisode: "New episode"
        case .trending: "Trending this week"
        }
    }
}

struct SpotlightPick: Identifiable, Equatable {
    let title: TitleRef
    let reason: SpotlightReason
    var id: String { title.id }
}

/**
 * The Spotlight's picks, movies before shows: the last title watched, a new episode from the
 * watchlist, the top trending movie and show, the second Up next title, then
 * trending movies and shows in turn. Ten at most.
 */
func spotlightPicks(continuing: [TitleRef], fresh: [TitleRef], movies: [TitleRef], shows: [TitleRef]) -> [SpotlightPick] {
    var picks: [SpotlightPick] = []
    if let t = continuing.first { picks.append(SpotlightPick(title: t, reason: .continuing)) }
    if let t = fresh.first { picks.append(SpotlightPick(title: t, reason: .newEpisode)) }
    if let t = movies.first { picks.append(SpotlightPick(title: t, reason: .trending)) }
    if let t = shows.first { picks.append(SpotlightPick(title: t, reason: .trending)) }
    if continuing.count > 1 { picks.append(SpotlightPick(title: continuing[1], reason: .continuing)) }
    var i = 1
    while picks.count < spotlightMax, i < movies.count || i < shows.count {
        if i < movies.count { picks.append(SpotlightPick(title: movies[i], reason: .trending)) }
        if picks.count < spotlightMax, i < shows.count { picks.append(SpotlightPick(title: shows[i], reason: .trending)) }
        i += 1
    }
    var seen = Set<String>()
    return Array(picks.filter { seen.insert($0.id).inserted }.prefix(spotlightMax))
}

private let spotlightMax = 10
/// How long a pick stays before the next one shows, unless you swipe first.
private let spotlightAdvance: Duration = .seconds(8)

/// The top of Home, edge to edge under the tab bar: one title at a time with its backdrop and logo. Swipe for the next; it also moves on by itself.
struct Spotlight: View {
    let picks: [SpotlightPick]
    let details: [String: TitleDetail]
    /// The + button: a title added or taken off the watchlist here.
    let onToggle: (TitleRef) -> Void

    @State private var index = 0
    @State private var width: CGFloat = 0
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.pageShown) private var pageShown

    var body: some View {
        ZStack(alignment: .bottom) {
            pages
            if picks.count > 1 {
                HStack(spacing: 2) {
                    ForEach(picks.indices, id: \.self) { i in
                        Button { withAnimation { index = i } } label: {
                            Capsule()
                                .fill(i == index ? Palette.text : Palette.text.opacity(0.4))
                                .frame(width: i == index ? 18 : 6, height: 6)
                                .padding(.vertical, 8).padding(.horizontal, 3)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Spotlight \(i + 1) of \(picks.count)")
                    }
                }
                .padding(.horizontal, 8)
                .background(Palette.background.opacity(0.45), in: Capsule())
                .padding(.bottom, 10)
            }
        }
        // Upright, the width sets the height, so the wide backdrop keeps most of its picture.
        .containerRelativeFrame(.vertical) { height, _ in
            let most = height * (sizeClass == .compact ? 0.72 : 0.78)
            return width > 0 ? min(most, width * (sizeClass == .compact ? 1.25 : 0.8)) : most
        }
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        .onChange(of: picks.map(\.id)) { _, ids in if index >= ids.count { index = 0 } }
        // The next pick after a while; swiping starts the wait again. Not with Reduce Motion on, or out of sight.
        .task(id: "\(index)|\(picks.count)|\(reduceMotion)|\(pageShown)") {
            guard picks.count > 1, !reduceMotion, pageShown else { return }
            try? await Task.sleep(for: spotlightAdvance)
            guard !Task.isCancelled else { return }
            withAnimation(.easeInOut(duration: 0.5)) { index = (index + 1) % picks.count }
        }
    }

    #if os(macOS)
    /// One pick at a time, fading to the next: there is no page swipe with a mouse, so the dots pick.
    @ViewBuilder private var pages: some View {
        let shown = min(index, picks.count - 1)
        if picks.indices.contains(shown) {
            SpotlightPage(pick: picks[shown], detail: details[picks[shown].id], onToggle: onToggle)
                .id(picks[shown].id)
                .transition(.opacity)
        }
    }
    #else
    private var pages: some View {
        TabView(selection: $index) {
            ForEach(Array(picks.enumerated()), id: \.element.id) { i, pick in
                SpotlightPage(pick: pick, detail: details[pick.id], onToggle: onToggle).tag(i)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .never))
    }
    #endif
}

private struct SpotlightPage: View {
    let pick: SpotlightPick
    let detail: TitleDetail?
    let onToggle: (TitleRef) -> Void

    @Environment(AppModel.self) private var app

    var body: some View {
        let title = pick.title
        let library = app.library.state
        // Paused partway; nil for one left after a finished episode, which goes on with the next.
        let resume = pick.reason == .continuing ? library.resumePoint(title.id) : nil
        ZStack(alignment: .bottomLeading) {
            backdrop
            VStack(alignment: .leading, spacing: 10) {
                Text(pick.reason.label.uppercased())
                    .font(.caption.weight(.bold)).tracking(1.2)
                    .foregroundStyle(Palette.accentHigh)
                TitleLogo(title: title, logo: detail?.logo)
                let facts = [title.kind == .series ? "Show" : "Movie", title.year, detail.flatMap { $0.genres.prefix(2).joined(separator: ", ").nonEmpty }, detail?.rating ?? title.score?.label].compactMap { $0 }
                Text(facts.joined(separator: "  ·  ")).font(.subheadline).foregroundStyle(Palette.text)
                if let resume {
                    let name = episodeName(detail, resume.season, resume.episode)
                    let line = [resume.episodeLabel, name].compactMap { $0 }.joined(separator: " · ")
                    if let text = line.nonEmpty ?? detail?.description {
                        Text(text).font(.subheadline).foregroundStyle(Palette.text).lineLimit(1)
                    }
                    HStack(spacing: 10) {
                        ProgressBar(fraction: resume.fraction ?? 0).frame(width: 160)
                        if let left = resume.leftMs { Text(timeLeft(left)).font(.caption).foregroundStyle(Palette.muted) }
                    }
                } else {
                    let line = pick.reason != .trending ? nextLine(title, detail, library) : nil
                    if let text = line ?? detail?.description {
                        Text(text)
                            .font(.subheadline)
                            .foregroundStyle(line != nil ? Palette.text : Palette.text.opacity(0.82))
                            .lineLimit(2)
                    }
                }
                buttons(title, resume: resume, library: library)
                    .padding(.top, 6)
            }
            .frame(maxWidth: 520, alignment: .leading)
            .padding(.horizontal, Device.isPhone ? Spacing.page : Spacing.page + 12)
            .padding(.bottom, 44)
        }
    }

    /// The backdrop across the top, at most 4:3 so its sides are kept, fading into the page below.
    private var backdrop: some View {
        GeometryReader { geo in
            let height = min(geo.size.height, geo.size.width * 0.75)
            ZStack(alignment: .top) {
                Palette.background
                if let backdrop = detail?.background, let url = URL(string: backdrop) {
                    RemoteImage(url: url, points: 1600)
                        .frame(width: geo.size.width, height: height)
                        .clipped()
                }
                LinearGradient(stops: [.init(color: Palette.background.opacity(0.5), location: 0), .init(color: .clear, location: 0.18), .init(color: .clear, location: 0.55), .init(color: Palette.background, location: 1)], startPoint: .top, endPoint: .bottom)
                    .frame(height: height)
                LinearGradient(stops: [.init(color: Palette.background.opacity(0.9), location: 0), .init(color: Palette.background.opacity(0.55), location: 0.38), .init(color: .clear, location: 0.7)], startPoint: .leading, endPoint: .trailing)
            }
        }
    }

    @ViewBuilder
    private func buttons(_ title: TitleRef, resume: TitleProgress?, library: LibraryData) -> some View {
        let start = resume == nil ? startOf(detail, library) : nil
        let label: String = if let resume {
            resume.episodeLabel.map { "Resume \($0)" } ?? "Resume"
        } else if pick.reason != .trending {
            nextLabel(detail, library).map { "Play \($0)" } ?? "Play"
        } else {
            start.flatMap { s in s.season.map { "Play \(episodeLabel($0, s.episode ?? 1) ?? "")" } } ?? "Play"
        }
        HStack(spacing: Spacing.buttons) {
            // Play: carry on for something started, else straight to the sources of the film or the next episode.
            Button {
                if resume != nil { app.open(.resume(title)) }
                else if let start { app.open(.sources(start)) }
                else if pick.reason == .continuing { app.open(.resume(title)) }
                else { app.openTitle(title) }
            } label: {
                Label(label, systemImage: "play.fill")
                    .font(.headline.bold())
                    .lineLimit(1)
                    .foregroundStyle(Palette.onFocus)
                    .padding(.horizontal, Device.isPhone ? 20 : 26).frame(height: 50)
                    .background(Palette.text, in: Capsule())
            }
            .buttonStyle(PressStyle())
            // Saved under the ID its details give, as the title's page saves it.
            let entry = library.titles.contains { $0.title.id == title.id } ? title : app.catalog.resolved(title)
            let saved = library.titles.contains { $0.title.id == entry.id }
            RoundButton(systemImage: saved ? "checkmark" : "plus", label: saved ? "In watchlist" : "Add to watchlist") { onToggle(entry) }
            RoundButton(systemImage: "info", label: title.kind == .series ? "Episodes and details" : "Details") { app.openTitle(title) }
        }
    }
}

/// The title as its logo, else its name in large type when there is none or it fails to load.
private struct TitleLogo: View {
    let title: TitleRef
    let logo: String?

    @Environment(\.displayScale) private var scale
    @State private var image: PlatformImage?
    @State private var failed = false

    var body: some View {
        Group {
            if let image {
                Image(platformImage: image)
                    .resizable()
                    .aspectRatio(contentMode: .fit)
                    .frame(maxWidth: 380, maxHeight: 110, alignment: .bottomLeading)
                    .accessibilityLabel(title.name)
            } else if logo == nil || failed {
                Text(title.name)
                    .font(.system(size: Device.isPhone ? 34 : 44, weight: .bold))
                    .foregroundStyle(Palette.text)
                    .lineLimit(2)
                    .minimumScaleFactor(0.7)
            } else {
                Color.clear.frame(height: 110)
            }
        }
        .task(id: logo) {
            image = nil
            failed = false
            guard let logo, let url = URL(string: logo) else { return }
            let loaded = await ImagePipeline.shared.image(url, pixels: 380 * scale)
            guard !Task.isCancelled else { return }
            if let loaded { image = loaded } else { failed = true }
        }
    }
}

/// A round icon button over the backdrop: dark glass with a white mark.
private struct RoundButton: View {
    let systemImage: String
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 19, weight: .semibold))
                .foregroundStyle(Palette.text)
                .frame(width: 50, height: 50)
                .background(.ultraThinMaterial, in: Circle())
                .environment(\.colorScheme, .dark)
        }
        .buttonStyle(PressStyle())
        .accessibilityLabel(label)
    }
}

/// Where Play starts a title not begun: the film, or the episode to watch next. Nil until it can be played by IMDb ID.
private func startOf(_ detail: TitleDetail?, _ library: LibraryData) -> PlayTarget? {
    guard let detail, detail.ref.imdbId != nil else { return nil }
    if detail.ref.kind == .movie { return PlayTarget(title: detail.ref) }
    guard let next = continuePoint(detail, library) else { return nil }
    return PlayTarget(title: detail.ref, season: next.season, episode: next.episode)
}

/// "S2 E7" for a show's next episode.
private func nextLabel(_ detail: TitleDetail?, _ library: LibraryData) -> String? {
    guard let detail, let at = continuePoint(detail, library) else { return nil }
    return episodeLabel(at.season, at.episode)
}

private struct ProgressBar: View {
    let fraction: Double

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule().fill(Palette.outline)
                Capsule().fill(Palette.accent).frame(width: geo.size.width * min(max(fraction, 0), 1))
            }
        }
        .frame(height: 5)
    }
}

private func episodeName(_ detail: TitleDetail?, _ season: Int?, _ episode: Int?) -> String? {
    guard let season, let episode else { return nil }
    return detail?.episodes.first { $0.season == season && $0.episode == episode }?.title
}

/// "S2 E7 · Episode name" for the next episode of a show, or nil when it isn't known yet.
private func nextLine(_ title: TitleRef, _ detail: TitleDetail?, _ library: LibraryData) -> String? {
    guard title.kind == .series, let detail, let at = continuePoint(detail, library) else { return nil }
    return [episodeLabel(at.season, at.episode), episodeName(detail, at.season, at.episode)].compactMap { $0 }.joined(separator: " · ")
}

/// Where a title in Up next stands, for its wide card: the episode, its name and the time left, else the next episode.
func upNextInfo(_ library: LibraryData, _ title: TitleRef, _ detail: TitleDetail?) -> PosterInfo {
    if let r = library.resumePoint(title.id) {
        let caption = [r.episodeLabel, episodeName(detail, r.season, r.episode), r.leftMs.map(timeLeft)].compactMap { $0 }.joined(separator: " · ")
        return PosterInfo(progress: r.fraction, caption: caption.isEmpty ? nil : caption)
    }
    return PosterInfo(caption: nextLine(title, detail, library).map { "Next: \($0)" })
}

/// The still for a title's wide card: the episode it is at, else its backdrop. Nil draws the poster.
func upNextStill(_ library: LibraryData, _ title: TitleRef, _ detail: TitleDetail?) -> String? {
    guard let detail else { return nil }
    var at: (Int, Int)?
    if let r = library.resumePoint(title.id), let s = r.season, let e = r.episode {
        at = (s, e)
    } else if let p = continuePoint(detail, library) {
        at = (p.season, p.episode)
    }
    let still = at.flatMap { a in detail.episodes.first { $0.season == a.0 && $0.episode == a.1 }?.thumbnail }
    return still ?? detail.background
}

/// Up next as 16:9 cards. A card opens the Resume screen.
struct UpNextShelf: View {
    let items: [TitleRef]
    let details: [String: TitleDetail]
    let onRemove: (TitleRef) -> Void

    @Environment(AppModel.self) private var app
    @Environment(\.horizontalSizeClass) private var sizeClass

    var body: some View {
        let library = app.library.state
        let width: CGFloat = sizeClass == .compact ? 220 : 280
        VStack(alignment: .leading, spacing: 10) {
            Text("Up next").font(.title3.weight(.semibold)).foregroundStyle(Palette.text)
                .padding(.horizontal, Spacing.page)
            RowScroll {
                LazyHStack(alignment: .top, spacing: Spacing.cards) {
                    ForEach(items, id: \.id) { item in
                        Button { app.open(.resume(item)) } label: {
                            WideCard(title: item, image: upNextStill(library, item, details[item.id]), info: upNextInfo(library, item, details[item.id]), width: width)
                        }
                        .buttonStyle(PressStyle())
                        .contextMenu {
                            Button(role: .destructive) { onRemove(item) } label: { Label("Remove from Up next", systemImage: "xmark.circle") }
                            Button { app.openTitle(item) } label: { Label("Episodes and more", systemImage: "info.circle") }
                        }
                    }
                }
                .padding(.horizontal, Spacing.page)
            }
            .scrollClipDisabled()
        }
    }
}

/// A 16:9 card: the still, a progress bar, the name and where it stands.
struct WideCard: View {
    let title: TitleRef
    let image: String?
    var info = PosterInfo()
    var width: CGFloat = 280

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack(alignment: .bottomLeading) {
                Palette.surfaceHigh
                Text(title.name)
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(Palette.muted)
                    .lineLimit(2)
                    .padding(8)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                if let model = image ?? title.poster, let url = URL(string: model) {
                    RemoteImage(url: url, points: width)
                        .frame(width: width, height: width * 9 / 16)
                        .clipped()
                }
                if let progress = info.progress, progress > 0 {
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Palette.background.opacity(0.75)
                            Palette.accent.frame(width: geo.size.width * min(max(progress, 0), 1))
                        }
                    }
                    .frame(height: 5)
                }
            }
            .frame(width: width, height: width * 9 / 16)
            .clipShape(RoundedRectangle(cornerRadius: 10))
            .contentShape(RoundedRectangle(cornerRadius: 10))
            Text(title.name).font(.subheadline).foregroundStyle(Palette.text).lineLimit(1)
            if let caption = info.caption {
                Text(caption).font(.caption).foregroundStyle(Palette.muted).lineLimit(1)
            }
        }
        .frame(width: width, alignment: .leading)
    }
}

/// A Top 10 row: each poster with its place beside it in large type.
struct RankedShelf: View {
    let title: String
    let items: [TitleRef]

    @Environment(AppModel.self) private var app
    @Environment(\.horizontalSizeClass) private var sizeClass

    var body: some View {
        let library = app.library.state
        let width = PosterSize.width(sizeClass)
        VStack(alignment: .leading, spacing: 10) {
            Text(title).font(.title3.weight(.semibold)).foregroundStyle(Palette.text)
                .padding(.horizontal, Spacing.page)
            RowScroll {
                LazyHStack(alignment: .top, spacing: Spacing.cards) {
                    ForEach(Array(items.prefix(10).enumerated()), id: \.element.id) { i, item in
                        HStack(alignment: .top, spacing: -16) {
                            Text("\(i + 1)")
                                .font(.system(size: width * 0.72, weight: .heavy, design: .rounded))
                                .foregroundStyle(Palette.muted.opacity(0.45))
                                .frame(height: width * 1.5, alignment: .bottom)
                                .offset(y: width * 0.1)
                                .accessibilityHidden(true)
                            PosterButton(title: item, info: resumeInfo(library, item), width: width, open: app.openTitle) { WatchlistMenu(title: item) }
                        }
                    }
                }
                .padding(.horizontal, Spacing.page)
            }
            .scrollClipDisabled()
        }
    }
}

private extension String {
    var nonEmpty: String? { isEmpty ? nil : self }
}
