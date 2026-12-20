import ErgRemoteKit
import JellyfinAPI
import SwiftUI

struct RemoteView: View {
	@Environment(AppModel.self) private var model
	@Environment(\.scenePhase) private var scenePhase
	@State private var sessions: [SessionInfoDto]?
	@State private var error: String?
	@State private var fetchedAt = Date()
	@State private var targetDeviceID: String?
	@State private var refresh = 0

	private var target: SessionInfoDto? {
		guard let sessions else { return nil }
		return sessions.first { $0.deviceID == targetDeviceID } ?? (sessions.count == 1 ? sessions[0] : nil)
	}

	var body: some View {
		Group {
			if sessions == nil, let error {
				ErrorView(message: error) { refresh += 1 }
			} else if let sessions, sessions.isEmpty {
				ErrorView(
					message: "No TV found.\n\nOpen Erg on your TV, signed in to the same server as the same user. Erg only listens for commands while it's on screen.",
					retry: { refresh += 1 }
				)
			} else if let sessions, let target {
				RemoteControls(session: target, fetchedAt: fetchedAt) { refresh += 1 }
					.toolbar {
						if sessions.count > 1 {
							ToolbarItem(placement: .topBarTrailing) {
								Menu {
									ForEach(sessions, id: \.id) { session in
										Button(session.displayName) { select(session) }
									}
								} label: { Image(systemName: "tv") }
							}
						}
					}
			} else if let sessions {
				List(sessions, id: \.id) { session in
					Button { select(session) } label: { SessionRow(session: session, selected: false) }
						.listRowBackground(Gruvbox.bg0)
				}
				.listStyle(.plain)
				.gruvboxBackground()
			} else {
				ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
			}
		}
		.background(Gruvbox.bg0)
		.navigationTitle(target?.displayName ?? "Remote")
		.navigationBarTitleDisplayMode(.inline)
		.onAppear { targetDeviceID = model.remote.targetDeviceID }
		// Poll while the tab is visible and the app is active; .task restarts when either changes
		.task(id: PollKey(active: scenePhase == .active, refresh: refresh)) {
			guard scenePhase == .active else { return }
			while !Task.isCancelled {
				do {
					sessions = try await model.remote.sessions()
					fetchedAt = Date()
					error = nil
				} catch is CancellationError {
					return
				} catch {
					self.error = error.localizedDescription
				}
				try? await Task.sleep(for: .seconds(2))
			}
		}
	}

	private struct PollKey: Equatable {
		var active: Bool
		var refresh: Int
	}

	private func select(_ session: SessionInfoDto) {
		model.remote.targetDeviceID = session.deviceID
		targetDeviceID = session.deviceID
	}
}

private struct RemoteControls: View {
	@Environment(AppModel.self) private var model
	let session: SessionInfoDto
	let fetchedAt: Date
	let changed: () -> Void
	@State private var dragging: Double?

	private var sessionID: String { session.id ?? "" }
	private var item: BaseItemDto? { session.nowPlayingItem }
	private var paused: Bool { session.playState?.isPaused == true }

	var body: some View {
		ScrollView {
			VStack(spacing: 16) {
				if let item {
					RemoteImage(url: model.library.imageURL(item, maxWidth: 600))
						.frame(width: 200, height: 300)
						.clipShape(RoundedRectangle(cornerRadius: 12))
					VStack(spacing: 4) {
						Text(item.title).font(.title3.bold()).multilineTextAlignment(.center)
						if let subtitle = item.subtitle { Text(subtitle).font(.subheadline).foregroundStyle(Gruvbox.fg4) }
					}
					seekBar(item)
				} else {
					Text("Nothing is playing on \(session.displayName). Pick something in Home or Search and tap \"Play on TV\".")
						.multilineTextAlignment(.center)
						.padding(24)
						.frame(maxWidth: .infinity)
						.background(Gruvbox.bg1, in: RoundedRectangle(cornerRadius: 12))
				}

				HStack {
					control("backward.end.fill", "Previous") { try await model.remote.playstate(sessionID: sessionID, .previousTrack) }
					control("gobackward", "Rewind") { try await model.remote.playstate(sessionID: sessionID, .rewind) }
					// PlayPause toggles in both of Erg's players; Pause/Unpause both toggle in its video player (see README)
					Button { send { try await model.remote.playstate(sessionID: sessionID, .playPause) } } label: {
						Image(systemName: paused || item == nil ? "play.circle.fill" : "pause.circle.fill")
							.font(.system(size: 64))
					}
					.accessibilityLabel(paused ? "Play" : "Pause")
					control("goforward", "Fast forward") { try await model.remote.playstate(sessionID: sessionID, .fastForward) }
					control("forward.end.fill", "Next") { try await model.remote.playstate(sessionID: sessionID, .nextTrack) }
				}

				Button(role: .destructive) { send { try await model.remote.playstate(sessionID: sessionID, .stop) } } label: {
					Label("Stop", systemImage: "stop.fill")
				}
				.buttonStyle(.bordered)
				.disabled(item == nil)

				// Erg only advertises volume commands when the TV's volume isn't fixed (most HDMI boxes have fixed volume)
				if session.supports(.volumeUp) {
					HStack(spacing: 20) {
						control("speaker.slash.fill", "Mute") { try await model.remote.command(sessionID: sessionID, .toggleMute) }
						control("speaker.wave.1.fill", "Volume down") { try await model.remote.command(sessionID: sessionID, .volumeDown) }
						Text(session.playState?.volumeLevel.map { "\($0)%" } ?? "").frame(width: 48)
						control("speaker.wave.3.fill", "Volume up") { try await model.remote.command(sessionID: sessionID, .volumeUp) }
					}
				}
			}
			.padding()
		}
	}

	@ViewBuilder private func seekBar(_ item: BaseItemDto) -> some View {
		let duration = max(seconds(fromTicks: item.runTimeTicks), 1)
		TimelineView(.periodic(from: .now, by: 0.5)) { context in
			// Between polls, move the position along by wall-clock time while playing
			let reported = seconds(fromTicks: session.playState?.positionTicks)
			let estimated = paused ? reported : reported + min(max(context.date.timeIntervalSince(fetchedAt), 0), 4)
			let shown = dragging ?? min(estimated, duration)
			VStack(spacing: 4) {
				Slider(
					value: Binding(get: { shown }, set: { dragging = $0 }),
					in: 0 ... duration,
					onEditingChanged: { editing in
						if !editing, let target = dragging {
							send { try await model.remote.seek(sessionID: sessionID, seconds: target) }
							dragging = nil
						}
					}
				)
				.disabled(session.playState?.canSeek == false || item.runTimeTicks == nil)
				HStack {
					Text(formatDuration(shown))
					Spacer()
					Text("-" + formatDuration(duration - shown))
				}
				.font(.caption.monospacedDigit())
				.foregroundStyle(Gruvbox.fg4)
			}
		}
	}

	private func control(_ symbol: String, _ label: String, _ action: @escaping @MainActor () async throws -> Void) -> some View {
		Button { send(action) } label: {
			Image(systemName: symbol).font(.title2).frame(width: 48, height: 48)
		}
		.accessibilityLabel(label)
	}

	private func send(_ action: @escaping @MainActor () async throws -> Void) {
		model.perform {
			try await action()
			// Erg reports its new state right after a command; refresh sooner than the next poll
			try await Task.sleep(for: .milliseconds(400))
			changed()
		}
	}
}

struct SessionRow: View {
	let session: SessionInfoDto
	let selected: Bool

	var body: some View {
		HStack(spacing: 16) {
			Image(systemName: "tv").foregroundStyle(session.isLikelyErg ? Gruvbox.yellow : Gruvbox.fg4)
			VStack(alignment: .leading, spacing: 2) {
				Text(session.displayName).foregroundStyle(Gruvbox.fg)
				Text(session.nowPlayingItem.map { "Playing \($0.title)" } ?? [session.userName, session.applicationVersion.map { "v\($0)" }].compactMap { $0 }.joined(separator: " · "))
					.font(.caption)
					.foregroundStyle(Gruvbox.fg4)
			}
			Spacer()
			if selected { Image(systemName: "checkmark.circle.fill").foregroundStyle(Gruvbox.aqua) }
		}
		.contentShape(Rectangle())
	}
}

struct TVPickerSheet: View {
	@Environment(AppModel.self) private var model
	@Environment(\.dismiss) private var dismiss
	let picker: TVPicker

	var body: some View {
		NavigationStack {
			Group {
				if picker.sessions.isEmpty {
					ContentUnavailableView(
						"No TV available",
						systemImage: "tv.slash",
						description: Text("Open Erg on your TV, signed in as the same user, and try again.")
					)
				} else {
					List(picker.sessions, id: \.id) { session in
						Button {
							dismiss()
							Task { await model.run(picker.action, on: session) }
						} label: {
							SessionRow(session: session, selected: session.deviceID == model.remote.targetDeviceID)
						}
						.listRowBackground(Gruvbox.bg0)
					}
					.listStyle(.plain)
				}
			}
			.gruvboxBackground()
			.navigationTitle("Choose a TV")
			.navigationBarTitleDisplayMode(.inline)
			.toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
		}
	}
}
