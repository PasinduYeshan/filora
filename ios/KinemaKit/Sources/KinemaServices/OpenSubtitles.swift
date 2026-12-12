// Ported from android/app/src/main/java/com/yeshandev/kinematv/providers/OpenSubtitles.kt at 5570daf.
import Foundation
import KinemaCore

/** What to search for; `imdb` is numeric, the series' ID for an episode. */
public struct SubtitleQuery: Sendable, Equatable {
    public var imdb: Int?
    public var season: Int?
    public var episode: Int?
    public var text: String?
    public var languages: [String]
    public var movieHash: UInt64?

    public init(imdb: Int?, season: Int? = nil, episode: Int? = nil, text: String? = nil, languages: [String] = [], movieHash: UInt64? = nil) {
        self.imdb = imdb
        self.season = season
        self.episode = episode
        self.text = text
        self.languages = languages
        self.movieHash = movieHash
    }
}

/** A downloaded subtitle file; `remaining` is today's download allowance left. */
public struct SubtitleFile: Sendable {
    public let bytes: Data
    public let fileName: String?
    public let remaining: Int?
}

/** Download allowance of a signed-in account. */
public struct Allowance: Sendable, Equatable {
    public let remaining: Int?
    public let allowed: Int?
}

/**
 * OpenSubtitles.com REST client, ported from Kinema's adapter.
 *
 * The user's own API key authorises every request. An optional login gives a
 * bearer token and may move requests to the VIP host. The key, token, login,
 * query and download link are never logged. Requests are spaced 200 ms apart
 * (the documented 5 per second) and logins 1 s apart; credentials the service
 * rejected are not sent again until they change.
 */
public final class OpenSubtitles: Sendable {
    private struct Session: Sendable {
        let token: String
        let vip: Bool
        let forLogin: Int
        let allowance: Allowance
    }

    private struct State: Sendable {
        var lastRequest = 0
        var lastLogin = 0
        var session: Session?
        var rejectedLogin: Int?
    }

    private let apiKey: @Sendable () -> String?
    private let login: @Sendable () -> (String, String)?
    private let apiBase: String
    private let vipBase: String
    private let linkHost: String
    private let linkHttps: Bool
    private let spacingMs: Int
    private let state = Locked(State())
    private let gate = AsyncMutex()

    public init(
        apiKey: @escaping @Sendable () -> String?,
        login: @escaping @Sendable () -> (String, String)?,
        apiBase: String = "https://\(OpenSubtitles.API_HOST)/api/v1/",
        vipBase: String = "https://\(OpenSubtitles.VIP_HOST)/api/v1/",
        linkHost: String = OpenSubtitles.LINK_HOST,
        linkHttps: Bool = true,
        spacingMs: Int = 200
    ) {
        self.apiKey = apiKey
        self.login = login
        self.apiBase = apiBase.hasSuffix("/") ? apiBase : apiBase + "/"
        self.vipBase = vipBase.hasSuffix("/") ? vipBase : vipBase + "/"
        self.linkHost = linkHost
        self.linkHttps = linkHttps
        self.spacingMs = spacingMs
    }

    /** Forgets the signed-in session, after the key or login changes. */
    public func reset() {
        state.withLock {
            $0.session = nil
            $0.rejectedLogin = nil
        }
    }

    /** Checks the API key with an empty-handed search the service answers quickly. */
    public func checkKey() async throws {
        _ = try await search(SubtitleQuery(imdb: 133093, languages: ["en"]), useLogin: false)
    }

    /**
     * Signs in and returns the download allowance. A session from the same
     * login is reused (the service asks clients not to log in again while a
     * token is valid); `fresh` signs in again, for an explicit retry.
     */
    public func checkLogin(fresh: Bool = false) async throws -> Allowance {
        if fresh { state.withLock { $0.session = nil } }
        return try await session(required: true)!.allowance
    }

    /** Unranked results; the caller ranks them with kinema-core. Empty is a valid answer. */
    public func search(_ query: SubtitleQuery, useLogin: Bool = true) async throws -> [Subtitle] {
        let s = useLogin ? try await session(required: false) : nil
        let url = URL(string: base(s) + "subtitles?" + (try Self.canonicalQuery(query)))!
        let body = try await send(HttpRequest(url: url), .search, s)
        return try Self.parseResults(try parse(body))
    }

    /** Spends one download from the allowance and fetches the file. */
    public func download(_ fileId: UInt64) async throws -> SubtitleFile {
        let s = try await session(required: false)
        let payload = try JSONSerialization.data(withJSONObject: ["file_id": NSNumber(value: fileId)])
        let request = HttpRequest(url: URL(string: base(s) + "download")!, method: "POST", headers: ["Content-Type": "application/json"], body: payload)
        let reply: JSON? = try parse(try await send(request, .download, s))
        let link = try validLink(reply["link"].str())
        let fileName = reply["file_name"].text().flatMap { $0.count <= 512 ? $0 : nil }
        let remaining = reply["remaining"].long()
        // The link host receives no key or token.
        let bytes = try await Http.executeBytes(
            HttpRequest(url: link, headers: ["User-Agent": Self.USER_AGENT]),
            service: Self.NAME,
            maxBytes: Self.MAX_SUBTITLE_BYTES,
            using: .api
        )
        if !(200...299).contains(bytes.code) || bytes.body.isEmpty { throw ProviderException.malformed(service: Self.NAME) }
        return SubtitleFile(bytes: bytes.body, fileName: fileName, remaining: remaining)
    }

    private func base(_ s: Session?) -> String { s?.vip == true ? vipBase : apiBase }

    private static func fingerprint(_ c: (String, String)) -> Int {
        var h = Hasher()
        h.combine(c.0)
        h.combine(c.1)
        return h.finalize()
    }

    private func session(required: Bool) async throws -> Session? {
        guard let credentials = login() else {
            if required { throw ProviderException.service(service: Self.NAME, detail: "add a username and password first.") }
            return nil
        }
        let fingerprint = Self.fingerprint(credentials)
        let known = state.current
        if let s = known.session, s.forLogin == fingerprint { return s }
        if known.rejectedLogin == fingerprint {
            throw ProviderException.service(service: Self.NAME, detail: "the username or password was not accepted.")
        }
        await gate.lock()
        let wait = state.current.lastLogin + 1_000 - wallMs()
        if wait > 0 { try? await Task.sleep(nanoseconds: UInt64(wait) * 1_000_000) }
        state.withLock { $0.lastLogin = wallMs() }
        await gate.unlock()
        let body = try JSONSerialization.data(withJSONObject: ["username": credentials.0, "password": credentials.1])
        let reply: JSON?
        do {
            let request = HttpRequest(url: URL(string: apiBase + "login")!, method: "POST", headers: ["Content-Type": "application/json"], body: body)
            reply = try parse(try await send(request, .login, nil))
        } catch is LoginRejected {
            state.withLock { $0.rejectedLogin = fingerprint }
            throw ProviderException.service(service: Self.NAME, detail: "the username or password was not accepted.")
        }
        guard let token = reply["token"].text(), isHeaderSafe(token) else { throw ProviderException.malformed(service: Self.NAME) }
        var host = Self.API_HOST
        if let raw = reply["base_url"].text() {
            guard let allowed = Self.allowedApiHost(raw) else { throw ProviderException.malformed(service: Self.NAME) }
            host = allowed
        }
        let user = reply["user"]
        let allowance = Allowance(remaining: user["remaining_downloads"].long(), allowed: user["allowed_downloads"].long())
        let s = Session(token: token, vip: host == Self.VIP_HOST, forLogin: fingerprint, allowance: allowance)
        state.withLock { $0.session = s }
        return s
    }

    private struct LoginRejected: Error {}

    private enum Endpoint { case login, search, download }

    private func send(_ request: HttpRequest, _ endpoint: Endpoint, _ s: Session?) async throws -> String {
        guard let key = apiKey()?.trimmingCharacters(in: .whitespacesAndNewlines), !key.isEmpty else {
            throw ProviderException.service(service: Self.NAME, detail: "add your API key in Settings first.")
        }
        if !isHeaderSafe(key) { throw ProviderException.credentialRejected(service: Self.NAME) }
        await gate.lock()
        let wait = state.current.lastRequest + spacingMs - wallMs()
        if wait > 0 { try? await Task.sleep(nanoseconds: UInt64(wait) * 1_000_000) }
        state.withLock { $0.lastRequest = wallMs() }
        await gate.unlock()
        var r = request
        r.headers["Api-Key"] = key
        r.headers["User-Agent"] = Self.USER_AGENT
        r.headers["Accept"] = "application/json"
        if let s { r.headers["Authorization"] = "Bearer \(s.token)" }
        let reply = try await Http.execute(r, service: Self.NAME)
        if (200...299).contains(reply.code) { return reply.body }
        switch reply.code {
        case 401 where endpoint == .login:
            throw LoginRejected()
        case 401 where endpoint == .download && s == nil:
            throw ProviderException.service(service: Self.NAME, detail: "sign in (Settings › Subtitles) to download subtitles.")
        case 401 where s != nil:
            state.withLock { $0.session = nil }
            throw ProviderException.service(service: Self.NAME, detail: "the session expired. Try again.")
        case 401, 403:
            throw ProviderException.credentialRejected(service: Self.NAME)
        case 406 where endpoint == .download:
            let reset = (try? JSON.parse(reply.body)).flatMap { Optional($0)["reset_time_utc"].text() }
            throw ProviderException.service(service: Self.NAME, detail: "today's download allowance is used up" + (reset.map { ". It resets at \($0) UTC." } ?? "."))
        case 429:
            throw ProviderException.rateLimited(service: Self.NAME)
        default:
            throw ProviderException.service(service: Self.NAME, detail: "error \(reply.code)")
        }
    }

    private func parse(_ body: String) throws -> JSON {
        do { return try JSON.parse(body) } catch { throw ProviderException.malformed(service: Self.NAME) }
    }

    private func validLink(_ value: String?) throws -> URL {
        guard let value, let c = URLComponents(string: value), let url = c.url, let host = c.host else {
            throw ProviderException.malformed(service: Self.NAME)
        }
        let plain = c.user == nil && c.password == nil
        let https = c.scheme?.lowercased() == "https"
        let http = c.scheme?.lowercased() == "http"
        if !plain || !(https || http) || https != linkHttps || host != linkHost { throw ProviderException.malformed(service: Self.NAME) }
        return url
    }

    public static let NAME = "OpenSubtitles"
    public static let API_HOST = "api.opensubtitles.com"
    public static let VIP_HOST = "vip-api.opensubtitles.com"
    public static let LINK_HOST = "www.opensubtitles.com"
    public static let MAX_SUBTITLE_BYTES = 64 * 1024 * 1024
    static let MAX_ITEMS = 500
    static let MAX_FILES_PER_ITEM = 32
    /** The app name OpenSubtitles knows Kinema by, with this build's version. */
    public static let USER_AGENT: String = {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0"
        return "KinemaTV v\(version)"
    }()

    /** Accepts `host`, `https://host` or `https://host/`, only for the two API hosts. */
    public static func allowedApiHost(_ raw: String) -> String? {
        var host = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if host.hasPrefix("https://") { host = String(host.dropFirst(8)) }
        while host.hasSuffix("/") { host.removeLast() }
        return host == API_HOST || host == VIP_HOST ? host : nil
    }

    /**
     * Parameters sorted by name, lowercase, defaults left out and languages
     * sorted, so the service does not redirect the request.
     */
    public static func canonicalQuery(_ query: SubtitleQuery) throws -> String {
        var params: [(String, String)] = []
        if let imdb = query.imdb {
            if let s = query.season, let e = query.episode {
                params.append(("episode_number", String(e)))
                params.append(("parent_imdb_id", String(imdb)))
                params.append(("season_number", String(s)))
            } else {
                params.append(("imdb_id", String(imdb)))
            }
        }
        let words = (query.text ?? "").split(whereSeparator: { $0.isWhitespace }).joined(separator: " ").lowercased()
        let text: String? = words.isEmpty ? nil : words
        if query.imdb == nil && text == nil && query.movieHash == nil {
            throw ProviderException.service(service: NAME, detail: "nothing to search for.")
        }
        if let text { params.append(("query", text)) }
        let languages = Array(Set(query.languages
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
            .filter { code in (2...8).contains(code.count) && code.allSatisfy { c in ("a"..."z").contains(c) || c == "-" } }))
            .sorted()
        if !languages.isEmpty { params.append(("languages", languages.joined(separator: ","))) }
        if let hash = query.movieHash {
            let hex = String(hash, radix: 16)
            params.append(("moviehash", String(repeating: "0", count: max(0, 16 - hex.count)) + hex))
        }
        return params.sorted { $0.0 < $1.0 }.map { name, value in
            "\(name)=" + (name == "languages" ? value : encode(value))
        }.joined(separator: "&")
    }

    private static func encode(_ value: String) -> String {
        var out = ""
        for b in value.utf8 {
            switch b {
            case UInt8(ascii: "a")...UInt8(ascii: "z"), UInt8(ascii: "0")...UInt8(ascii: "9"),
                 UInt8(ascii: "-"), UInt8(ascii: "_"), UInt8(ascii: "."), UInt8(ascii: "~"):
                out.append(Character(UnicodeScalar(b)))
            case UInt8(ascii: " "):
                out.append("+")
            default:
                out += String(format: "%%%02X", b)
            }
        }
        return out
    }

    private static func fileExtension(_ name: String?) -> String? {
        guard let name, let dot = name.lastIndex(of: ".") else { return nil }
        let ext = name[name.index(after: dot)...].lowercased()
        return !ext.isEmpty && ext.count <= 5 && ext.allSatisfy({ $0.isLetter || $0.isNumber }) ? ext : nil
    }

    public static func parseResults(_ value: JSON) throws -> [Subtitle] {
        guard let items = value["data"].arr() else { throw ProviderException.malformed(service: NAME) }
        var results: [Subtitle] = []
        for item in items.prefix(MAX_ITEMS) {
            guard let a = item["attributes"] else { continue }
            guard let language = a["language"].text()?.lowercased(), language.count <= 16 else { continue }
            func flag(_ key: String) -> Bool { a[key].bool() ?? false }
            let release = String((a["release"].str() ?? "").prefix(512))
            let downloads = max(0, a["download_count"].long() ?? 0)
            let format: String? = a["format"].text().map { $0.lowercased() }.flatMap { f in f.count <= 5 && f.allSatisfy({ $0.isLetter || $0.isNumber }) ? f : nil }
            guard let files = a["files"].arr() else { continue }
            for file in files.prefix(MAX_FILES_PER_ITEM) {
                guard let id = file["file_id"].long(), id > 0 else { continue }
                let name = file["file_name"].text().flatMap { $0.count <= 512 ? $0 : nil }
                results.append(
                    Subtitle(
                        fileId: UInt64(id),
                        language: language,
                        release: release,
                        fileName: name,
                        downloadCount: UInt64(downloads),
                        hearingImpaired: flag("hearing_impaired"),
                        foreignPartsOnly: flag("foreign_parts_only"),
                        aiTranslated: flag("ai_translated"),
                        machineTranslated: flag("machine_translated"),
                        fromTrusted: flag("from_trusted"),
                        moviehashMatch: flag("moviehash_match"),
                        format: fileExtension(name) ?? format
                    )
                )
            }
        }
        if results.isEmpty && !items.isEmpty { throw ProviderException.malformed(service: NAME) }
        return results
    }
}
