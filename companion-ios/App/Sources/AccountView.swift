import ErgRemoteKit
import SwiftUI

struct AccountView: View {
	@Environment(AppModel.self) private var model

	var body: some View {
		List {
			Section("Jellyfin") {
				LabeledContent("User", value: model.account?.userName ?? "")
				LabeledContent("Server", value: model.account?.serverName ?? "")
				Text(model.account?.serverURL.absoluteString ?? "").font(.caption).foregroundStyle(Gruvbox.fg4)
				Button("Sign out", role: .destructive) { Task { await model.signOut() } }
			}
			.listRowBackground(Gruvbox.bg1)

			Section("Seerr") {
				if model.seerrSignedIn {
					LabeledContent("Signed in as", value: model.seerrUser?.name ?? "…")
					Text(model.seerr.serverURL ?? "").font(.caption).foregroundStyle(Gruvbox.fg4)
					Button("Sign out of Seerr", role: .destructive) { Task { await model.seerrSignOut() } }
				} else {
					SeerrSetupView().listRowInsets(EdgeInsets())
				}
			}
			.listRowBackground(Gruvbox.bg1)

			Section {
				LabeledContent("Erg Remote", value: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")
			} footer: {
				Text("Companion for the Erg Android TV app.")
			}
			.listRowBackground(Gruvbox.bg1)
		}
		.gruvboxBackground()
		.navigationTitle("Account")
		.task { await model.refreshSeerrUser() }
	}
}
