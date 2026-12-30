// Ported from android/shared/src/test/java/com/yeshandev/kinematv/data/UpNextTest.kt.
import Foundation
import KinemaCore
@testable import KinemaServices
import Testing

/** Series left after a finished episode, and the episode Up next goes on with. */
struct UpNextTests {
    private let day = 86_400_000
    /** Noon UTC on 30 December 2026. */
    private let now = Int(ISO8601DateFormatter().date(from: "2026-12-30T12:00:00Z")!.timeIntervalSince1970 * 1000)

    private func p(_ pos: Int, _ dur: Int?, watched: Bool = false, at: Int) -> WatchProgress {
        WatchProgress(positionMs: pos, durationMs: dur, watched: watched, updatedAt: at)
    }

    private func ref(_ id: String) -> TitleRef { TitleRef(id: id, kind: .series, name: "Show \(id)") }

    private func show(_ id: String, _ released: String?...) -> [String: TitleDetail] {
        let episodes = released.enumerated().map { EpisodeInfo(season: 1, episode: $0.offset + 1, title: "Episode \($0.offset + 1)", released: $0.element) }
        return [id: TitleDetail(ref: ref(id), episodes: episodes)]
    }

    /** A show whose first [episodes] episodes were played to the end, the last of them at [at]. */
    private func finished(_ id: String, episodes: Int = 1, at: Int? = nil) -> LibraryData {
        let last = at ?? now - day
        let progress = (1...episodes).map { ("\(id):1:\($0)", p(2_600_000, 2_700_000, watched: true, at: last - (episodes - $0))) }
        return LibraryData(progress: Dictionary(uniqueKeysWithValues: progress), recent: [ref(id)])
    }

    @Test func aSeriesStaysInUpNextWithTheEpisodeAfterAFinishedOne() {
        let d = finished("tt7", episodes: 2)
        #expect(d.finishedSeries().map(\.id) == ["tt7"])
        let noted = d.notingNext(show("tt7", "2020-01-01", "2020-01-08", "2020-01-15"), now: now)
        #expect(noted.continueWatching().map(\.id) == ["tt7"])
        #expect(noted.upNextPoint("tt7")?.episodeLabel == "S1 E3")
        #expect(noted.resumePoint("tt7") == nil)
    }

    @Test func aSeriesLeavesUpNextWithoutANextEpisodeThatIsOut() {
        let d = finished("tt7")
        #expect(d.notingNext(show("tt7", "2020-01-01"), now: now).continueWatching().isEmpty)
        #expect(d.notingNext(show("tt7", "2020-01-01", "2027-01-08"), now: now).continueWatching().isEmpty)
        // One with no date counts as out.
        #expect(d.notingNext(show("tt7", "2020-01-01", nil), now: now).upNextPoint("tt7")?.episodeLabel == "S1 E2")
        // The last one finished: what was noted before goes.
        var last = finished("tt7", episodes: 2)
        last.nextEpisodes = ["tt7": NextEpisode(season: 1, episode: 2)]
        #expect(last.notingNext(show("tt7", "2020-01-01", "2020-01-08"), now: now).nextEpisodes.isEmpty)
    }

    @Test func detailsWithoutEpisodesChangeNothing() {
        var d = finished("tt7")
        d.nextEpisodes = ["tt7": NextEpisode(season: 1, episode: 2)]
        #expect(d.notingNext(show("tt7"), now: now) == d)
    }

    @Test func aSeriesTakenOffUpNextStaysOffUntilPlayedAgain() {
        var off = finished("tt7")
        off.hiddenFromContinue = ["tt7"]
        off.nextEpisodes = ["tt7": NextEpisode(season: 1, episode: 2)]
        #expect(off.continueWatching().isEmpty)
        #expect(off.finishedSeries().isEmpty)
        let again = off.afterPlaying(ref("tt7"), season: 1, episode: 2, positionMs: 2_600_000, durationMs: 2_700_000, watched: true, now: now, next: NextEpisode(season: 1, episode: 3))
        #expect(again.continueWatching().map(\.id) == ["tt7"])
        #expect(again.upNextPoint("tt7")?.episodeLabel == "S1 E3")
    }

    @Test func episodesOnlyMarkedWatchedPutNoSeriesInUpNext() {
        let d = LibraryData(progress: ["tt7:1:1": p(0, nil, watched: true, at: now)], recent: [ref("tt7")])
        #expect(d.finishedSeries().isEmpty)
        #expect(d.notingNext(show("tt7", "2020-01-01", "2020-01-08"), now: now).continueWatching().isEmpty)
    }

    @Test func aFinishedFilmIsNotInUpNext() {
        let d = LibraryData(progress: ["tt7": p(5_900_000, 6_000_000, watched: true, at: now)], recent: [ref("tt7")])
        #expect(d.finishedSeries().isEmpty)
        #expect(d.continueWatching().isEmpty)
    }

    @Test func aNewEpisodeOfAWatchlistShowIsLeftToNewEpisodes() {
        func saved(_ d: LibraryData) -> LibraryData {
            var d = d
            d.titles = [SavedTitle(title: ref("tt7"), addedAt: 1)]
            return d
        }
        let details = show("tt7", "2020-01-01", "2026-12-28")
        // Out since the show was last watched, and in the last two weeks.
        #expect(saved(finished("tt7", at: now - 5 * day)).notingNext(details, now: now).continueWatching().isEmpty)
        // Already out when it was last watched.
        #expect(saved(finished("tt7")).notingNext(details, now: now).continueWatching().map(\.id) == ["tt7"])
        // Not on the watchlist, so not in New episodes either.
        #expect(finished("tt7", at: now - 5 * day).notingNext(details, now: now).continueWatching().map(\.id) == ["tt7"])
    }

    @Test func aPausedEpisodeComesBeforeTheNextOne() {
        var d = finished("tt7")
        d.nextEpisodes = ["tt7": NextEpisode(season: 1, episode: 2)]
        let paused = d.afterPlaying(ref("tt7"), season: 1, episode: 2, positionMs: 600_000, durationMs: 2_700_000, watched: false, now: now)
        #expect(paused.upNextPoint("tt7")?.episodeLabel == "S1 E2")
        #expect(paused.upNextPoint("tt7")?.positionMs == 600_000)
        #expect(paused.nextEpisode("tt7") == nil)
        #expect(paused.finishedSeries().isEmpty)
        #expect(paused.continueWatching().map(\.id) == ["tt7"])
    }

    @Test func finishingAnEpisodeMovesOnToTheOneAfterIt() {
        let start = LibraryData(recent: [ref("tt7")])
        let one = start.afterPlaying(ref("tt7"), season: 1, episode: 1, positionMs: 2_600_000, durationMs: 2_700_000, watched: true, now: now, next: NextEpisode(season: 1, episode: 2))
        #expect(one.nextEpisode("tt7") == NextEpisode(season: 1, episode: 2))
        // The last one there is.
        let two = one.afterPlaying(ref("tt7"), season: 1, episode: 2, positionMs: 2_600_000, durationMs: 2_700_000, watched: true, now: now + 1)
        #expect(two.upNextPoint("tt7") == nil)
        #expect(two.continueWatching().isEmpty)
    }

    @Test func upNextMixesPausedAndFinishedByWhenTheyWerePlayed() {
        var d = finished("tt7")
        d.progress["tt8"] = p(600_000, 6_000_000, at: now - 2 * day)
        d.recent.append(ref("tt8"))
        d.nextEpisodes = ["tt7": NextEpisode(season: 1, episode: 2)]
        #expect(d.continueWatching().map(\.id) == ["tt7", "tt8"])
    }

    @Test func theNextEpisodesAreSavedAndMayBeMissing() throws {
        var d = finished("tt7")
        d.nextEpisodes = ["tt7": NextEpisode(season: 1, episode: 2)]
        #expect(try JSONDecoder().decode(LibraryData.self, from: JSONEncoder().encode(d)) == d)
        #expect(try JSONDecoder().decode(LibraryData.self, from: Data("{}".utf8)).nextEpisodes.isEmpty)
    }
}
