// Ported from android/shared/.../test/.../core/SubtitleSplitTest.kt.

import XCTest
@testable import KinemaCore

final class SubtitleSplitTest: XCTestCase {
    private func track(_ i: Int, _ lang: String?, external: Bool = false, codec: String? = "subrip") -> Track {
        Track(id: i + 1, role: .subtitle, title: nil, lang: lang, codec: codec, channels: nil, selected: false, external: external, forced: false, hearingImpaired: false, source: nil)
    }

    private func tracks(_ langs: String?...) -> [Track] { langs.enumerated().map { track($0.offset, $0.element) } }

    func testWantedLanguagesComeFirstInTheirOrder() {
        let split = splitSubtitles(tracks("ara", "eng", "fre", "eng", "sin", "ger"), ["si", "en"])
        XCTAssertEqual(split, SubtitleSplit(first: [4, 1, 3], others: [0, 2, 5]))
    }

    func testAddedFilesComeBeforeTheFilesOwn() {
        let split = splitSubtitles(tracks("ara", "eng", "fre", "ger") + [track(4, "de", external: true)], ["en"])
        XCTAssertEqual(split, SubtitleSplit(first: [4, 1], others: [0, 2, 3]))
    }

    func testRegionsAndUnnamedLanguages() {
        let split = splitSubtitles(tracks("pt-BR", nil, "und", "es", "pt"), ["pt"])
        XCTAssertEqual(split, SubtitleSplit(first: [0, 4], others: [1, 2, 3]))
    }

    func testAFewTracksAreListedTogether() {
        let split = splitSubtitles(tracks("fre", "eng", "ger", "spa"), ["en"])
        XCTAssertEqual(split, SubtitleSplit(first: [1, 0, 2, 3], others: []))
    }

    func testWithNoneInTheirLanguagesAllAreListed() {
        let split = splitSubtitles(tracks("fre", "ger", "spa", "ita", "por", "dut"), ["en"])
        XCTAssertEqual(split, SubtitleSplit(first: Array(0...5), others: []))
    }

    func testNoTracks() {
        XCTAssertEqual(splitSubtitles([], ["en"]), SubtitleSplit(first: [], others: []))
    }

    func testPicturesAreTheDiscAndBroadcastFormatsOnly() {
        for codec in ["pgssub", "hdmv_pgs_subtitle", "dvdsub", "dvd_subtitle", "dvbsub", "xsub"] {
            XCTAssertTrue(track(0, "en", codec: codec).isPictures, codec)
        }
        XCTAssertFalse(track(0, "en", codec: "subrip").isPictures)
        XCTAssertFalse(track(0, "en", codec: nil).isPictures)
    }
}
