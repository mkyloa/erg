import ErgRemoteKit
import JellyfinAPI
import SwiftUI

struct ItemView: View {
	@Environment(AppModel.self) private var model
	let itemID: String
	@State private var state: Loadable<ItemData> = .loading

	struct ItemData {
		var item: BaseItemDto
		var seasons: [BaseItemDto] = []
		var episodes: [BaseItemDto] = []
		var nextUp: BaseItemDto?
	}

	var body: some View {
		LoadableView(state: state, retry: { Task { await load() } }) { data in
			ScrollView { ItemContent(data: data) }
		}
		.background(Gruvbox.bg0)
		.navigationBarTitleDisplayMode(.inline)
		.task { if state.value == nil { await load() } }
	}

	private func load() async {
		do {
			let item = try await model.library.item(itemID)
			var data = ItemData(item: item)
			switch item.type {
			case .series:
				data.seasons = try await model.library.seasons(seriesID: itemID)
				data.nextUp = try? await model.library.nextUp(seriesID: itemID)
			case .season:
				data.episodes = try await model.library.episodes(seriesID: item.seriesID ?? itemID, seasonID: itemID)
			default:
				break
			}
			state = .loaded(data)
		} catch {
			state = .failed(error.localizedDescription)
		}
	}
}

private struct ItemContent: View {
	@Environment(AppModel.self) private var model
	let data: ItemView.ItemData
	private var item: BaseItemDto { data.item }

	var body: some View {
		VStack(alignment: .leading, spacing: 16) {
			ZStack(alignment: .bottom) {
				RemoteImage(url: model.library.imageURL(item, type: .backdrop, maxWidth: 1280))
					.aspectRatio(16.0 / 9.0, contentMode: .fit)
				LinearGradient(colors: [.clear, Gruvbox.bg0], startPoint: .center, endPoint: .bottom)
			}

			HStack(alignment: .bottom, spacing: 16) {
				RemoteImage(url: model.library.imageURL(item))
					.frame(width: 110, height: 165)
					.clipShape(RoundedRectangle(cornerRadius: 8))
				VStack(alignment: .leading, spacing: 4) {
					Text(item.title).font(.title2.bold()).foregroundStyle(Gruvbox.fg).lineLimit(3)
					Text(facts).font(.caption).foregroundStyle(Gruvbox.fg4)
				}
			}
			.padding(.horizontal)
			.padding(.top, -60)

			if item.isPlayable { actions.padding(.horizontal) }

			if let genres = item.genres, !genres.isEmpty {
				Text(genres.prefix(5).joined(separator: " · ")).font(.caption).foregroundStyle(Gruvbox.fg3).padding(.horizontal)
			}
			if let overview = item.overview {
				Text(overview).font(.callout).foregroundStyle(Gruvbox.fg).padding(.horizontal)
			}

			if !data.seasons.isEmpty {
				SectionHeader(title: "Seasons")
				ForEach(data.seasons, id: \.id) { season in
					NavigationLink(value: Route(season)) { ItemListRow(item: season).padding(.horizontal) }
						.buttonStyle(.plain)
				}
			}
			if !data.episodes.isEmpty {
				SectionHeader(title: "Episodes")
				ForEach(data.episodes, id: \.id) { episode in
					NavigationLink(value: Route(episode)) { EpisodeRow(episode: episode).padding(.horizontal) }
						.buttonStyle(.plain)
				}
			}
		}
		.padding(.bottom, 24)
	}

	private var facts: String {
		[
			item.type == .episode ? item.subtitle : item.productionYear.map(String.init),
			item.runtimeText,
			item.officialRating,
			item.communityRating.map { String(format: "★ %.1f", $0) },
		].compactMap { $0 }.joined(separator: " · ")
	}

	private var resumable: Bool { (item.watchProgress ?? 0) > 0 }

	private var playLabel: String {
		if item.type == .series, let next = data.nextUp { return "Play \(next.episodeCode ?? "next episode") on TV" }
		return resumable ? "Resume on TV" : "Play on TV"
	}

	@ViewBuilder private var actions: some View {
		VStack(spacing: 8) {
			HStack {
				Button { model.sendToTV(play(.playNow)) } label: {
					Label(playLabel, systemImage: "play.fill").frame(maxWidth: .infinity)
				}
				.buttonStyle(.borderedProminent)
				.controlSize(.large)
				Menu {
					if resumable {
						Button { model.sendToTV(play(.playNow, fromStart: true)) } label: { Label("Play from the beginning", systemImage: "gobackward") }
					}
					Button {
						model.sendToTV(TVAction { session in
							try await model.remote.showOnTV(sessionID: session.id ?? "", item: item)
							return "Opened on \(session.displayName)"
						})
					} label: { Label("Show on TV", systemImage: "tv") }
					Button { model.sendToTV(play(.playNow, forcePicker: true)) } label: { Label("Choose another TV…", systemImage: "rectangle.2.swap") }
				} label: {
					Image(systemName: "ellipsis.circle").font(.title2)
				}
			}
			HStack {
				Button { model.sendToTV(play(.playNext)) } label: {
					Label("Play next", systemImage: "text.line.first.and.arrowtriangle.forward").frame(maxWidth: .infinity)
				}
				Button { model.sendToTV(play(.playLast)) } label: {
					Label("Add to queue", systemImage: "text.badge.plus").frame(maxWidth: .infinity)
				}
			}
			.buttonStyle(.bordered)
		}
	}

	/// What "Play" sends: a show's next episode, a season's first unwatched episode, or the item itself.
	private func play(_ command: PlayCommand, fromStart: Bool = false, forcePicker: Bool = false) -> TVAction {
		let ids: [String]
		var startIndex: Int?
		switch item.type {
		case .series:
			ids = [(data.nextUp ?? item).id].compactMap { $0 }
		case .season:
			ids = data.episodes.compactMap(\.id)
			startIndex = data.episodes.firstIndex { $0.userData?.isPlayed != true } ?? 0
		default:
			ids = [item.id].compactMap { $0 }
		}
		let remote = model.remote
		return TVAction(forcePicker: forcePicker) { session in
			try await remote.play(sessionID: session.id ?? "", itemIDs: ids, command: command, startPositionTicks: fromStart ? 0 : nil, startIndex: startIndex)
			switch command {
			case .playNext: return "Playing next on \(session.displayName)"
			case .playLast: return "Added to the queue on \(session.displayName)"
			default: return "Playing on \(session.displayName)"
			}
		}
	}
}

private struct EpisodeRow: View {
	@Environment(AppModel.self) private var model
	let episode: BaseItemDto

	var body: some View {
		HStack(spacing: 12) {
			RemoteImage(url: model.library.imageURL(episode, maxWidth: 320))
				.frame(width: 128, height: 72)
				.clipShape(RoundedRectangle(cornerRadius: 6))
			VStack(alignment: .leading, spacing: 2) {
				Text("\(episode.indexNumber.map { "\($0). " } ?? "")\(episode.name ?? "")")
					.foregroundStyle(Gruvbox.fg)
					.lineLimit(2)
				Text([episode.runtimeText, episode.userData?.isPlayed == true ? "Watched" : nil].compactMap { $0 }.joined(separator: " · "))
					.font(.caption)
					.foregroundStyle(Gruvbox.fg4)
			}
			Spacer()
		}
	}
}
