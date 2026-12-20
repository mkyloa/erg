import ErgRemoteKit
import SwiftUI

struct SeerrDetailView: View {
	@Environment(AppModel.self) private var model
	let tmdbID: Int
	let isMovie: Bool
	@State private var state: Loadable<SeerrDetails> = .loading

	var body: some View {
		LoadableView(state: state, retry: { Task { await load() } }) { details in
			ScrollView { SeerrDetailContent(details: details, isMovie: isMovie) { Task { await load() } } }
		}
		.background(Gruvbox.bg0)
		.navigationBarTitleDisplayMode(.inline)
		.task { if state.value == nil { await load() } }
	}

	private func load() async {
		do {
			state = .loaded(try await model.seerr.details(tmdbID: tmdbID, isMovie: isMovie))
		} catch {
			if state.value == nil { state = .failed(error.localizedDescription) }
		}
	}
}

private struct SeerrDetailContent: View {
	@Environment(AppModel.self) private var model
	let details: SeerrDetails
	let isMovie: Bool
	let reload: () -> Void
	@State private var is4K = false
	@State private var selected: Set<Int> = []
	@State private var busy = false

	var body: some View {
		VStack(alignment: .leading, spacing: 16) {
			ZStack(alignment: .bottom) {
				RemoteImage(url: seerrImageURL(details.backdropPath, size: "w1280")).aspectRatio(16.0 / 9.0, contentMode: .fit)
				LinearGradient(colors: [.clear, Gruvbox.bg0], startPoint: .center, endPoint: .bottom)
			}
			HStack(alignment: .bottom, spacing: 16) {
				RemoteImage(url: seerrImageURL(details.posterPath, size: "w342"))
					.frame(width: 110, height: 165)
					.clipShape(RoundedRectangle(cornerRadius: 8))
				VStack(alignment: .leading, spacing: 4) {
					Text(details.displayTitle).font(.title2.bold())
					Text(facts).font(.caption).foregroundStyle(Gruvbox.fg4)
					if let badge = details.status.badge {
						Text(badge).font(.caption.weight(.semibold)).foregroundStyle(Gruvbox.bg0)
							.padding(.horizontal, 6).padding(.vertical, 2)
							.background(Gruvbox.aqua, in: RoundedRectangle(cornerRadius: 4))
					}
				}
			}
			.padding(.horizontal)
			.padding(.top, -60)

			VStack(alignment: .leading, spacing: 12) {
				if let progress = details.mediaInfo?.downloadProgress(is4K: false) {
					ProgressView(value: progress) { Text("Downloading… \(Int(progress * 100))%").font(.caption) }
				}
				watchActions
				requestActions
				if let tagline = details.tagline, !tagline.isEmpty { Text(tagline).font(.subheadline.italic()).foregroundStyle(Gruvbox.fg3) }
				if let overview = details.overview { Text(overview).font(.callout) }
				if let genres = details.genres, !genres.isEmpty {
					Text(genres.map(\.name).joined(separator: " · ")).font(.caption).foregroundStyle(Gruvbox.fg4)
				}
				if !details.makers.isEmpty { Text((isMovie ? "Directed by " : "Created by ") + details.makers.joined(separator: ", ")).font(.caption) }
				if !details.cast.isEmpty { Text("Starring " + details.cast.prefix(6).compactMap(\.name).joined(separator: ", ")).font(.caption) }
			}
			.padding(.horizontal)
		}
		.padding(.bottom, 24)
		.onAppear { selected = Set(details.missingSeasons(is4K: is4K).map(\.seasonNumber)) }
		.onChange(of: is4K) { _, newValue in selected = Set(details.missingSeasons(is4K: newValue).map(\.seasonNumber)) }
	}

	private var facts: String {
		[
			details.year,
			details.runtimeMinutes.flatMap { $0 > 0 ? ($0 >= 60 ? "\($0 / 60)h \($0 % 60)m" : "\($0)m") : nil },
			details.voteAverage.flatMap { $0 > 0 ? String(format: "★ %.1f", $0) : nil },
		].compactMap { $0 }.joined(separator: " · ")
	}

	/// Available titles link to the Jellyfin item, so they can be played on the TV from here.
	@ViewBuilder private var watchActions: some View {
		if details.status.isAvailable, let itemID = normalizedJellyfinID(details.mediaInfo?.jellyfinMediaId) {
			HStack {
				if isMovie {
					Button {
						let remote = model.remote
						model.sendToTV(TVAction { session in
							try await remote.play(sessionID: session.id ?? "", itemIDs: [itemID])
							return "Playing on \(session.displayName)"
						})
					} label: { Label("Play on TV", systemImage: "play.fill").frame(maxWidth: .infinity) }
					.buttonStyle(.borderedProminent)
				}
				NavigationLink(value: Route.item(id: itemID)) { Text("Open in library").frame(maxWidth: .infinity) }
					.buttonStyle(.bordered)
			}
		}
	}

	@ViewBuilder private var requestActions: some View {
		let can4K = model.seerrUser?.canRequest4K(isMovie: isMovie) == true
		let status = details.status(is4K: is4K)
		if can4K { Toggle("4K", isOn: $is4K) }

		if isMovie {
			if status.isRequestable {
				Button(action: request) {
					Group { if busy { ProgressView() } else { Text(is4K ? "Request in 4K" : "Request") } }.frame(maxWidth: .infinity)
				}
				.buttonStyle(.borderedProminent)
				.controlSize(.large)
				.disabled(busy)
			} else {
				Text(status.detail).foregroundStyle(Gruvbox.aqua)
			}
		} else if details.missingSeasons(is4K: is4K).isEmpty {
			Text(details.requestableSeasons.isEmpty ? "No seasons to request yet" : "Every season is in the library or requested")
				.foregroundStyle(Gruvbox.aqua)
		} else {
			Text("Seasons").font(.headline)
			ForEach(details.requestableSeasons, id: \.seasonNumber) { season in
				let seasonStatus = details.seasonStatus(season.seasonNumber, is4K: is4K)
				let requestable = seasonStatus.isRequestable
				Button {
					if selected.contains(season.seasonNumber) { selected.remove(season.seasonNumber) } else { selected.insert(season.seasonNumber) }
				} label: {
					HStack {
						Image(systemName: !requestable || selected.contains(season.seasonNumber) ? "checkmark.square.fill" : "square")
							.foregroundStyle(requestable ? Gruvbox.yellow : Gruvbox.gray)
						VStack(alignment: .leading) {
							Text(season.name ?? "Season \(season.seasonNumber)").foregroundStyle(Gruvbox.fg)
							Text([season.episodeCount.map { "\($0) episodes" }, requestable ? nil : seasonStatus.detail].compactMap { $0 }.joined(separator: " · "))
								.font(.caption)
								.foregroundStyle(Gruvbox.fg4)
						}
						Spacer()
					}
				}
				.disabled(!requestable)
			}
			Button(action: request) {
				Group {
					if busy { ProgressView() } else { Text("Request \(selected.count) season\(selected.count == 1 ? "" : "s")\(is4K ? " in 4K" : "")") }
				}
				.frame(maxWidth: .infinity)
			}
			.buttonStyle(.borderedProminent)
			.controlSize(.large)
			.disabled(busy || selected.isEmpty)
		}
	}

	private func request() {
		busy = true
		let seasons = selected.sorted()
		let title = details.displayTitle
		model.perform(success: "Requested \(title)") {
			defer { busy = false }
			if isMovie {
				try await model.seerr.requestMovie(tmdbID: details.id, is4K: is4K)
			} else {
				try await model.seerr.requestTV(tmdbID: details.id, seasons: seasons, is4K: is4K)
			}
			reload()
		}
	}
}
