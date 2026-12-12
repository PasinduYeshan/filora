// swift-tools-version: 6.1
import PackageDescription

// Rules and services for Kinema on iPad, ported from the Android app's
// model/, core/, providers/ and data/ (see docs/upstream.md). No UI here, so
// `swift test` runs on the Mac.
let package = Package(
    name: "KinemaKit",
    platforms: [.iOS("17.4"), .macOS("14.4")],
    products: [
        .library(name: "KinemaCore", targets: ["KinemaCore"]),
        .library(name: "KinemaServices", targets: ["KinemaServices"]),
    ],
    targets: [
        // Plain rules: models, release parsing, file choice, ranking, episodes, tracks. Foundation only.
        .target(name: "KinemaCore"),
        // Providers (Cinemeta, TMDB, indexers, debrid, IntroDB, OpenSubtitles) and the data layer.
        .target(name: "KinemaServices", dependencies: ["KinemaCore"]),
        .testTarget(name: "KinemaCoreTests", dependencies: ["KinemaCore"]),
        .testTarget(name: "KinemaServicesTests", dependencies: ["KinemaServices"]),
    ],
    swiftLanguageModes: [.v6]
)
