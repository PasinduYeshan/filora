// Ported from android/shared/.../core/SubtitleSplit.kt.

/// Up to this many subtitle tracks are listed together, whatever their languages.
private let listedTogether = 4

/// Indices into a video's subtitle tracks: those to list `first`, and the `others`.
public struct SubtitleSplit: Sendable, Equatable {
    public let first: [Int]
    public let others: [Int]
}

/**
 * Which of a video's subtitle [tracks] a panel lists at once and which go under "More
 * languages". Files the viewer added come first, then the tracks in their languages ([wanted],
 * ISO 639-1, most wanted first), each group in the file's order. With only a few tracks, or
 * none in those languages, there is nothing to set apart: all are listed, in that same order.
 */
public func splitSubtitles(_ tracks: [Track], _ wanted: [String]) -> SubtitleSplit {
    func rank(_ track: Track) -> Int? {
        if track.external { return -1 }
        return track.lang.flatMap(normalizeLanguageCode).flatMap { wanted.firstIndex(of: $0) }
    }
    let ranks = tracks.map(rank)
    // By place too, since Swift's sort may reorder equals.
    let first = tracks.indices.filter { ranks[$0] != nil }.sorted { (ranks[$0]!, $0) < (ranks[$1]!, $1) }
    let others = tracks.indices.filter { ranks[$0] == nil }
    return first.isEmpty || tracks.count <= listedTogether ? SubtitleSplit(first: first + others, others: []) : SubtitleSplit(first: first, others: others)
}
