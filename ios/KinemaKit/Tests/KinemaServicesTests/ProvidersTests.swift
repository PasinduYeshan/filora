// Ported from android/app/src/test/java/com/yeshandev/kinematv/providers/ProvidersTest.kt at 5570daf.
import Foundation
import KinemaCore
@testable import KinemaServices
import Testing

private let H1 = String(repeating: "a", count: 40)
private let H2 = String(repeating: "B", count: 40)

@Suite struct IndexerParseTests {
    @Test func parsesHintsDropsDuplicatesAndDirectLinks() throws {
        let body = json(
            """
            {"streams":[
              {"infoHash":"\(H1)","fileIdx":4,"name":"Torrentio\\n1080p",
               "description":"Release.Movie.2026.WEB-DL.x265\\n👤 99 💾 2 GB",
               "sizebytes":2147483648,"behaviorHints":{"filename":"Release.Movie.2026.mkv"}},
              {"infoHash":"\(H1)","fileIdx":4,"name":"dup"},
              {"url":"magnet:?xt=urn:btih:\(H2)&dn=x","fileIdx":1,"title":"Other 👤331 💾18.45 GB"},
              {"infoHash":null,"externalUrl":"https://example.invalid/direct"}]}
            """
        )
        let r = try Indexers.parse(body, service: "Torrentio")
        #expect(r.omitted == 2)
        #expect(r.streams.count == 2)
        let first = r.streams[0]
        #expect(first.quality == "1080p")
        #expect(first.size == 2_147_483_648)
        #expect(first.seeders == 99)
        #expect(first.filename == "Release.Movie.2026.mkv")
        let second = r.streams[1]
        #expect(second.infoHash == H2.lowercased())
        #expect(second.seeders == 331)
        #expect(second.size == 18_450_000_000)
    }

    @Test func badHashRejectsTheResponse() {
        #expect(throws: ProviderException.malformed(service: "Torrentio")) {
            try Indexers.parse(json(#"{"streams":[{"infoHash":"xyz"}]}"#), service: "Torrentio")
        }
    }

    @Test func linksInLabelsAreRedacted() {
        #expect(Indexers.redact("see https://x.example/a now") == "see [redacted] now")
    }

    @Test func fourKIsTwentyOneSixty() {
        #expect(Indexers.quality("peerflix 4k remux") == "2160p")
        #expect(Indexers.quality("cam") == nil)
    }

    @Test func repeatedMarkerIsIgnored() {
        #expect(Indexers.markerSeeders("👤 1 👤 2") == nil)
    }
}

@Suite struct CinemetaEncodeTests {
    @Test func escapesEveryNonAlphanumericByte() {
        #expect(Cinemeta.strictEncode("a&genre=Action") == "a%26genre%3DAction")
        #expect(Cinemeta.strictEncode("a/b?c#雪 %") == "a%2Fb%3Fc%23%E9%9B%AA%20%25")
    }
}

@Suite struct TmdbImageTests {
    @Test func acceptsOnlyPlainImagePaths() {
        #expect(Tmdb.image("/abc.jpg") == "https://image.tmdb.org/t/p/w500/abc.jpg")
        #expect(Tmdb.image("/../x.jpg") == nil)
        #expect(Tmdb.image("/abc.gif") == nil)
        #expect(Tmdb.image("abc.jpg") == nil)
    }
}

@Suite struct DebridCacheTests {
    @Test func entriesExpireAndScopeResetClears() {
        let now = Locked(0)
        let cache = DebridCache { now.current }
        let prepared = Prepared(service: "RD", hash: H1, jobId: "job", files: [DebridFile(id: "1", path: "/a.mkv", size: 10)])
        let scope = cache.scope()
        cache.putJob(prepared, at: scope)
        #expect(cache.job("RD", H1, at: scope) == prepared)
        now.withLock { $0 += 5 * 60_000 }
        #expect(cache.job("RD", H1, at: scope) == nil)
        cache.putUrl("RD", H1, prepared.files[0], "https://x", at: scope)
        cache.reset()
        #expect(cache.url("RD", H1, prepared.files[0], at: cache.scope()) == nil)
        // Work from the old scope can't fill the new one.
        cache.putJob(prepared, at: scope)
        #expect(cache.job("RD", H1, at: cache.scope()) == nil)
    }
}

@Suite struct RealDebridFlowTests {
    let server = StubServer()

    @Test func preparesThenResolvesTheSelectedFileByPosition() async throws {
        let rd = RealDebrid(token: { "token" }, base: server.url("/rest/1.0/"))
        server.reply(201, #"{"id":"J1"}"#)
        server.reply(200, #"{"status":"waiting_files_selection","files":[{"id":1,"path":"/x.txt","bytes":2},{"id":7,"path":"/s/e.mkv","bytes":123}]}"#)
        let prepared = try await rd.prepare(H1)
        #expect(prepared.files.map(\.id) == ["1", "7"])

        server.reply(200, #"{"status":"waiting_files_selection","files":[{"id":1,"path":"/x.txt","bytes":2},{"id":7,"path":"/s/e.mkv","bytes":123}]}"#)
        server.reply(204)
        server.reply(200, #"{"status":"downloaded","files":[{"id":1,"path":"/x.txt","bytes":2,"selected":0},{"id":7,"path":"/s/e.mkv","bytes":123,"selected":1}],"links":["https://rd.example/l1"]}"#)
        server.reply(200, #"{"download":"https://cdn.example/media","filesize":123}"#)
        let url = try await rd.resolve(prepared, file: prepared.files[1])
        #expect(url == "https://cdn.example/media")

        #expect(server.takeRequest().method == "POST") // addMagnet
        _ = server.takeRequest() // info
        _ = server.takeRequest() // info
        let select = server.takeRequest()
        #expect(select.path.hasSuffix("selectFiles/J1"))
        #expect(select.body == "files=7")
        #expect(select.headers["Authorization"] == "Bearer token")
    }

    @Test func aTokenWithCharactersAHeaderCantCarryIsRejectedWithoutSending() async {
        let rd = RealDebrid(token: { "secret42\u{200b}value" }, base: server.url("/rest/1.0/"))
        do {
            try await rd.check()
            Issue.record("expected CredentialRejected")
        } catch let e as ProviderException {
            #expect(e == .credentialRejected(service: "Real-Debrid"))
            #expect(!e.message.contains("secret42"))
        } catch {
            Issue.record("unexpected \(error)")
        }
        #expect(server.requestCount == 0)
    }

    @Test func aJobIdThatIsNotAPlainIdIsRefused() async {
        let rd = RealDebrid(token: { "token" }, base: server.url("/rest/1.0/"))
        server.reply(201, #"{"id":"../user"}"#)
        await #expect(throws: ProviderException.malformed(service: "Real-Debrid")) { try await rd.prepare(H1) }
        #expect(server.requestCount == 1)
    }

    @Test func readyListsOnlyDownloadedTorrentsAndAddsNothing() async throws {
        let rd = RealDebrid(token: { "token" }, base: server.url("/rest/1.0/"))
        let c = String(repeating: "c", count: 40)
        server.reply(200, #"[{"id":"A","hash":"\#(H2)","status":"downloaded"},{"id":"B","hash":"\#(c)","status":"downloading"},{"id":"C","hash":"bad","status":"downloaded"}]"#)
        #expect(try await rd.ready() == [H2.lowercased()])
        let request = server.takeRequest()
        #expect(request.method == "GET")
        #expect(request.path.hasSuffix("/torrents"))

        // An account with no torrents answers 204.
        server.reply(204)
        #expect(try await rd.ready() == [])
    }

    @Test func rejectedTokenIsReported() async {
        let rd = RealDebrid(token: { "bad" }, base: server.url("/rest/1.0/"))
        server.reply(401)
        await #expect(throws: ProviderException.credentialRejected(service: "Real-Debrid")) { try await rd.check() }
    }
}

@Suite struct AllDebridFlowTests {
    let server = StubServer()

    @Test func flattensTheTreeAndMatchesByPathAndSize() async throws {
        let ad = AllDebrid(token: { "key" }, base: server.url("/"))
        server.reply(#"{"status":"success","data":{"magnets":[{"id":42}]}}"#)
        server.reply(#"{"status":"success","data":{"magnets":{"id":42,"statusCode":4}}}"#)
        let tree = #"{"status":"success","data":{"magnets":[{"id":"42","files":[{"n":"season","e":[{"n":"one.mkv","s":123,"l":"https://ad.example/1"},{"n":"two.mkv","s":456,"l":"https://ad.example/2"}]}]}]}}"#
        server.reply(tree)
        let prepared = try await ad.prepare(H1)
        #expect(prepared.files.map(\.path) == ["season/one.mkv", "season/two.mkv"])
        #expect(prepared.files.map(\.id) == ["0", "1"])

        server.reply(tree)
        server.reply(#"{"status":"success","data":{"link":"https://cdn.example/two","filesize":456}}"#)
        #expect(try await ad.resolve(prepared, file: prepared.files[1]) == "https://cdn.example/two")
    }

    @Test func readyListsOnlyReadyMagnets() async throws {
        let ad = AllDebrid(token: { "key" }, base: server.url("/"))
        server.reply(#"{"status":"success","data":{"magnets":[{"id":1,"hash":"\#(H1)","statusCode":4},{"id":2,"hash":"\#(H2)","statusCode":1}]}}"#)
        #expect(try await ad.ready() == [H1])
        let request = server.takeRequest()
        #expect(request.path.hasSuffix("v4.1/magnet/status"))
        #expect(request.body == "status=ready")

        // The service also sends them as an object keyed by magnet ID.
        server.reply(#"{"status":"success","data":{"magnets":{"1":{"id":1,"hash":"\#(H2)","statusCode":4},"2":{"id":2,"hash":"bad","statusCode":4}}}}"#)
        #expect(try await ad.ready() == [H2.lowercased()])

        server.reply(#"{"status":"success","data":{}}"#)
        #expect(try await ad.ready() == [])
    }

    @Test func authErrorCodeIsCredentialRejected() async {
        let ad = AllDebrid(token: { "key" }, base: server.url("/"))
        server.reply(#"{"status":"error","error":{"code":"AUTH_BAD_APIKEY","message":"x"}}"#)
        await #expect(throws: ProviderException.credentialRejected(service: "AllDebrid")) { try await ad.check() }
    }
}

@Suite struct ImageUrlTests {
    @Test func plainHttpIsAskedForOverHttpsAndOtherSchemesAreDropped() {
        #expect(imageUrl("http://img.example/p.jpg") == "https://img.example/p.jpg")
        #expect(imageUrl("HTTP://img.example/p.jpg") == "https://img.example/p.jpg")
        #expect(imageUrl("https://img.example/p.jpg") == "https://img.example/p.jpg")
        #expect(imageUrl("file:///data/x.jpg") == nil)
        #expect(imageUrl("https://user:pw@img.example/p.jpg") == nil)
    }
}
