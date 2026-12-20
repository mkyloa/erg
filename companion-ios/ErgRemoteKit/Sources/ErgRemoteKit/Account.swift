import Foundation

/// The signed-in Jellyfin account. One at a time; signing in again replaces it.
public struct Account: Codable, Equatable, Sendable {
	public var serverURL: URL
	public var serverName: String
	public var userID: String
	public var userName: String
	public var accessToken: String

	public init(serverURL: URL, serverName: String, userID: String, userName: String, accessToken: String) {
		self.serverURL = serverURL
		self.serverName = serverName
		self.userID = userID
		self.userName = userName
		self.accessToken = accessToken
	}
}

/// Persists the account: details in settings, the access token in [secrets] (the Keychain on iOS).
/// The token is a revocable Jellyfin device token (Dashboard > Devices), never the password.
public final class AccountStore: @unchecked Sendable {
	let settings: KeyValueStore
	let secrets: KeyValueStore

	public init(settings: KeyValueStore, secrets: KeyValueStore) {
		self.settings = settings
		self.secrets = secrets
	}

	public func load() -> Account? {
		guard
			let url = settings.string(Key.url).flatMap(URL.init(string:)),
			let userID = settings.string(Key.userID),
			let token = secrets.string(Key.token)
		else { return nil }
		return Account(
			serverURL: url,
			serverName: settings.string(Key.serverName) ?? url.absoluteString,
			userID: userID,
			userName: settings.string(Key.userName) ?? "",
			accessToken: token
		)
	}

	public func save(_ account: Account) {
		settings.set(account.serverURL.absoluteString, for: Key.url)
		settings.set(account.serverName, for: Key.serverName)
		settings.set(account.userID, for: Key.userID)
		settings.set(account.userName, for: Key.userName)
		secrets.set(account.accessToken, for: Key.token)
	}

	/// Forgets the user; the server address stays so signing back in starts from it.
	public func clear() {
		settings.set(nil, for: Key.userID)
		settings.set(nil, for: Key.userName)
		secrets.set(nil, for: Key.token)
	}

	public var lastServerAddress: String? { settings.string(Key.url) }

	/// Stable id for this install, sent to Jellyfin as the device id.
	public var deviceID: String {
		if let id = settings.string(Key.deviceID) { return id }
		let id = UUID().uuidString
		settings.set(id, for: Key.deviceID)
		return id
	}

	/// Last remote-control target, so "Play on TV" goes straight to the same TV next time.
	public var lastTargetDeviceID: String? {
		get { settings.string(Key.target) }
		set { settings.set(newValue, for: Key.target) }
	}

	private enum Key {
		static let url = "server_url"
		static let serverName = "server_name"
		static let userID = "user_id"
		static let userName = "user_name"
		static let token = "access_token"
		static let deviceID = "device_id"
		static let target = "remote_target_device"
	}
}
