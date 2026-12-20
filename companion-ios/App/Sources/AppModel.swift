import ErgRemoteKit
import JellyfinAPI
import Observation
import SwiftUI
import UIKit

/// Something to send to a TV. Runs right away on the last-used TV when it's online, otherwise after the
/// user picks one.
struct TVAction: Identifiable {
	let id = UUID()
	var forcePicker = false
	var run: @MainActor (SessionInfoDto) async throws -> String
}

/// Pending TV choice shown as a sheet.
struct TVPicker: Identifiable {
	let id = UUID()
	var sessions: [SessionInfoDto]
	var action: TVAction
}

@MainActor
@Observable
final class AppModel {
	let jellyfin: JellyfinService
	let library: LibraryService
	let remote: RemoteService
	let seerr: SeerrClient

	private(set) var account: Account?
	private(set) var seerrUser: SeerrUser?
	var toast: String?
	var tvPicker: TVPicker?
	/// Bumped on sign-in/out so tabs drop their navigation state.
	private(set) var sessionGeneration = 0

	init() {
		let settings = UserDefaultsStore()
		let secrets = KeychainStore()
		let identity = AppIdentity(
			version: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0.1.0",
			deviceName: UIDevice.current.name
		)
		jellyfin = JellyfinService(identity: identity, store: AccountStore(settings: settings, secrets: secrets))
		library = LibraryService(jellyfin: jellyfin)
		remote = RemoteService(jellyfin: jellyfin)
		seerr = SeerrClient(settings: settings, secrets: secrets, jellyfin: jellyfin)
		account = jellyfin.account
	}

	// MARK: Account

	func didSignIn() {
		account = jellyfin.account
		sessionGeneration += 1
	}

	func signOut() async {
		await seerr.signOut()
		await jellyfin.signOut()
		account = nil
		seerrUser = nil
		sessionGeneration += 1
	}

	// MARK: Seerr

	var seerrSignedIn: Bool { seerrUser != nil || seerr.hasSession }

	func refreshSeerrUser() async {
		seerrUser = try? await seerr.refreshUser()
	}

	func setSeerrUser(_ user: SeerrUser) {
		seerrUser = user
	}

	func seerrSignOut() async {
		await seerr.signOut()
		seerrUser = nil
	}

	// MARK: Feedback

	func show(_ message: String) {
		toast = message
		let shown = message
		Task {
			try? await Task.sleep(for: .seconds(3))
			if toast == shown { toast = nil }
		}
	}

	/// Runs a one-off action and reports failures (and optionally success) in the toast.
	func perform(success: String? = nil, _ block: @escaping @MainActor () async throws -> Void) {
		Task {
			do {
				try await block()
				if let success { show(success) }
			} catch is CancellationError {
			} catch {
				show(error.localizedDescription)
			}
		}
	}

	// MARK: TVs

	func sendToTV(_ action: TVAction) {
		Task {
			do {
				let sessions = try await remote.sessions()
				if !action.forcePicker {
					if let target = sessions.first(where: { $0.deviceID == remote.targetDeviceID }) ?? (sessions.count == 1 ? sessions[0] : nil) {
						await run(action, on: target)
						return
					}
				}
				tvPicker = TVPicker(sessions: sessions, action: action)
			} catch {
				show(error.localizedDescription)
			}
		}
	}

	func run(_ action: TVAction, on session: SessionInfoDto) async {
		remote.targetDeviceID = session.deviceID
		do {
			show(try await action.run(session))
		} catch {
			show(error.localizedDescription)
		}
	}
}
