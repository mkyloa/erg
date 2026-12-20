import ErgRemoteKit
import JellyfinAPI
import SwiftUI

enum Route: Hashable {
	case items(id: String, title: String)
	case item(id: String)
	case seerr(tmdbID: Int, isMovie: Bool)
	case account

	/// Folders open as a grid, everything else as a details page.
	init(_ item: BaseItemDto) {
		let id = item.id ?? ""
		self = item.isBrowsable ? .items(id: id, title: item.name ?? "") : .item(id: id)
	}
}

enum AppTab: Hashable { case home, search, remote, discover }

struct MainTabView: View {
	@Environment(AppModel.self) private var model
	@State private var tab: AppTab = .home

	var body: some View {
		@Bindable var model = model
		TabView(selection: $tab) {
			TabStack { HomeView() }
				.tabItem { Label("Home", systemImage: "house") }
				.tag(AppTab.home)
			TabStack { SearchView() }
				.tabItem { Label("Search", systemImage: "magnifyingglass") }
				.tag(AppTab.search)
			TabStack { RemoteView() }
				.tabItem { Label("Remote", systemImage: "appletvremote.gen4") }
				.tag(AppTab.remote)
			TabStack { DiscoverView() }
				.tabItem { Label("Discover", systemImage: "safari") }
				.tag(AppTab.discover)
		}
		.id(model.sessionGeneration)
		.sheet(item: $model.tvPicker) { picker in
			TVPickerSheet(picker: picker)
				.presentationDetents([.medium, .large])
		}
	}
}

/// A tab's navigation stack with every app destination registered.
struct TabStack<Root: View>: View {
	@ViewBuilder let root: () -> Root

	var body: some View {
		NavigationStack {
			root()
				.navigationDestination(for: Route.self) { route in
					switch route {
					case let .items(id, title): LibraryGridView(parentID: id, title: title)
					case let .item(id): ItemView(itemID: id)
					case let .seerr(tmdbID, isMovie): SeerrDetailView(tmdbID: tmdbID, isMovie: isMovie)
					case .account: AccountView()
					}
				}
		}
	}
}
