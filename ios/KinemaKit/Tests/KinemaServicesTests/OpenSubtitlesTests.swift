// Ported from android/app/src/test/java/com/yeshandev/kinematv/providers/OpenSubtitlesTest.kt at 5570daf.
import Foundation
import KinemaCore
@testable import KinemaServices
import Testing

@Suite struct OpenSubtitlesQueryTests {
    @Test func episodeQueryIsCanonical() throws {
        let q = SubtitleQuery(imdb: 903747, season: 1, episode: 2, languages: ["PT-BR", "en", "en", "x!"], movieHash: 0xabc)
        #expect(try OpenSubtitles.canonicalQuery(q) == "episode_number=2&languages=en,pt-br&moviehash=0000000000000abc&parent_imdb_id=903747&season_number=1")
    }

    @Test func textQueryIsLowercasedAndEncoded() throws {
        let q = SubtitleQuery(imdb: nil, text: "  The   Matrix: Reloaded ", languages: ["en"])
        #expect(try OpenSubtitles.canonicalQuery(q) == "languages=en&query=the+matrix%3A+reloaded")
    }

    @Test func emptyQueryIsRefused() {
        #expect(throws: ProviderException.service(service: "OpenSubtitles", detail: "nothing to search for.")) {
            try OpenSubtitles.canonicalQuery(SubtitleQuery(imdb: nil))
        }
    }

    @Test func parsesEveryFileAndSkipsBadItems() throws {
        let body = json(
            """
            {"data":[
              {"attributes":{"language":"EN","release":"Show.S01E02.1080p","download_count":12,
                "hearing_impaired":true,"moviehash_match":true,
                "files":[{"file_id":7,"file_name":"Show.S01E02.srt"},{"file_id":8},{"file_name":"no-id.srt"}]}},
              {"attributes":{"files":[{"file_id":9}]}},
              {"nothing":true}]}
            """
        )
        let r = try OpenSubtitles.parseResults(body)
        #expect(r.map(\.fileId) == [7, 8])
        #expect(r[0].language == "en")
        #expect(r[0].format == "srt")
        #expect(r[0].hearingImpaired && r[0].moviehashMatch)
        #expect(r[1].fileName == nil)
    }

    @Test func onlyTheTwoApiHostsAreAllowed() {
        #expect(OpenSubtitles.allowedApiHost("https://vip-api.opensubtitles.com/") == "vip-api.opensubtitles.com")
        #expect(OpenSubtitles.allowedApiHost("https://example.invalid") == nil)
    }
}

@Suite struct OpenSubtitlesFlowTests {
    let server = StubServer()

    private func client(_ login: (String, String)? = nil) -> OpenSubtitles {
        let pair = login.map { [$0.0, $0.1] }
        return OpenSubtitles(
            apiKey: { "key" },
            login: { pair.map { ($0[0], $0[1]) } },
            apiBase: server.url("/api/v1/"),
            vipBase: server.url("/vip/api/v1/"),
            linkHost: server.host,
            linkHttps: true,
            spacingMs: 0
        )
    }

    @Test func signsInSearchesAndDownloads() async throws {
        let os = client(("user", "secret"))
        server.reply(200, #"{"token":"tok","base_url":"vip-api.opensubtitles.com","user":{"allowed_downloads":20,"remaining_downloads":19}}"#)
        server.reply(200, #"{"data":[{"attributes":{"language":"en","files":[{"file_id":5,"file_name":"a.srt"}]}}]}"#)
        server.reply(200, #"{"link":"\#(server.url("/file/a.srt"))","file_name":"a.srt","remaining":18}"#)
        server.reply(200, "1\n00:00:01,000 --> 00:00:02,000\nHi\n")
        let results = try await os.search(SubtitleQuery(imdb: 1, languages: ["en"]))
        #expect(results.count == 1)
        let file = try await os.download(5)
        #expect(file.remaining == 18)
        #expect(String(decoding: file.bytes, as: UTF8.self).contains("Hi"))

        let login = server.takeRequest()
        #expect(login.path == "/api/v1/login")
        #expect(login.headers["Api-Key"] == "key")
        #expect(login.headers["User-Agent"]?.hasPrefix("KinemaTV v") == true)
        let search = server.takeRequest()
        // The login moved later requests to the VIP host.
        #expect(search.path == "/vip/api/v1/subtitles")
        #expect(search.url.query == "imdb_id=1&languages=en")
        #expect(search.headers["Authorization"] == "Bearer tok")
        #expect(server.takeRequest().path == "/vip/api/v1/download")
        // The file host gets neither the key nor the token.
        let link = server.takeRequest()
        #expect(link.headers["Api-Key"] == nil)
        #expect(link.headers["Authorization"] == nil)
    }

    @Test func rejectedLoginIsNotSentAgain() async {
        let os = client(("user", "wrong"))
        server.reply(401)
        for _ in 0..<2 {
            do {
                _ = try await os.checkLogin()
                Issue.record("expected a failure")
            } catch let e as ProviderException {
                #expect(e.message.contains("username or password"))
            } catch {
                Issue.record("unexpected \(error)")
            }
        }
        #expect(server.requestCount == 1)
    }

    @Test func anonymousDownloadAsksToSignInAndQuotaSaysWhenItResets() async {
        let os = client()
        server.reply(401)
        do {
            _ = try await os.download(1)
            Issue.record("expected a failure")
        } catch let e as ProviderException {
            #expect(e.message.contains("sign in"))
        } catch {
            Issue.record("unexpected \(error)")
        }
        server.reply(406, #"{"reset_time_utc":"2026-12-04T00:00:00Z"}"#)
        do {
            _ = try await os.download(1)
            Issue.record("expected a failure")
        } catch let e as ProviderException {
            #expect(e.message.contains("2026-12-04"))
        } catch {
            Issue.record("unexpected \(error)")
        }
    }

    @Test func aDownloadLinkToAnotherHostIsRefused() async {
        let os = client()
        server.reply(200, #"{"link":"https://example.invalid/a.srt"}"#)
        await #expect(throws: ProviderException.malformed(service: "OpenSubtitles")) { try await os.download(1) }
        #expect(server.requestCount <= 1)
    }
}
