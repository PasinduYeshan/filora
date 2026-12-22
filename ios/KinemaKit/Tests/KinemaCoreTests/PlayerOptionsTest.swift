// Ported from android/shared/.../test/.../core/PlayerOptionsTest.kt.

import XCTest
@testable import KinemaCore

final class PlayerOptionsTest: XCTestCase {
    func testSubtitlesStepByQuarterSeconds() {
        XCTAssertEqual(SyncOffset.step(.subtitles, 0, 1), 250)
        XCTAssertEqual(SyncOffset.step(.subtitles, 0, -1), -250)
        XCTAssertEqual(SyncOffset.step(.subtitles, 750, 1), 1_000)
        // Off the grid (never set by the app, but kept safe): back onto it.
        XCTAssertEqual(SyncOffset.step(.subtitles, 260, 1), 500)
    }

    func testAudioStepsByTwentiethsOfASecond() {
        XCTAssertEqual(SyncOffset.step(.audio, 0, 1), 50)
        XCTAssertEqual(SyncOffset.step(.audio, -100, -1), -150)
        XCTAssertEqual(SyncOffset.step(.audio, 0, SyncOffset.fastSteps), 200)
    }

    func testEachStaysInItsRange() {
        XCTAssertEqual(SyncOffset.step(.subtitles, 10_000, 1), 10_000)
        XCTAssertEqual(SyncOffset.step(.subtitles, -10_000, -1), -10_000)
        var o = 0
        for _ in 0..<100 { o = SyncOffset.step(.subtitles, o, 1) }
        XCTAssertEqual(o, 10_000)
        XCTAssertEqual(SyncOffset.step(.audio, 1_990, 4), 2_000)
        XCTAssertEqual(SyncOffset.step(.audio, -2_000, -1), -2_000)
    }

    func testHoldingMovesFaster() {
        XCTAssertEqual(SyncOffset.stepsFor(0), 1)
        XCTAssertEqual(SyncOffset.stepsFor(SyncOffset.fastAfter - 1), 1)
        XCTAssertEqual(SyncOffset.stepsFor(SyncOffset.fastAfter), SyncOffset.fastSteps)
    }

    func testOffsetLabels() {
        XCTAssertEqual(SyncOffset.label(0), "0.00 s")
        XCTAssertEqual(SyncOffset.label(500), "+0.50 s")
        XCTAssertEqual(SyncOffset.label(-1_250), "\u{2212}1.25 s")
        XCTAssertEqual(SyncOffset.label(10_000), "+10.00 s")
        XCTAssertEqual(SyncOffset.label(50), "+0.05 s")
    }

    func testOffsetInWords() {
        XCTAssertEqual(SyncOffset.describe(.subtitles, 0), "As in the file")
        XCTAssertEqual(SyncOffset.describe(.subtitles, 500), "Shown 0.50 s later")
        XCTAssertEqual(SyncOffset.describe(.subtitles, -1_250), "Shown 1.25 s earlier")
        XCTAssertEqual(SyncOffset.describe(.audio, 0), "As in the file")
        XCTAssertEqual(SyncOffset.describe(.audio, -150), "Heard 0.15 s sooner")
        XCTAssertEqual(SyncOffset.describe(.audio, 200), "Heard 0.20 s later")
    }

    func testBadgeShowsOnlyWhenMoved() {
        XCTAssertNil(SyncOffset.badge(0, 0))
        XCTAssertEqual(SyncOffset.badge(500, -150), "Sync +0.50 s")
        XCTAssertEqual(SyncOffset.badge(0, -150), "Sync \u{2212}0.15 s")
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
