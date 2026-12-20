import Foundation
import JellyfinAPI

/// Jellyfin positions are in ticks of 100 ns.
public let ticksPerSecond = 10_000_000

/// Remote control through Jellyfin's session endpoints. The server relays each call to the TV over
/// its websocket, which is how Erg receives them (SocketHandler and PlaySessionSocketService).
public final class RemoteService: Sendable {
	private let jellyfin: JellyfinService

	public init(jellyfin: JellyfinService) {
		self.jellyfin = jellyfin
	}

	/// Device id of the chosen TV. Device ids survive restarts; session ids don't.
	public var targetDeviceID: String? {
		get { jellyfin.store.lastTargetDeviceID }
		set { jellyfin.store.lastTargetDeviceID = newValue }
	}

	/// Sessions this user may control that accept remote commands, excluding this phone.
	public func sessions() async throws -> [SessionInfoDto] {
		let parameters = Paths.GetSessionsParameters(controllableByUserID: jellyfin.account?.userID, activeWithinSeconds: 960)
		let own = jellyfin.deviceID
		return try await jellyfin.client().send(Paths.getSessions(parameters: parameters)).value
			.filter { $0.isSupportsRemoteControl == true && $0.deviceID != own }
			.sorted { lhs, rhs in
				if (lhs.nowPlayingItem != nil) != (rhs.nowPlayingItem != nil) { return lhs.nowPlayingItem != nil }
				return (lhs.lastActivityDate ?? .distantPast) > (rhs.lastActivityDate ?? .distantPast)
			}
	}

	public func play(sessionID: String, itemIDs: [String], command: PlayCommand = .playNow, startPositionTicks: Int? = nil, startIndex: Int? = nil) async throws {
		let parameters = Paths.PlayParameters(playCommand: command, itemIDs: itemIDs, startPositionTicks: startPositionTicks, startIndex: startIndex)
		try await jellyfin.client().send(Paths.play(sessionID: sessionID, parameters: parameters))
	}

	public func playstate(sessionID: String, _ command: PlaystateCommand, seekPositionTicks: Int? = nil) async throws {
		let request = Paths.sendPlaystateCommand(
			sessionID: sessionID,
			command: command.rawValue,
			seekPositionTicks: seekPositionTicks,
			controllingUserID: jellyfin.account?.userID
		)
		try await jellyfin.client().send(request)
	}

	public func seek(sessionID: String, seconds: Double) async throws {
		try await playstate(sessionID: sessionID, .seek, seekPositionTicks: Int(seconds * Double(ticksPerSecond)))
	}

	public func command(sessionID: String, _ type: GeneralCommandType, arguments: [String: String] = [:]) async throws {
		let client = try jellyfin.client()
		if arguments.isEmpty {
			try await client.send(Paths.sendGeneralCommand(sessionID: sessionID, command: type.rawValue))
		} else {
			let body = GeneralCommand(arguments: arguments, controllingUserID: jellyfin.account?.userID, name: type)
			try await client.send(Paths.sendFullGeneralCommand(sessionID: sessionID, body))
		}
	}

	public func setVolume(sessionID: String, percent: Int) async throws {
		try await command(sessionID: sessionID, .setVolume, arguments: ["Volume": String(min(max(percent, 0), 100))])
	}

	/// Opens an item's details on the TV (Erg ignores this while something is playing).
	public func showOnTV(sessionID: String, item: BaseItemDto) async throws {
		guard let id = item.id, let kind = item.type else { return }
		try await command(sessionID: sessionID, .displayContent, arguments: ["ItemId": id, "ItemType": kind.rawValue, "ItemName": item.name ?? ""])
	}
}

public extension SessionInfoDto {
	func supports(_ command: GeneralCommandType) -> Bool { supportedCommands?.contains(command) ?? false }

	var displayName: String {
		let device = deviceName ?? client ?? "Unknown device"
		if let client, !client.isEmpty, client != device { return "\(device) · \(client)" }
		return device
	}

	/// Erg keeps the upstream client name, "Jellyfin for Android TV".
	var isLikelyErg: Bool { client?.localizedCaseInsensitiveContains("Android TV") ?? false }
}
