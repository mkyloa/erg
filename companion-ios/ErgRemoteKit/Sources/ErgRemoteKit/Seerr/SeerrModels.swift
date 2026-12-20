import Foundation

// Swift port of Erg's SeerrModels.kt (Seerr REST API, /api/v1). Only the fields the app uses; every field is
// optional or defaulted so payloads from older/newer Seerr versions still decode.

public let seerrMediaMovie = "movie"
public let seerrMediaTV = "tv"
public let seerrMediaPerson = "person"

/// Seerr permission bits (server/lib/permissions.ts).
public enum SeerrPermission {
	public static let admin: Int64 = 2
	public static let manageRequests: Int64 = 16
	public static let request4K: Int64 = 1024
	public static let request4KMovie: Int64 = 2048
	public static let request4KTV: Int64 = 4096
	public static let requestAdvanced: Int64 = 8192
}

public struct SeerrUser: Codable, Equatable, Sendable {
	public var id: Int
	public var email: String?
	public var username: String?
	public var jellyfinUsername: String?
	public var displayName: String?
	public var permissions: Int64?

	public var name: String { displayName ?? username ?? jellyfinUsername ?? email ?? "#\(id)" }

	/// Admins have every permission.
	public func can(_ permission: Int64) -> Bool {
		let bits = permissions ?? 0
		return bits & SeerrPermission.admin != 0 || bits & permission != 0
	}

	public func canRequest4K(isMovie: Bool) -> Bool {
		can(SeerrPermission.request4K) || can(isMovie ? SeerrPermission.request4KMovie : SeerrPermission.request4KTV)
	}
}

public struct SeerrQuickConnectInit: Codable, Sendable {
	public var code: String
	public var secret: String
}

public struct SeerrQuickConnectCheck: Codable, Sendable {
	public var authenticated: Bool?
}

public struct SeerrPage: Codable, Sendable {
	public var page: Int?
	public var totalPages: Int?
	public var totalResults: Int?
	public var results: [SeerrResult]?
}

/// A movie, show or person from discover/search results. Movies use `title`/`releaseDate`, shows `name`/`firstAirDate`.
public struct SeerrResult: Codable, Identifiable, Hashable, Sendable {
	public var id: Int
	public var mediaType: String?
	public var title: String?
	public var name: String?
	public var overview: String?
	public var posterPath: String?
	public var backdropPath: String?
	public var releaseDate: String?
	public var firstAirDate: String?
	public var voteAverage: Double?
	public var mediaInfo: SeerrMediaInfo?

	public var isMovie: Bool { mediaType == seerrMediaMovie }
	public var isTV: Bool { mediaType == seerrMediaTV }
	public var isPerson: Bool { mediaType == seerrMediaPerson }
	public var displayTitle: String { title ?? name ?? "" }
	public var year: String? { seerrYear(releaseDate ?? firstAirDate) }
	public var status: SeerrMediaStatus { SeerrMediaStatus(code: mediaInfo?.status) }
	/// Unique across movies and shows, which share TMDB id ranges.
	public var key: String { "\(mediaType ?? "")-\(id)" }
}

public struct SeerrMediaInfo: Codable, Hashable, Sendable {
	public var id: Int?
	public var tmdbId: Int?
	public var status: Int?
	public var status4k: Int?
	/// Present on Jellyfin-backed Seerr; links the title to the Jellyfin library item.
	public var jellyfinMediaId: String?
	public var jellyfinMediaId4k: String?
	public var requests: [SeerrMediaRequest]?
	public var seasons: [SeerrSeasonStatus]?
	public var downloadStatus: [SeerrDownload]?
	public var downloadStatus4k: [SeerrDownload]?

	public func status(is4K: Bool) -> SeerrMediaStatus { SeerrMediaStatus(code: is4K ? status4k : status) }

	/// Download progress 0...1 across everything still downloading, or nil when nothing is.
	public func downloadProgress(is4K: Bool) -> Double? {
		let downloads = ((is4K ? downloadStatus4k : downloadStatus) ?? []).filter { ($0.size ?? 0) > 0 }
		guard !downloads.isEmpty else { return nil }
		let size = downloads.reduce(0) { $0 + ($1.size ?? 0) }
		let left = downloads.reduce(0) { $0 + ($1.sizeLeft ?? 0) }
		return min(max(1 - left / size, 0), 1)
	}
}

public struct SeerrDownload: Codable, Hashable, Sendable {
	public var title: String?
	public var size: Double?
	public var sizeLeft: Double?
	public var estimatedCompletionTime: String?
}

public struct SeerrSeasonStatus: Codable, Hashable, Sendable {
	public var seasonNumber: Int
	public var status: Int?
	public var status4k: Int?
}

public struct SeerrMediaRequest: Codable, Hashable, Sendable {
	public var id: Int
	public var status: Int?
	public var is4k: Bool?
	public var seasons: [SeerrRequestSeason]?
}

public struct SeerrRequestSeason: Codable, Hashable, Sendable {
	public var seasonNumber: Int
	public var status: Int?
}

public struct SeerrGenre: Codable, Hashable, Sendable {
	public var id: Int
	public var name: String
}

public struct SeerrSeason: Codable, Hashable, Identifiable, Sendable {
	public var id: Int?
	public var seasonNumber: Int
	public var name: String?
	public var episodeCount: Int?
	public var airDate: String?
}

public struct SeerrCastMember: Codable, Hashable, Sendable {
	public var id: Int
	public var name: String?
	public var character: String?
	public var order: Int?
	public var profilePath: String?
}

public struct SeerrCrewMember: Codable, Hashable, Sendable {
	public var id: Int
	public var name: String?
	public var job: String?
}

public struct SeerrCredits: Codable, Hashable, Sendable {
	public var cast: [SeerrCastMember]?
	public var crew: [SeerrCrewMember]?
}

public struct SeerrPersonRef: Codable, Hashable, Sendable {
	public var id: Int
	public var name: String?
}

/// Union of the movie and tv detail payloads (`/movie/{id}`, `/tv/{id}`).
public struct SeerrDetails: Codable, Sendable {
	public var id: Int
	public var title: String?
	public var name: String?
	public var overview: String?
	public var tagline: String?
	public var posterPath: String?
	public var backdropPath: String?
	public var releaseDate: String?
	public var firstAirDate: String?
	public var runtime: Int?
	public var episodeRunTime: [Int]?
	public var voteAverage: Double?
	public var genres: [SeerrGenre]?
	public var seasons: [SeerrSeason]?
	public var numberOfSeasons: Int?
	public var mediaInfo: SeerrMediaInfo?
	public var credits: SeerrCredits?
	public var createdBy: [SeerrPersonRef]?

	public var displayTitle: String { title ?? name ?? "" }
	public var year: String? { seerrYear(releaseDate ?? firstAirDate) }
	public var runtimeMinutes: Int? { runtime ?? episodeRunTime?.first }
	public var status: SeerrMediaStatus { SeerrMediaStatus(code: mediaInfo?.status) }
	public func status(is4K: Bool) -> SeerrMediaStatus { SeerrMediaStatus(code: is4K ? mediaInfo?.status4k : mediaInfo?.status) }

	/// Top-billed cast, in billing order.
	public var cast: [SeerrCastMember] {
		var seen = Set<Int>()
		return (credits?.cast ?? []).sorted { ($0.order ?? .max) < ($1.order ?? .max) }.filter { seen.insert($0.id).inserted }.prefix(20).map { $0 }
	}

	/// Directors of a movie, or creators of a show.
	public var makers: [String] {
		let creators = (createdBy ?? []).compactMap(\.name)
		let names = creators.isEmpty ? (credits?.crew ?? []).filter { $0.job == "Director" }.compactMap(\.name) : creators
		var seen = Set<String>()
		return names.filter { seen.insert($0).inserted }.prefix(3).map { $0 }
	}

	/// Real seasons only; TMDB lists specials as season 0.
	public var requestableSeasons: [SeerrSeason] { (seasons ?? []).filter { $0.seasonNumber > 0 } }

	/// Seasons not in the library and not requested.
	public func missingSeasons(is4K: Bool = false) -> [SeerrSeason] {
		requestableSeasons.filter { seasonStatus($0.seasonNumber, is4K: is4K).isRequestable }
	}

	/// Status of one season, from media info or from any open request covering it.
	public func seasonStatus(_ seasonNumber: Int, is4K: Bool = false) -> SeerrMediaStatus {
		if let season = mediaInfo?.seasons?.first(where: { $0.seasonNumber == seasonNumber }) {
			let status = SeerrMediaStatus(code: is4K ? season.status4k : season.status)
			if status != .unknown { return status }
		}
		let requested = (mediaInfo?.requests ?? [])
			.filter { ($0.is4k ?? false) == is4K && $0.status != SeerrRequestStatus.declined }
			.contains { request in (request.seasons ?? []).contains { $0.seasonNumber == seasonNumber } }
		return requested ? .pending : .unknown
	}
}

public struct SeerrRequestBody: Codable, Sendable {
	public var mediaType: String
	public var mediaId: Int
	public var seasons: [Int]?
	public var is4k: Bool
}

public struct SeerrErrorBody: Codable, Sendable {
	public var message: String?
	public var error: String?
}

/// `MediaInfo.status`: 1 unknown, 2 pending, 3 processing, 4 partially available, 5 available, 6 deleted.
public enum SeerrMediaStatus: Sendable, Equatable {
	case unknown, pending, processing, partiallyAvailable, available, deleted

	public init(code: Int?) {
		self = switch code {
		case 2: .pending
		case 3: .processing
		case 4: .partiallyAvailable
		case 5: .available
		case 6: .deleted
		default: .unknown
		}
	}

	public var isRequestable: Bool { self == .unknown || self == .deleted }
	public var isAvailable: Bool { self == .available || self == .partiallyAvailable }

	/// Short label for posters, as Erg shows on its Seerr tiles.
	public var badge: String? {
		switch self {
		case .available: "Available"
		case .partiallyAvailable: "Partial"
		case .processing: "Processing"
		case .pending: "Requested"
		default: nil
		}
	}

	public var detail: String {
		switch self {
		case .available: "Available"
		case .partiallyAvailable: "Partly available"
		case .processing: "Requested, downloading"
		case .pending: "Requested, waiting for approval"
		default: ""
		}
	}
}

/// `MediaRequest.status`: 1 pending approval, 2 approved, 3 declined.
public enum SeerrRequestStatus {
	public static let pending = 1
	public static let approved = 2
	public static let declined = 3
}

func seerrYear(_ date: String?) -> String? {
	guard let date, date.count >= 4 else { return nil }
	return String(date.prefix(4))
}

/// TMDB image paths are relative; Seerr serves TMDB data as-is.
public func seerrImageURL(_ path: String?, size: String = "w500") -> URL? {
	guard let path, !path.isEmpty else { return nil }
	return URL(string: "https://image.tmdb.org/t/p/\(size)\(path)")
}

/// Jellyfin ids come from Seerr as 32 hex digits; the Jellyfin API accepts them with or without dashes.
public func normalizedJellyfinID(_ raw: String?) -> String? {
	guard let raw else { return nil }
	let hex = raw.replacingOccurrences(of: "-", with: "").lowercased()
	guard hex.count == 32, hex.allSatisfy(\.isHexDigit) else { return nil }
	return hex
}
