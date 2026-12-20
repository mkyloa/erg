import Foundation
#if canImport(Security)
import Security
#endif

/// String key-value storage. `UserDefaultsStore` for settings, `KeychainStore` for tokens and cookies.
public protocol KeyValueStore: AnyObject, Sendable {
	func string(_ key: String) -> String?
	func set(_ value: String?, for key: String)
}

public final class UserDefaultsStore: KeyValueStore, @unchecked Sendable {
	private let defaults: UserDefaults
	private let prefix: String

	public init(defaults: UserDefaults = .standard, prefix: String = "erg.") {
		self.defaults = defaults
		self.prefix = prefix
	}

	public func string(_ key: String) -> String? { defaults.string(forKey: prefix + key) }

	public func set(_ value: String?, for key: String) {
		if let value { defaults.set(value, forKey: prefix + key) } else { defaults.removeObject(forKey: prefix + key) }
	}
}

/// In-memory store, for tests and previews.
public final class MemoryStore: KeyValueStore, @unchecked Sendable {
	private let lock = NSLock()
	private var values: [String: String] = [:]

	public init() {}

	public func string(_ key: String) -> String? { lock.withLock { values[key] } }
	public func set(_ value: String?, for key: String) { lock.withLock { values[key] = value } }
}

#if canImport(Security)
/// Generic-password Keychain items, readable after the first unlock (so background refreshes work).
public final class KeychainStore: KeyValueStore, @unchecked Sendable {
	private let service: String

	public init(service: String = "dev.erg.remote") {
		self.service = service
	}

	private func query(_ key: String) -> [String: Any] {
		[kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: key]
	}

	public func string(_ key: String) -> String? {
		var q = query(key)
		q[kSecReturnData as String] = true
		q[kSecMatchLimit as String] = kSecMatchLimitOne
		var result: AnyObject?
		guard SecItemCopyMatching(q as CFDictionary, &result) == errSecSuccess, let data = result as? Data else { return nil }
		return String(data: data, encoding: .utf8)
	}

	public func set(_ value: String?, for key: String) {
		SecItemDelete(query(key) as CFDictionary)
		guard let value else { return }
		var q = query(key)
		q[kSecValueData as String] = Data(value.utf8)
		q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
		SecItemAdd(q as CFDictionary, nil)
	}
}
#endif
