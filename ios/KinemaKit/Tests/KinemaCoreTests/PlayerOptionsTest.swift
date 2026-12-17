// Ported from android/shared/.../test/.../core/PlayerOptionsTest.kt.

import XCTest
@testable import KinemaCore

final class PlayerOptionsTest: XCTestCase {
    func testOffsetStepsByQuarterSeconds() {
        XCTAssertEqual(SubtitleOffset.step(0, 1), 250)
        XCTAssertEqual(SubtitleOffset.step(0, -1), -250)
        XCTAssertEqual(SubtitleOffset.step(750, 1), 1_000)
        // Off the grid (never set by the app, but kept safe): back onto it.
        XCTAssertEqual(SubtitleOffset.step(260, 1), 500)
    }

    func testOffsetStaysInRange() {
        XCTAssertEqual(SubtitleOffset.step(SubtitleOffset.maxMs, 1), SubtitleOffset.maxMs)
        XCTAssertEqual(SubtitleOffset.step(-SubtitleOffset.maxMs, -1), -SubtitleOffset.maxMs)
        var o = 0
        for _ in 0..<100 { o = SubtitleOffset.step(o, 1) }
        XCTAssertEqual(o, 10_000)
    }

    func testOffsetLabels() {
        XCTAssertEqual(SubtitleOffset.label(0), "0.00 s")
        XCTAssertEqual(SubtitleOffset.label(500), "+0.50 s")
        XCTAssertEqual(SubtitleOffset.label(-1_250), "\u{2212}1.25 s")
        XCTAssertEqual(SubtitleOffset.label(10_000), "+10.00 s")
        XCTAssertEqual(SubtitleOffset.label(250), "+0.25 s")
    }

    func testOffsetInWords() {
        XCTAssertEqual(SubtitleOffset.describe(0), "As in the file")
        XCTAssertEqual(SubtitleOffset.describe(500), "0.50 s later")
        XCTAssertEqual(SubtitleOffset.describe(-1_250), "1.25 s earlier")
    }

    func testFitKeepsTheWholePicture() {
        let a = PictureFit.fit.size(aspect: 2.39, screenW: 1920, screenH: 1080)
        XCTAssertEqual(a.width, 1920, accuracy: 0.5)
        XCTAssertEqual(a.height, 803.3, accuracy: 0.5)
        let b = PictureFit.fit.size(aspect: 4.0 / 3, screenW: 1920, screenH: 1080)
        XCTAssertEqual(b.width, 1440, accuracy: 0.5)
        XCTAssertEqual(b.height, 1080, accuracy: 0.5)
    }

    func testFillCoversTheScreen() {
        let a = PictureFit.fill.size(aspect: 2.39, screenW: 1920, screenH: 1080)
        XCTAssertEqual(a.width, 2581.2, accuracy: 0.5)
        XCTAssertEqual(a.height, 1080, accuracy: 0.5)
        let b = PictureFit.fill.size(aspect: 4.0 / 3, screenW: 1920, screenH: 1080)
        XCTAssertEqual(b.width, 1920, accuracy: 0.5)
        XCTAssertEqual(b.height, 1440, accuracy: 0.5)
    }

    func testZoomRemovesBarsInsideA16By9Frame() {
        let a = PictureFit.zoom.size(aspect: 16.0 / 9, screenW: 1920, screenH: 1080)
        XCTAssertEqual(a.width, 1920 * PictureFit.zoomFactor, accuracy: 0.5)
        XCTAssertGreaterThanOrEqual(a.height * (16.0 / 9) / 2.39, 1080)
    }
}
