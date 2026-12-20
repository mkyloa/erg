import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
import JellyfinAPI

/// What the app tells Jellyfin about itself.
public struct AppIdentity: Sendable {
	public var appName: String
	public var version: String
	public var deviceName: String

	public init(appName: String = "Erg Remote", version: String, deviceName: String) {
		self.appName = appName
		self.version = version
		self.deviceName = deviceName
	}
}

/// A server that answered at [url].
public struct FoundServer: Equatable, Sendable {
	public var url: URL
	public var name: String
	public var version: String?
}

public enum ErgError: LocalizedError, Equatable {
	case message(String)

	public var errorDescription: String? {
		switch self {
		case let .message(text): text
		}
	}
}

/// Owns the signed-in `JellyfinClient`. Mirrors Erg's server/auth repositories, trimmed to one account.
public final class JellyfinService: @unchecked Sendable {
	public let identity: AppIdentity
	public let store: AccountStore
	private let lock = NSLock()
	private var _account: Account?
	private var _client: JellyfinClient?

	public init(identity: AppIdentity, store: AccountStore) {
		self.identity = identity
		self.store = store
		if let saved = store.load() { activate(saved) }
	}

	public var account: Account? { lock.withLock { _account } }

	/// The signed-in client. Throws when signed out.
	public func client() throws -> JellyfinClient {
		guard let client = lock.withLock({ _client }) else { throw ErgError.message("Not signed in") }
		return client
	}

	public var deviceID: String { store.deviceID }

	func makeClient(url: URL, accessToken: String? = nil, timeout: TimeInterval = 20) -> JellyfinClient {
		let session = URLSessionConfiguration.default
		session.timeoutIntervalForRequest = timeout
		return JellyfinClient(
			configuration: .init(
				url: url,
				accessToken: accessToken,
				client: identity.appName,
				deviceName: identity.deviceName,
				deviceID: store.deviceID,
				version: identity.version
			),
			sessionConfiguration: session
		)
	}

	private func activate(_ account: Account) {
		let client = makeClient(url: account.serverURL, accessToken: account.accessToken)
		lock.withLock {
			_account = account
			_client = client
		}
	}

	// MARK: Finding the server

	/// Addresses to try for what the user typed, best first: https before http, the default ports when none is given.
	public static func candidates(for input: String) -> [URL] {
		var text = input.trimmingCharacters(in: .whitespacesAndNewlines)
		while text.hasSuffix("/") { text.removeLast() }
		guard !text.isEmpty else { return [] }

		if text.lowercased().hasPrefix("http://") || text.lowercased().hasPrefix("https://") {
			return URL(string: text).map { [$0] } ?? []
		}
		let hasPort = text.split(separator: "/").first?.contains(":") == true
		let raw = hasPort
			? ["https://\(text)", "http://\(text)"]
			: ["https://\(text)", "http://\(text):8096", "https://\(text):8920", "http://\(text)"]
		return raw.compactMap(URL.init(string:))
	}

	/// Resolves an address the way Erg's server screen does: the first candidate that answers as Jellyfin wins.
	public func findServer(_ input: String) async throws -> FoundServer {
		let candidates = Self.candidates(for: input)
		guard !candidates.isEmpty else { throw ErgError.message("That doesn't look like a server address") }
		var lastError: Error?
		for url in candidates {
			do {
				let info = try await makeClient(url: url, timeout: 5).send(Paths.getPublicSystemInfo).value
				guard info.id != nil else { continue }
				return FoundServer(url: url, name: info.serverName ?? url.host ?? url.absoluteString, version: info.version)
			} catch {
				lastError = error
			}
		}
		throw ErgError.message("No Jellyfin server answered at \(candidates[0].absoluteString)" + (lastError.map { " (\($0.localizedDescription))" } ?? ""))
	}

	// MARK: Signing in

	public struct QuickConnectCode: Sendable {
		public var code: String
		public var secret: String
	}

	public func quickConnectInitiate(_ server: FoundServer) async throws -> QuickConnectCode {
		do {
			let result = try await makeClient(url: server.url).send(Paths.initiateQuickConnect).value
			guard let code = result.code, let secret = result.secret else { throw ErgError.message("The server returned no code") }
			return QuickConnectCode(code: code, secret: secret)
		} catch {
			throw ErgError.message("Quick Connect is turned off on this server. Use your password instead.")
		}
	}

	/// True once the code was approved on another device.
	public func quickConnectApproved(_ server: FoundServer, secret: String) async throws -> Bool {
		try await makeClient(url: server.url).send(Paths.getQuickConnectState(secret: secret)).value.isAuthenticated ?? false
	}

	@discardableResult
	public func signIn(_ server: FoundServer, quickConnectSecret secret: String) async throws -> Account {
		let result = try await makeClient(url: server.url).signIn(quickConnectSecret: secret)
		return try finish(server, result)
	}

	@discardableResult
	public func signIn(_ server: FoundServer, username: String, password: String) async throws -> Account {
		let result: AuthenticationResult
		do {
			result = try await makeClient(url: server.url).signIn(username: username, password: password)
		} catch {
			throw ErgError.message("Wrong username or password")
		}
		return try finish(server, result)
	}

	private func finish(_ server: FoundServer, _ result: AuthenticationResult) throws -> Account {
		guard let token = result.accessToken, let user = result.user, let userID = user.id else {
			throw ErgError.message("The server did not return a session")
		}
		let account = Account(serverURL: server.url, serverName: server.name, userID: userID, userName: user.name ?? "", accessToken: token)
		store.save(account)
		activate(account)
		return account
	}

	/// Approves a Quick Connect code as the signed-in user. Used for one-tap Seerr sign-in.
	public func authorizeQuickConnect(code: String) async throws {
		let client = try client()
		_ = try await client.send(Paths.authorizeQuickConnect(code: code, userID: account?.userID))
	}

	public func signOut() async {
		if let client = try? client() { try? await client.signOut() }
		store.clear()
		lock.withLock {
			_account = nil
			_client = nil
		}
	}
}
