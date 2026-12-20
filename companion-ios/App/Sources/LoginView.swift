import ErgRemoteKit
import SwiftUI

struct LoginView: View {
	@Environment(AppModel.self) private var model
	@State private var server: FoundServer?

	var body: some View {
		ScrollView {
			VStack(spacing: 16) {
				Text("Erg Remote")
					.font(.largeTitle.bold())
					.foregroundStyle(Gruvbox.yellow)
					.padding(.top, 48)
				Text("Browse your Jellyfin library, control Erg on your TV, and request titles through Seerr.")
					.font(.subheadline)
					.foregroundStyle(Gruvbox.fg4)
					.multilineTextAlignment(.center)
					.padding(.bottom, 24)

				if let server {
					VStack(spacing: 4) {
						Text(server.name).font(.title2)
						Text(server.url.absoluteString).font(.caption).foregroundStyle(Gruvbox.fg4)
						Button("Change server") { self.server = nil }.font(.callout)
					}
					SignInStep(server: server)
				} else {
					ServerStep { server = $0 }
				}
			}
			.padding(24)
		}
		.scrollDismissesKeyboard(.interactively)
	}
}

private struct ServerStep: View {
	@Environment(AppModel.self) private var model
	let onFound: (FoundServer) -> Void
	@State private var address = ""
	@State private var busy = false
	@State private var error: String?

	var body: some View {
		VStack(alignment: .leading, spacing: 12) {
			TextField("jellyfin.local:8096", text: $address)
				.textContentType(.URL)
				.keyboardType(.URL)
				.textInputAutocapitalization(.never)
				.autocorrectionDisabled()
				.submitLabel(.go)
				.onSubmit(connect)
				.padding(12)
				.background(Gruvbox.bg1, in: RoundedRectangle(cornerRadius: 10))
			Text(error ?? "The address you use for Jellyfin in a browser")
				.font(.caption)
				.foregroundStyle(error == nil ? Gruvbox.fg4 : Gruvbox.red)
			Button(action: connect) {
				Group {
					if busy { ProgressView() } else { Text("Connect") }
				}
				.frame(maxWidth: .infinity)
			}
			.buttonStyle(.borderedProminent)
			.controlSize(.large)
			.disabled(busy || address.trimmingCharacters(in: .whitespaces).isEmpty)
		}
		.onAppear { if address.isEmpty { address = model.jellyfin.store.lastServerAddress ?? "" } }
	}

	private func connect() {
		guard !busy, !address.isEmpty else { return }
		busy = true
		error = nil
		Task {
			do {
				onFound(try await model.jellyfin.findServer(address))
			} catch {
				self.error = error.localizedDescription
			}
			busy = false
		}
	}
}

private struct SignInStep: View {
	let server: FoundServer
	@State private var method = 0

	var body: some View {
		VStack(spacing: 24) {
			Picker("Method", selection: $method) {
				Text("Quick Connect").tag(0)
				Text("Password").tag(1)
			}
			.pickerStyle(.segmented)
			if method == 0 {
				QuickConnectView(server: server) { method = 1 }
			} else {
				PasswordView(server: server)
			}
		}
	}
}

/// Same flow as Erg's Quick Connect screen: get a code, poll until it's approved elsewhere, then sign in.
private struct QuickConnectView: View {
	@Environment(AppModel.self) private var model
	let server: FoundServer
	let usePassword: () -> Void
	@State private var code: String?
	@State private var error: String?
	@State private var attempt = 0

	var body: some View {
		VStack(spacing: 12) {
			if let error {
				Text(error).foregroundStyle(Gruvbox.red).multilineTextAlignment(.center)
				Button("Try again") { attempt += 1 }.buttonStyle(.borderedProminent)
				Button("Use password instead", action: usePassword)
			} else if let code {
				Text(code.spacedInThrees)
					.font(.system(size: 40, weight: .medium, design: .monospaced))
					.foregroundStyle(Gruvbox.yellow)
				Text("Approve this code from a device that is already signed in: in Jellyfin's web or mobile app open your profile, then Quick Connect, and enter the code.")
					.font(.callout)
					.foregroundStyle(Gruvbox.fg4)
					.multilineTextAlignment(.center)
				Label("Waiting for approval…", systemImage: "hourglass").font(.caption)
			} else {
				ProgressView()
			}
		}
		.task(id: attempt) { await run() }
	}

	private func run() async {
		code = nil
		error = nil
		do {
			let start = try await model.jellyfin.quickConnectInitiate(server)
			code = start.code
			while !Task.isCancelled {
				try await Task.sleep(for: .seconds(3))
				if try await model.jellyfin.quickConnectApproved(server, secret: start.secret) {
					try await model.jellyfin.signIn(server, quickConnectSecret: start.secret)
					model.didSignIn()
					return
				}
			}
		} catch is CancellationError {
		} catch {
			self.error = error.localizedDescription
		}
	}
}

private struct PasswordView: View {
	@Environment(AppModel.self) private var model
	let server: FoundServer
	@State private var username = ""
	@State private var password = ""
	@State private var busy = false
	@State private var error: String?

	var body: some View {
		VStack(alignment: .leading, spacing: 12) {
			TextField("Username", text: $username)
				.textContentType(.username)
				.textInputAutocapitalization(.never)
				.autocorrectionDisabled()
				.padding(12)
				.background(Gruvbox.bg1, in: RoundedRectangle(cornerRadius: 10))
			SecureField("Password", text: $password)
				.textContentType(.password)
				.submitLabel(.go)
				.onSubmit(signIn)
				.padding(12)
				.background(Gruvbox.bg1, in: RoundedRectangle(cornerRadius: 10))
			if let error { Text(error).font(.caption).foregroundStyle(Gruvbox.red) }
			Button(action: signIn) {
				Group {
					if busy { ProgressView() } else { Text("Sign in") }
				}
				.frame(maxWidth: .infinity)
			}
			.buttonStyle(.borderedProminent)
			.controlSize(.large)
			.disabled(busy || username.isEmpty)
		}
	}

	private func signIn() {
		guard !busy, !username.isEmpty else { return }
		busy = true
		error = nil
		Task {
			do {
				try await model.jellyfin.signIn(server, username: username.trimmingCharacters(in: .whitespaces), password: password)
				model.didSignIn()
			} catch {
				self.error = error.localizedDescription
				busy = false
			}
		}
	}
}

extension String {
	/// "123456" → "123 456"
	var spacedInThrees: String {
		stride(from: 0, to: count, by: 3).map { start in
			let from = index(startIndex, offsetBy: start)
			let to = index(from, offsetBy: 3, limitedBy: endIndex) ?? endIndex
			return String(self[from ..< to])
		}.joined(separator: " ")
	}
}
