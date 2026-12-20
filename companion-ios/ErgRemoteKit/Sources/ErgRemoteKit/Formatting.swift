import Foundation
import JellyfinAPI

public extension BaseItemDto {
	var title: String {
		type == .episode ? (seriesName ?? name ?? "") : (name ?? "")
	}

	var subtitle: String? {
		switch type {
		case .episode: [episodeCode, name].compactMap { $0 }.joined(separator: " · ")
		case .season: seriesName
		case .audio, .musicAlbum: albumArtist
		default: productionYear.map(String.init)
		}
	}

	var episodeCode: String? {
		guard let season = parentIndexNumber, let episode = indexNumber else { return nil }
		return "S\(season)E\(episode)"
	}

	/// 0...1 for partly watched items, nil otherwise.
	var watchProgress: Double? {
		guard let position = userData?.playbackPositionTicks, let total = runTimeTicks, position > 0, total > 0 else { return nil }
		return Double(position) / Double(total)
	}

	/// Items that open as a list of children instead of a details page.
	var isBrowsable: Bool {
		[.collectionFolder, .userView, .folder, .boxSet, .playlist, .musicArtist].contains(type)
	}

	var isPlayable: Bool {
		!([.collectionFolder, .userView, .person, .genre] as [BaseItemKind?]).contains(type)
	}

	var runtimeText: String? {
		guard let ticks = runTimeTicks else { return nil }
		let minutes = ticks / ticksPerSecond / 60
		guard minutes > 0 else { return nil }
		return minutes >= 60 ? "\(minutes / 60)h \(minutes % 60)m" : "\(minutes)m"
	}

	var kindLabel: String? {
		switch type {
		case .movie: "Movie"
		case .series: "Show"
		case .episode: "Episode"
		case .boxSet: "Collection"
		case .musicAlbum: "Album"
		case .audio: "Song"
		case .musicVideo: "Music video"
		default: type?.rawValue
		}
	}
}

public func seconds(fromTicks ticks: Int?) -> Double { Double(ticks ?? 0) / Double(ticksPerSecond) }

/// 5 → "0:05", 754 → "12:34", 3723 → "1:02:03".
public func formatDuration(_ seconds: Double) -> String {
	let total = max(0, Int(seconds))
	let h = total / 3600, m = (total % 3600) / 60, s = total % 60
	return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
}
