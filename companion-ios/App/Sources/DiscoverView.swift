import ErgRemoteKit
import SwiftUI

struct DiscoverView: View {
	@Environment(AppModel.self) private var model

	var body: some View {
		Group {
			if model.seerrSignedIn {
				SeerrBrowse()
			} else {
				ScrollView { SeerrSetupView() }
			}
		}
		.background(Gruvbox.bg0)
		.navigationTitle("Discover")
	}
}

private struct SeerrBrowse: View {
	@Environment(AppModel.self) private var model
	@State private var rows: Loadable<[DiscoverRow]> = .loading
	@State private var query = ""
	@State private var results: [SeerrResult]?
	@State private var searchError: String?

	struct DiscoverRow: Identifiable {
		var id: String { title }
		var title: String
		var results: [SeerrResult]
	}

	var body: some View {
		Group {
			if let results {
				if results.isEmpty {
					ContentUnavailableView.search(text: query)
				} else {
					ScrollView {
						LazyVGrid(columns: [GridItem(.adaptive(minimum: 105), spacing: 12)], spacing: 16) {
							ForEach(results, id: \.key) { SeerrCard(result: $0) }
						}
						.padding()
					}
				}
			} else if let searchError, !query.isEmpty {
				ErrorView(message: searchError)
			} else {
				LoadableView(state: rows, retry: { Task { await loadRows() } }) { rows in
					ScrollView {
						VStack(alignment: .leading, spacing: 8) {
							ForEach(rows) { row in
								SectionHeader(title: row.title)
								ScrollView(.horizontal, showsIndicators: false) {
									LazyHStack(alignment: .top, spacing: 12) {
										ForEach(row.results, id: \.key) { SeerrCard(result: $0).frame(width: 120) }
									}
									.padding(.horizontal)
								}
							}
						}
						.padding(.bottom)
					}
					.refreshable { await loadRows() }
				}
			}
		}
		.searchable(text: $query, prompt: "Search movies and shows to request")
		.task {
			await model.refreshSeerrUser()
			if rows.value == nil { await loadRows() }
		}
		.task(id: query) {
			let text = query.trimmingCharacters(in: .whitespaces)
			guard text.count >= 2 else {
				results = nil
				return
			}
			try? await Task.sleep(for: .milliseconds(400))
			guard !Task.isCancelled else { return }
			do {
				results = (try await model.seerr.search(text).results ?? []).filter { !$0.isPerson }
				searchError = nil
			} catch is CancellationError {
			} catch {
				searchError = error.localizedDescription
			}
		}
	}

	/// Same rows as Erg's Seerr screen; a failing row is left out instead of failing the page.
	private func loadRows() async {
		let seerr = model.seerr
		let sources: [(String, @Sendable () async throws -> SeerrPage)] = [
			("Trending", { try await seerr.trending() }),
			("Popular movies", { try await seerr.popularMovies() }),
			("Popular shows", { try await seerr.popularTV() }),
			("Upcoming movies", { try await seerr.upcomingMovies() }),
			("Upcoming shows", { try await seerr.upcomingTV() }),
		]
		var loaded: [DiscoverRow] = []
		var firstError: Error?
		await withTaskGroup(of: (Int, Result<SeerrPage, Error>).self) { group in
			for (index, source) in sources.enumerated() {
				let load = source.1
				group.addTask {
					do { return (index, .success(try await load())) } catch { return (index, .failure(error)) }
				}
			}
			var pages: [Int: SeerrPage] = [:]
			for await (index, result) in group {
				switch result {
				case let .success(page): pages[index] = page
				case let .failure(error): firstError = firstError ?? error
				}
			}
			for (index, source) in sources.enumerated() {
				let items = (pages[index]?.results ?? []).filter { !$0.isPerson }
				if !items.isEmpty { loaded.append(DiscoverRow(title: source.0, results: items)) }
			}
		}
		if !loaded.isEmpty {
			rows = .loaded(loaded)
		} else if rows.value == nil {
			rows = .failed(firstError?.localizedDescription ?? "Seerr returned nothing")
		}
	}
}

private struct SeerrCard: View {
	let result: SeerrResult

	var body: some View {
		NavigationLink(value: Route.seerr(tmdbID: result.id, isMovie: !result.isTV)) {
			PosterCard(
				title: result.displayTitle,
				subtitle: [result.year, result.isTV ? "Show" : "Movie"].compactMap { $0 }.joined(separator: " · "),
				imageURL: seerrImageURL(result.posterPath, size: "w342"),
				badge: result.status.badge
			)
		}
		.buttonStyle(.plain)
	}
}

/// Seerr address and sign-in. Shown on Discover until signed in, and on the account page.
struct SeerrSetupView: View {
	@Environment(AppModel.self) private var model
	@State private var address = ""
	@State private var username = ""
	@State private var password = ""
	@State private var showPassword = false
	@State private var busy = false
	@State private var error: String?

	var body: some View {
		VStack(alignment: .leading, spacing: 12) {
			Text("Seerr").font(.title2.bold()).foregroundStyle(Gruvbox.yellow)
			Text("Discover and request movies and shows, as on Erg. Requests are made as your Seerr user.")
				.font(.callout)
				.foregroundStyle(Gruvbox.fg4)
			field(TextField("seerr.local:5055", text: $address).keyboardType(.URL))
			if let error { Text(error).font(.caption).foregroundStyle(Gruvbox.red) }
			Button { attempt { try await model.seerr.signInWithJellyfinSession() } } label: {
				Group {
					if busy { ProgressView() } else { Text("Sign in as \(model.account?.userName ?? "my Jellyfin user")") }
				}
				.frame(maxWidth: .infinity)
			}
			.buttonStyle(.borderedProminent)
			.controlSize(.large)
			.disabled(busy)

			if showPassword {
				field(TextField("Jellyfin username", text: $username))
				field(SecureField("Password", text: $password))
				Button { attempt { try await model.seerr.signInJellyfin(username: username, password: password) } } label: {
					Text("Sign in with password").frame(maxWidth: .infinity)
				}
				.buttonStyle(.bordered)
				.disabled(busy || username.isEmpty)
			} else {
				Button("Use a Jellyfin password instead") { showPassword = true }.font(.callout)
			}
		}
		.padding()
		.onAppear {
			if address.isEmpty { address = model.seerr.serverURL ?? "" }
			if username.isEmpty { username = model.account?.userName ?? "" }
		}
	}

	private func field(_ content: some View) -> some View {
		content
			.textInputAutocapitalization(.never)
			.autocorrectionDisabled()
			.padding(12)
			.background(Gruvbox.bg1, in: RoundedRectangle(cornerRadius: 10))
	}

	private func attempt(_ signIn: @escaping @MainActor () async throws -> SeerrUser) {
		guard !busy else { return }
		guard let normalized = SeerrClient.normalize(address) else {
			error = "Enter your Seerr address"
			return
		}
		model.seerr.serverURL = normalized
		busy = true
		error = nil
		Task {
			do {
				model.setSeerrUser(try await signIn())
			} catch {
				self.error = error.localizedDescription
			}
			busy = false
		}
	}
}
