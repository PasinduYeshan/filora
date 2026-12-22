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
 * watchlist, the top trending movie and show not in the library, the second Up next title, then
 * more trending titles until there are five. Six at most.
 */
func spotlightPicks(continuing: [TitleRef], fresh: [TitleRef], movies: [TitleRef], shows: [TitleRef], inLibrary: Set<String>) -> [SpotlightPick] {
    let movies = movies.filter { !inLibrary.contains($0.id) }
    let shows = shows.filter { !inLibrary.contains($0.id) }
    var picks: [SpotlightPick] = []
    if let t = continuing.first { picks.append(SpotlightPick(title: t, reason: .continuing)) }
    if let t = fresh.first { picks.append(SpotlightPick(title: t, reason: .newEpisode)) }
    if let t = movies.first { picks.append(SpotlightPick(title: t, reason: .trending)) }
    if let t = shows.first { picks.append(SpotlightPick(title: t, reason: .trending)) }
    if continuing.count > 1 { picks.append(SpotlightPick(title: continuing[1], reason: .continuing)) }
    var i = 1
    while picks.count < spotlightMin, i < movies.count || i < shows.count {
        if i < movies.count { picks.append(SpotlightPick(title: movies[i], reason: .trending)) }
        if picks.count < spotlightMin, i < shows.count { picks.append(SpotlightPick(title: shows[i], reason: .trending)) }
        i += 1
    }
    var seen = Set<String>()
    return Array(picks.filter { seen.insert($0.id).inserted }.prefix(spotlightMax))
}

private let spotlightMin = 5
private let spotlightMax = 6

/// One title at a time with its backdrop, what it is and a way to play it. Swipe for the next.
struct Spotlight: View {
    let picks: [SpotlightPick]
    let details: [String: TitleDetail]

    @State private var index = 0
    @Environment(\.horizontalSizeClass) private var sizeClass

    var body: some View {
        VStack(spacing: 12) {
            TabView(selection: $index) {
                ForEach(Array(picks.enumerated()), id: \.element.id) { i, pick in
                    SpotlightPage(pick: pick, detail: details[pick.id]).tag(i)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .frame(height: sizeClass == .compact ? 380 : 430)
            if picks.count > 1 {
                HStack(spacing: 6) {
                    ForEach(picks.indices, id: \.self) { i in
                        Button { withAnimation { index = i } } label: {
                            Capsule()
                                .fill(i == index ? Palette.text : Palette.muted.opacity(0.5))
                                .frame(width: i == index ? 20 : 7, height: 7)
                                .padding(.vertical, 8)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Spotlight \(i + 1) of \(picks.count)")
                    }
                }
            }
        }
        .onChange(of: picks.map(\.id)) { _, ids in if index >= ids.count { index = 0 } }
    }
}

private struct SpotlightPage: View {
    let pick: SpotlightPick
    let detail: TitleDetail?

    @Environment(AppModel.self) private var app

    var body: some View {
        let title = pick.title
        let library = app.library.state
        let resume = library.resumePoint(title.id)
        ZStack(alignment: .bottomLeading) {
            Palette.background
            if let backdrop = detail?.background, let url = URL(string: backdrop) {
                RemoteImage(url: url, points: 1400)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .clipped()
                LinearGradient(stops: [.init(color: Palette.background, location: 0), .init(color: Palette.background.opacity(0.65), location: 0.45), .init(color: .clear, location: 0.85)], startPoint: .leading, endPoint: .trailing)
                LinearGradient(stops: [.init(color: .clear, location: 0.45), .init(color: Palette.background, location: 1)], startPoint: .top, endPoint: .bottom)
            }
            VStack(alignment: .leading, spacing: 8) {
                Text(pick.reason.label.uppercased())
                    .font(.caption.weight(.bold)).tracking(1.2)
                    .foregroundStyle(Palette.accentHigh)
                Text(title.name)
                    .font(.largeTitle.weight(.bold))
                    .foregroundStyle(Palette.text)
                    .lineLimit(2)
                let facts = [title.year, detail.flatMap { $0.genres.prefix(2).joined(separator: ", ").nonEmpty }, detail?.rating ?? title.score?.label].compactMap { $0 }
                if !facts.isEmpty {
                    Text(facts.joined(separator: "  ·  ")).font(.subheadline).foregroundStyle(Palette.muted)
                }
                if pick.reason == .continuing, let resume {
                    let name = episodeName(detail, resume.season, resume.episode)
                    let line = [resume.episodeLabel, name].compactMap { $0 }.joined(separator: " · ")
                    Text(line.isEmpty ? (detail?.description ?? "") : line)
                        .font(.subheadline)
                        .foregroundStyle(line.isEmpty ? Palette.muted : Palette.text)
                        .lineLimit(1)
                    HStack(spacing: 10) {
                        ProgressBar(fraction: resume.fraction ?? 0).frame(width: 160)
                        if let left = resume.leftMs { Text(timeLeft(left)).font(.caption).foregroundStyle(Palette.muted) }
                    }
                } else {
                    let line = pick.reason == .newEpisode ? nextLine(title, detail, library) : nil
                    Text(line ?? detail?.description ?? "")
                        .font(.subheadline)
                        .foregroundStyle(line != nil ? Palette.text : Palette.muted)
                        .lineLimit(2)
                }
                buttons(title, resume: resume, library: library)
                    .padding(.top, 6)
            }
            .frame(maxWidth: 560, alignment: .leading)
            .padding(.horizontal, Spacing.page)
            .padding(.bottom, 20)
        }
    }

    @ViewBuilder
    private func buttons(_ title: TitleRef, resume: TitleProgress?, library: LibraryData) -> some View {
        HStack(spacing: Spacing.buttons) {
            switch pick.reason {
            case .continuing, .newEpisode:
                let label = pick.reason == .newEpisode ? "Play" : resume?.episodeLabel.map { "Resume \($0)" } ?? "Resume"
                Button { app.open(.resume(title)) } label: {
                    Label(label, systemImage: "play.fill").fontWeight(.semibold).padding(.horizontal, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(Palette.accent)
                Button(title.kind == .series ? "Episodes" : "Details") { app.openTitle(title) }
                    .buttonStyle(.bordered)
                    .tint(Palette.text)
            case .trending:
                Button { app.openTitle(title) } label: { Text("Details").fontWeight(.semibold).padding(.horizontal, 6) }
                    .buttonStyle(.borderedProminent)
                    .tint(Palette.accent)
                let saved = library.titles.contains { $0.title.id == title.id }
                Button { app.library.toggle(title) } label: {
                    Label(saved ? "In watchlist" : "Watchlist", systemImage: saved ? "checkmark" : "plus")
                }
                .buttonStyle(.bordered)
                .tint(Palette.text)
            }
        }
        .controlSize(.large)
    }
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

/// Continue watching as 16:9 cards. A card opens the Resume screen.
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
            ScrollView(.horizontal, showsIndicators: false) {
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
            ScrollView(.horizontal, showsIndicators: false) {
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
