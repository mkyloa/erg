import ErgRemoteKit
import JellyfinAPI
import SwiftUI

struct HomeView: View {
	@Environment(AppModel.self) private var model
	@State private var state: Loadable<HomeData> = .loading

	struct HomeData {
		var resume: [BaseItemDto]
		var nextUp: [BaseItemDto]
		var libraries: [BaseItemDto]
	}

	var body: some View {
		LoadableView(state: state, retry: { Task { await load() } }) { data in
			ScrollView {
				VStack(spacing: 8) {
					if !data.resume.isEmpty { ItemRow(title: "Continue watching", items: data.resume, wide: true) }
					if !data.nextUp.isEmpty { ItemRow(title: "Next up", items: data.nextUp, wide: true) }
					ItemRow(title: "Libraries", items: data.libraries, wide: true)
				}
				.padding(.bottom)
			}
			.refreshable { await load() }
		}
		.background(Gruvbox.bg0)
		.navigationTitle(model.account?.serverName ?? "Home")
		.toolbar {
			ToolbarItem(placement: .topBarTrailing) {
				NavigationLink(value: Route.account) { Image(systemName: "person.crop.circle") }
			}
		}
		.task { if state.value == nil { await load() } }
	}

	private func load() async {
		let library = model.library
		async let resume = try? library.resume()
		async let nextUp = try? library.nextUp()
		do {
			let libraries = try await library.libraries()
			state = .loaded(HomeData(resume: await resume ?? [], nextUp: await nextUp ?? [], libraries: libraries))
		} catch {
			if state.value == nil { state = .failed(error.localizedDescription) }
		}
	}
}

/// Children of a folder, loaded a page at a time as the grid scrolls.
struct LibraryGridView: View {
	@Environment(AppModel.self) private var model
	let parentID: String
	let title: String
	@State private var parent: BaseItemDto?
	@State private var items: [BaseItemDto] = []
	@State private var total: Int?
	@State private var loading = false
	@State private var error: String?

	private var hasMore: Bool { total.map { items.count < $0 } ?? true }

	var body: some View {
		Group {
			if items.isEmpty, let error {
				ErrorView(message: error) { Task { await loadMore() } }
			} else if items.isEmpty, loading || total == nil {
				ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
			} else if items.isEmpty {
				ContentUnavailableView("Nothing here", systemImage: "tray")
			} else {
				ScrollView {
					LazyVGrid(columns: [GridItem(.adaptive(minimum: 105), spacing: 12)], spacing: 16) {
						ForEach(items, id: \.id) { item in
							NavigationLink(value: Route(item)) {
								PosterCard(
									title: item.title,
									subtitle: item.subtitle,
									imageURL: model.library.imageURL(item, maxWidth: 300),
									aspectRatio: parent?.collectionType == .music ? 1 : 2.0 / 3.0,
									progress: item.watchProgress,
									badge: item.userData?.unplayedItemCount.flatMap { $0 > 0 ? "\($0)" : nil }
								)
							}
							.buttonStyle(.plain)
							.onAppear { if item.id == items.last?.id { Task { await loadMore() } } }
						}
					}
					.padding()
					if loading { ProgressView().padding() }
				}
			}
		}
		.background(Gruvbox.bg0)
		.navigationTitle(title)
		.navigationBarTitleDisplayMode(.inline)
		.task { if items.isEmpty { await loadMore() } }
	}

	private func loadMore() async {
		guard !loading, hasMore else { return }
		loading = true
		error = nil
		do {
			let folder: BaseItemDto
			if let parent { folder = parent } else {
				folder = try await model.library.item(parentID)
				parent = folder
			}
			let page = try await model.library.children(of: folder, startIndex: items.count)
			items += page.items
			total = page.items.isEmpty ? items.count : page.total
		} catch {
			self.error = error.localizedDescription
		}
		loading = false
	}
}

struct SearchView: View {
	@Environment(AppModel.self) private var model
	@State private var query = ""
	@State private var results: [BaseItemDto]?
	@State private var error: String?

	var body: some View {
		Group {
			if let error {
				ErrorView(message: error)
			} else if let results, results.isEmpty {
				ContentUnavailableView.search(text: query)
			} else if let results {
				List(results, id: \.id) { item in
					NavigationLink(value: Route(item)) { ItemListRow(item: item) }
						.listRowBackground(Gruvbox.bg0)
				}
				.listStyle(.plain)
				.gruvboxBackground()
			} else {
				ContentUnavailableView("Search your library", systemImage: "magnifyingglass", description: Text("Movies, shows, episodes and music"))
			}
		}
		.background(Gruvbox.bg0)
		.navigationTitle("Search")
		.searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Movies, shows, music")
		.task(id: query) {
			let text = query.trimmingCharacters(in: .whitespaces)
			guard text.count >= 2 else {
				results = nil
				error = nil
				return
			}
			try? await Task.sleep(for: .milliseconds(350))
			guard !Task.isCancelled else { return }
			do {
				results = try await model.library.search(text)
				error = nil
			} catch is CancellationError {
			} catch {
				self.error = error.localizedDescription
			}
		}
	}
}

/// Thumbnail, title and kind; used for search results and seasons.
struct ItemListRow: View {
	@Environment(AppModel.self) private var model
	let item: BaseItemDto

	var body: some View {
		HStack(spacing: 12) {
			RemoteImage(url: model.library.imageURL(item, maxWidth: 200))
				.frame(width: 56, height: 84)
				.clipShape(RoundedRectangle(cornerRadius: 6))
			VStack(alignment: .leading, spacing: 2) {
				Text(item.title).foregroundStyle(Gruvbox.fg).lineLimit(1)
				Text([item.kindLabel, item.subtitle].compactMap { $0 }.joined(separator: " · "))
					.font(.caption)
					.foregroundStyle(Gruvbox.fg4)
					.lineLimit(1)
			}
		}
	}
}
