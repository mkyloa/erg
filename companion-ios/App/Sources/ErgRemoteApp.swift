import SwiftUI

@main
struct ErgRemoteApp: App {
	@State private var model = AppModel()

	var body: some Scene {
		WindowGroup {
			RootView()
				.environment(model)
				.preferredColorScheme(.dark)
				.tint(Gruvbox.yellow)
		}
	}
}

struct RootView: View {
	@Environment(AppModel.self) private var model

	var body: some View {
		ZStack {
			Gruvbox.bg0.ignoresSafeArea()
			if model.account == nil {
				LoginView()
			} else {
				MainTabView()
			}
		}
		.overlay(alignment: .bottom) { ToastView() }
	}
}
