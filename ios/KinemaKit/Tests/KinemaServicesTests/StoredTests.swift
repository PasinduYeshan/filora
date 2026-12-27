// Settings and keys that can't be read for a while, as before the device is first unlocked.
import Foundation
import KinemaCore
@testable import KinemaServices
import Testing

private struct NotNow: Error {}

/** Reads throw while `locked`. */
private final class LockableBackend: SecretBackend, @unchecked Sendable {
    let locked = Locked(true)
    let kept = MemoryBackend([Secret.allDebrid.key: "saved"])

    func read(_ key: String) throws -> String? {
        if locked.current { throw NotNow() }
        return kept.read(key)
    }

    func write(_ key: String, _ value: String?) { kept.write(key, value) }
}

@Suite struct StoredTests {
    @Test func aKeyThatCouldNotBeReadIsReadAgain() {
        let backend = LockableBackend()
        let secrets = SecretStore(backend: backend)
        #expect(secrets.get(.allDebrid) == nil)
        backend.locked.withLock { $0 = false }
        secrets.reread()
        #expect(secrets.get(.allDebrid) == "saved")
    }

    @Test func settingsThatCouldNotBeReadAreKeptAndReadAgain() throws {
        let files = FileManager.default
        let dir = files.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? files.removeItem(at: dir) }
        Settings(dir: dir).update { var p = $0; p.autoplayNext = false; return p }
        let file = dir.appendingPathComponent("settings.json")
        try files.setAttributes([.posixPermissions: 0o000], ofItemAtPath: file.path)
        let settings = Settings(dir: dir)
        // A change made meanwhile doesn't replace the saved file.
        settings.update { var p = $0; p.autoSubtitles = false; return p }
        try files.setAttributes([.posixPermissions: 0o600], ofItemAtPath: file.path)
        #expect(Settings(dir: dir).state.autoplayNext == false)
        #expect(Settings(dir: dir).state.autoSubtitles)
        settings.reread()
        #expect(settings.state.autoplayNext == false)
    }

    @Test func aTitleCinemetaDoesNotHaveIsNothingAndAnErrorIsAnError() async throws {
        let server = StubServer()
        let cinemeta = Cinemeta(base: server.url())
        let film = TitleRef(id: "tt0000001", kind: .movie, name: "Film One")
        server.reply(404)
        #expect(try await cinemeta.detail(film, episodes: false) == nil)
        server.reply(503)
        await #expect(throws: (any Error).self) { try await cinemeta.detail(film, episodes: false) }
    }
}
