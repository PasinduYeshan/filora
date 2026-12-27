// The same cases as android/shared/.../data/BackupTest.kt, on the same backup.json.
import Foundation
import KinemaCore
@testable import KinemaServices
import Testing

private let file: Data = {
    var root = URL(fileURLWithPath: #filePath)
    for _ in 0..<5 { root.deleteLastPathComponent() }
    return try! Data(contentsOf: root.appendingPathComponent("android/shared/src/test/resources/backup.json"))
}()

@Suite struct BackupTests {
    let now = 1_000
    let film = TitleRef(id: "tt0000001", kind: .movie, name: "Film One")
    let other = TitleRef(id: "tt0000005", kind: .movie, name: "Film Five")

    private func refused(_ text: String) -> String {
        do {
            _ = try Backup(reading: Data(text.utf8))
            return "read"
        } catch {
            return error.localizedDescription
        }
    }

    @Test func anEmptyLibraryTakesAllOfIt() throws {
        let d = LibraryData(historyStarted: true).restoring(try Backup(reading: file).library, now: now)
        #expect(d.titles.map(\.title.id) == ["tt0000002", "tt0000001"])
        #expect(d.progress.count == 4)
        #expect(d.entry("tt0000001") == WatchProgress(positionMs: 700_000, durationMs: 6_000_000, updatedAt: 300))
        #expect(d.entry("tt0000002", season: 1, episode: 1)?.watched == true)
        // A time ahead of the clock becomes now.
        #expect(d.entry("tt0000002", season: 1, episode: 2)?.updatedAt == now)
        #expect(d.continueWatching().map(\.id) == ["tt0000002"])
        #expect(d.hiddenFromContinue == ["tt0000001", "tmdb:movie:7"])
        #expect(d.history.map(\.at) == [400, 300])
        #expect(d.history[1].title.poster == nil)
        #expect(d.genres == ["tt0000002": ["Drama"]])
        #expect(d.sync["tt0000002"] == SyncOffsets(subtitleMs: 250))
        #expect(d.lastRelease["tt0000002"]?.fileName == "e2.mkv")
    }

    @Test func whatWasPlayedLastCountsAndNothingHereIsRemoved() throws {
        let here = LibraryData(
            titles: [SavedTitle(title: other, addedAt: 70), SavedTitle(title: film, addedAt: 60)],
            progress: [
                "tt0000001": WatchProgress(positionMs: 900_000, durationMs: 6_000_000, updatedAt: 500),
                "tt0000002:1:1": WatchProgress(positionMs: 60_000, updatedAt: 10),
                "tt0000005": WatchProgress(positionMs: 1, watched: true, updatedAt: 20),
            ],
            lastRelease: ["tt0000001": SavedRelease(name: "Mine"), "tt0000002": SavedRelease(name: "Old")],
            history: [HistoryEntry(title: film, at: 500), HistoryEntry(title: other, at: 20)],
            historyStarted: true
        )
        let saved = try Backup(reading: file).library
        let d = here.restoring(saved, now: now)
        #expect(d.titles.map(\.title.id) == ["tt0000002", "tt0000005", "tt0000001"])
        #expect(d.titles.last?.addedAt == 60)
        #expect(d.entry("tt0000001")?.positionMs == 900_000)
        #expect(d.entry("tt0000002", season: 1, episode: 1)?.watched == true)
        #expect(d.entry("tt0000005")?.watched == true)
        // Played here after the backup took it off the row, so it stays on it.
        #expect(!d.hiddenFromContinue.contains("tt0000001"))
        #expect(d.hiddenFromContinue.contains("tmdb:movie:7"))
        #expect(d.lastRelease["tt0000001"]?.name == "Mine")
        #expect(d.lastRelease["tt0000002"]?.name == "Show.Two.S01.1080p")
        #expect(d.history.map(\.at) == [500, 400, 20])
        // A second time changes nothing.
        #expect(d.restoring(saved, now: now) == d)
    }

    @Test func aClearedHistoryStaysCleared() {
        var saved = LibraryData(progress: ["tt0000001": WatchProgress(positionMs: 700_000, updatedAt: 300)], recent: [film], historyStarted: true)
        #expect(LibraryData(historyStarted: true).restoring(saved, now: now).history.isEmpty)
        // One from before there was a history gets its first from the progress.
        saved.historyStarted = false
        #expect(LibraryData(historyStarted: true).restoring(saved, now: now).history.count == 1)
    }

    @Test func timingSetBackToNoneSinceStaysThatWay() {
        func played(_ at: Int, _ sync: [String: SyncOffsets] = [:]) -> LibraryData {
            var d = LibraryData(progress: ["tt0000001": WatchProgress(positionMs: 700_000, updatedAt: at)])
            d.sync = sync
            return d
        }
        let offsets = ["tt0000001": SyncOffsets(subtitleMs: 500)]
        #expect(played(500).restoring(played(300, offsets), now: now).sync.isEmpty)
        #expect(played(300).restoring(played(500, offsets), now: now).sync == offsets)
        #expect(LibraryData().restoring(played(300, offsets), now: now).sync == offsets)
    }

    @Test func settingsComeWithItButAnUnknownValueDoesNot() throws {
        let saved = try Backup(reading: file).settings
        var here = Prefs()
        here.skipMode = .auto
        var want = here
        want.providers = [.tmdb, .cinemeta]
        want.indexer = .peerflix
        want.debrid = .torBox
        want.externalPlayer = true
        want.playMode = .best1080
        want.autoplayNext = false
        want.subtitleLanguages = ["si", "en"]
        want.autoSubtitles = false
        want.audioLanguage = "ja"
        want.subtitleStyle = .box
        want.subtitleSize = .large
        #expect(here.restoring(saved, sameDevice: true, keepDebrid: false) == want)
        let elsewhere = Prefs().restoring(saved, sameDevice: false, keepDebrid: true)
        #expect(!elsewhere.externalPlayer)
        #expect(elsewhere.debrid == .realDebrid)
    }

    @Test func whatIsWrittenReadsBackTheSame() throws {
        let library = LibraryData(historyStarted: true).restoring(try Backup(reading: file).library, now: now)
        var prefs = Prefs()
        prefs.audioLanguage = "fr"
        prefs.debrid = .allDebrid
        let back = try Backup(reading: Backup.write(library: library, prefs: prefs, now: now))
        #expect(back.device == "ios")
        #expect(back.library == library)
        #expect(Prefs().restoring(back.settings, sameDevice: true, keepDebrid: false) == prefs)
    }

    @Test func otherFilesAreRefusedWithAReason() {
        let not = "This file isn't a Filora backup."
        let text = String(decoding: file, as: UTF8.self)
        #expect(refused("hello") == not)
        #expect(refused("[]") == not)
        #expect(refused(#"{"titles":[]}"#) == not)
        #expect(refused(text.replacingOccurrences(of: "\"format\": 1", with: "\"format\": 2")).contains("newer Filora"))
        #expect(refused(text.replacingOccurrences(of: "\"kind\": \"Movie\"", with: "\"kind\": 5")).contains("damaged"))
        #expect(refused(#"{"app":"filora","format":1}"#).contains("damaged"))
    }

    @Test func theSummarySaysWhatChanged() {
        #expect(Restored(titles: 2, played: 1).summary == "2 titles added to your watchlist, progress updated for 1 film or episode.")
        #expect(Restored(titles: 0, played: 3).summary == "Progress updated for 3 films and episodes.")
        #expect(Restored(titles: 0, played: 0).summary == "Your watchlist and progress were already up to date.")
    }
}
