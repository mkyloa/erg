import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

public struct SeerrError: LocalizedError, Sendable {
	public var message: String
	public var code: Int
	public var errorDescription: String? { message }
}

/// Talks to a Seerr server; a Swift port of Erg's SeerrClient.kt. Authentication is the `connect.sid` session
/// cookie from Jellyfin Quick Connect or Jellyfin credentials (Seerr doesn't accept Jellyfin tokens). The
/// server URL is per device; the session is stored per Jellyfin user, in the Keychain on iOS.
public final class SeerrClient: @unchecked Sendable {
	private let settings: KeyValueStore
	private let secrets: KeyValueStore
	private let jellyfin: JellyfinService
	private let session: URLSession
	private let lock = NSLock()
	private var _user: SeerrUser?

	private let decoder = JSONDecoder()
	private let encoder = JSONEncoder()

	public init(settings: KeyValueStore, secrets: KeyValueStore, jellyfin: JellyfinService) {
		self.settings = settings
		self.secrets = secrets
		self.jellyfin = jellyfin
		let configuration = URLSessionConfiguration.default
		configuration.timeoutIntervalForRequest = 20
		// The session cookie is set by hand per request; don't let URLSession store cookies across users
		configuration.httpShouldSetCookies = false
		configuration.httpCookieAcceptPolicy = .never
		session = URLSession(configuration: configuration, delegate: NoRedirects(), delegateQueue: nil)
	}

	/// The Seerr account of the current Jellyfin user, once `refreshUser` or a sign-in has run.
	public var user: SeerrUser? { lock.withLock { _user } }
	private func setUser(_ user: SeerrUser?) { lock.withLock { _user = user } }

	// MARK: Configuration

	public var serverURL: String? {
		get { settings.string("seerr.url") }
		set {
			let normalized = newValue.flatMap(Self.normalize)
			guard normalized != serverURL else { return }
			// A different server invalidates the stored session
			sessionCookie = nil
			settings.set(normalized, for: "seerr.url")
			setUser(nil)
		}
	}

	private var sessionKey: String? { jellyfin.account.map { "seerr.session.\($0.userID)" } }

	private var sessionCookie: String? {
		get { sessionKey.flatMap { secrets.string($0) } }
		set { if let key = sessionKey { secrets.set(newValue, for: key) } }
	}

	public var isConfigured: Bool { !(serverURL ?? "").isEmpty }
	public var hasSession: Bool { isConfigured && sessionCookie != nil }

	/// Accepts "seerr.local:5055" or a full URL; strips trailing slashes and a pasted /api/v1.
	public static func normalize(_ input: String) -> String? {
		var text = input.trimmingCharacters(in: .whitespacesAndNewlines)
		while text.hasSuffix("/") { text.removeLast() }
		if text.hasSuffix("/api/v1") { text.removeLast("/api/v1".count) }
		while text.hasSuffix("/") { text.removeLast() }
		guard !text.isEmpty else { return nil }
		let lower = text.lowercased()
		let withScheme = lower.hasPrefix("http://") || lower.hasPrefix("https://") ? text : "http://\(text)"
		guard let url = URL(string: withScheme), url.host != nil else { return nil }
		return withScheme
	}

	// MARK: Auth

	public func quickConnectInitiate() async throws -> SeerrQuickConnectInit {
		try await send("auth/jellyfin/quickconnect/initiate", method: "POST", body: Data("{}".utf8), authenticated: false)
	}

	/// True once the code was approved in Jellyfin.
	public func quickConnectCheck(secret: String) async throws -> Bool {
		let result: SeerrQuickConnectCheck = try await send("auth/jellyfin/quickconnect/check", query: ["secret": secret], authenticated: false)
		return result.authenticated ?? false
	}

	@discardableResult
	public func quickConnectAuthenticate(secret: String) async throws -> SeerrUser {
		try await signIn("auth/jellyfin/quickconnect/authenticate", body: ["secret": secret])
	}

	@discardableResult
	public func signInJellyfin(username: String, password: String) async throws -> SeerrUser {
		try await signIn("auth/jellyfin", body: ["username": username, "password": password])
	}

	/// One-tap sign-in: Seerr starts a Jellyfin Quick Connect request, the phone approves the code with its
	/// own Jellyfin session, then Seerr signs in as that user. Needs Quick Connect enabled in Jellyfin and
	/// Seerr configured against the same Jellyfin server.
	@discardableResult
	public func signInWithJellyfinSession(attempts: Int = 10) async throws -> SeerrUser {
		let start = try await quickConnectInitiate()
		try await jellyfin.authorizeQuickConnect(code: start.code)
		for _ in 0 ..< attempts {
			if try await quickConnectCheck(secret: start.secret) {
				return try await quickConnectAuthenticate(secret: start.secret)
			}
			try await Task.sleep(nanoseconds: 1_000_000_000)
		}
		throw SeerrError(message: "Seerr didn't see the approval. Try again or use your password.", code: 0)
	}

	public func signOut() async {
		if hasSession { _ = try? await sendRaw("auth/logout", method: "POST", body: Data("{}".utf8), authenticated: true) }
		sessionCookie = nil
		setUser(nil)
	}

	/// Re-validates the stored session; clears it when Seerr rejects it.
	@discardableResult
	public func refreshUser() async throws -> SeerrUser? {
		guard hasSession else {
			setUser(nil)
			return nil
		}
		let user: SeerrUser = try await send("auth/me")
		setUser(user)
		return user
	}

	private func signIn(_ path: String, body: [String: String]) async throws -> SeerrUser {
		let (data, response) = try await sendRaw(path, method: "POST", body: try encoder.encode(body), authenticated: false)
		let cookie = Self.sessionCookie(from: response)
		guard let cookie else { throw SeerrError(message: "Seerr did not return a session", code: 0) }
		sessionCookie = cookie
		let user = try decoder.decode(SeerrUser.self, from: data)
		setUser(user)
		return user
	}

	static func sessionCookie(from response: HTTPURLResponse) -> String? {
		// Several Set-Cookie headers may arrive joined with commas
		let header = response.value(forHTTPHeaderField: "Set-Cookie") ?? ""
		guard let range = header.range(of: "connect.sid=") else { return nil }
		let rest = header[range.lowerBound...]
		return String(rest.prefix { $0 != ";" && $0 != "," })
	}

	// MARK: Browse

	public func trending(page: Int = 1) async throws -> SeerrPage { try await send("discover/trending", query: ["page": "\(page)"]) }
	public func popularMovies(page: Int = 1) async throws -> SeerrPage { try await send("discover/movies", query: ["page": "\(page)"]) }
	public func popularTV(page: Int = 1) async throws -> SeerrPage { try await send("discover/tv", query: ["page": "\(page)"]) }
	public func upcomingMovies(page: Int = 1) async throws -> SeerrPage { try await send("discover/movies/upcoming", query: ["page": "\(page)"]) }
	public func upcomingTV(page: Int = 1) async throws -> SeerrPage { try await send("discover/tv/upcoming", query: ["page": "\(page)"]) }
	public func search(_ query: String, page: Int = 1) async throws -> SeerrPage { try await send("search", query: ["query": query, "page": "\(page)"]) }

	public func details(tmdbID: Int, isMovie: Bool) async throws -> SeerrDetails {
		try await send(isMovie ? "movie/\(tmdbID)" : "tv/\(tmdbID)")
	}

	// MARK: Requests

	public func requestMovie(tmdbID: Int, is4K: Bool = false) async throws {
		_ = try await sendRaw("request", method: "POST", body: try encoder.encode(SeerrRequestBody(mediaType: seerrMediaMovie, mediaId: tmdbID, is4k: is4K)), authenticated: true)
	}

	public func requestTV(tmdbID: Int, seasons: [Int], is4K: Bool = false) async throws {
		let body = SeerrRequestBody(mediaType: seerrMediaTV, mediaId: tmdbID, seasons: seasons, is4k: is4K)
		_ = try await sendRaw("request", method: "POST", body: try encoder.encode(body), authenticated: true)
	}

	// MARK: Plumbing

	private func send<T: Decodable>(_ path: String, method: String = "GET", query: [String: String] = [:], body: Data? = nil, authenticated: Bool = true) async throws -> T {
		let (data, _) = try await sendRaw(path, method: method, query: query, body: body, authenticated: authenticated)
		return try decoder.decode(T.self, from: data.isEmpty ? Data("{}".utf8) : data)
	}

	private func sendRaw(_ path: String, method: String, query: [String: String] = [:], body: Data? = nil, authenticated: Bool) async throws -> (Data, HTTPURLResponse) {
		guard let base = serverURL, var components = URLComponents(string: base) else {
			throw SeerrError(message: "Seerr server is not set up", code: 0)
		}
		components.path = components.path + "/api/v1/" + path
		if !query.isEmpty { components.queryItems = query.sorted { $0.key < $1.key }.map { URLQueryItem(name: $0.key, value: $0.value) } }
		guard let url = components.url else { throw SeerrError(message: "Invalid Seerr address", code: 0) }

		var request = URLRequest(url: url)
		request.httpMethod = method
		request.httpBody = body
		request.setValue("application/json", forHTTPHeaderField: "Accept")
		if body != nil { request.setValue("application/json", forHTTPHeaderField: "Content-Type") }
		if authenticated {
			guard let cookie = sessionCookie else { throw SeerrError(message: "Not signed in to Seerr", code: 401) }
			request.setValue(cookie, forHTTPHeaderField: "Cookie")
		}

		var (data, response) = try await perform(request)
		if (300 ..< 400).contains(response.statusCode), let upgraded = httpsUpgrade(request: request, response: response) {
			(data, response) = try await perform(upgraded)
		} else if (300 ..< 400).contains(response.statusCode) {
			let location = response.value(forHTTPHeaderField: "Location") ?? "another address"
			throw SeerrError(message: "Seerr redirected to \(location). Enter that address instead.", code: response.statusCode)
		}
		try check(data, response)
		return (data, response)
	}

	/// A redirect from http to https on the same host (a reverse proxy forcing TLS) moves the stored address to
	/// https; any other redirect is reported, not followed, so the session cookie never goes to another host.
	private func httpsUpgrade(request: URLRequest, response: HTTPURLResponse) -> URLRequest? {
		guard
			let original = request.url,
			let location = response.value(forHTTPHeaderField: "Location").flatMap({ URL(string: $0, relativeTo: original)?.absoluteURL }),
			location.scheme == "https", original.scheme == "http", location.host == original.host,
			let base = serverURL, var baseComponents = URLComponents(string: base)
		else { return nil }
		baseComponents.scheme = "https"
		baseComponents.port = location.port
		settings.set(baseComponents.string, for: "seerr.url")
		var retried = request
		var components = URLComponents(url: original, resolvingAgainstBaseURL: false)
		components?.scheme = "https"
		components?.port = location.port
		retried.url = components?.url
		return retried
	}

	private func perform(_ request: URLRequest) async throws -> (Data, HTTPURLResponse) {
		let (data, response) = try await session.data(for: request)
		guard let http = response as? HTTPURLResponse else { throw SeerrError(message: "Seerr sent an invalid response", code: 0) }
		return (data, http)
	}

	private func check(_ data: Data, _ response: HTTPURLResponse) throws {
		guard !(200 ..< 300).contains(response.statusCode) else { return }
		if response.statusCode == 401 {
			sessionCookie = nil
			setUser(nil)
		}
		let body = try? decoder.decode(SeerrErrorBody.self, from: data)
		let message = body?.message ?? body?.error ?? {
			switch response.statusCode {
			case 401: "Your Seerr session expired. Sign in again."
			case 403: "Your Seerr account isn't allowed to do that."
			case 404: "Not found on Seerr."
			default: "Seerr returned HTTP \(response.statusCode)"
			}
		}()
		throw SeerrError(message: message, code: response.statusCode)
	}
}

/// Redirects are handled in `sendRaw`, never followed by URLSession.
private final class NoRedirects: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
	func urlSession(
		_ session: URLSession,
		task: URLSessionTask,
		willPerformHTTPRedirection response: HTTPURLResponse,
		newRequest request: URLRequest,
		completionHandler: @escaping (URLRequest?) -> Void
	) {
		completionHandler(nil)
	}
}
