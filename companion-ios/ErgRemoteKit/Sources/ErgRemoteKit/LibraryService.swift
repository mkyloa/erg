import Foundation
import JellyfinAPI

public struct ItemPage: Sendable {
	public var items: [BaseItemDto]
	public var total: Int
}

/// Library queries, the same set the Android companion uses.
public final class LibraryService: Sendable {
	private let jellyfin: JellyfinService
	public static let pageSize = 60

	public init(jellyfin: JellyfinService) {
		self.jellyfin = jellyfin
	}

	private var userID: String? { jellyfin.account?.userID }
	private let fields: [ItemFields] = [.overview, .primaryImageAspectRatio, .genres, .childCount]

	public func libraries() async throws -> [BaseItemDto] {
		let result = try await jellyfin.client().send(Paths.getUserViews(parameters: .init(userID: userID))).value
		return (result.items ?? []).filter { $0.collectionType != .livetv }
	}

	public func resume() async throws -> [BaseItemDto] {
		let parameters = Paths.GetResumeItemsParameters(userID: userID, limit: 20, fields: fields, mediaTypes: [.video])
		return try await jellyfin.client().send(Paths.getResumeItems(parameters: parameters)).value.items ?? []
	}

	public func nextUp() async throws -> [BaseItemDto] {
		let parameters = Paths.GetNextUpParameters(userID: userID, limit: 20, fields: fields)
		return try await jellyfin.client().send(Paths.getNextUp(parameters: parameters)).value.items ?? []
	}

	/// The episode to continue a show with, or nil when there is none.
	public func nextUp(seriesID: String) async throws -> BaseItemDto? {
		let parameters = Paths.GetNextUpParameters(userID: userID, limit: 1, fields: fields, seriesID: seriesID)
		return try await jellyfin.client().send(Paths.getNextUp(parameters: parameters)).value.items?.first
	}

	/// Children of a library or folder, by name. Movie and show libraries list their titles recursively.
	public func children(of parent: BaseItemDto, startIndex: Int, limit: Int = LibraryService.pageSize) async throws -> ItemPage {
		let types: [BaseItemKind]? = switch parent.collectionType {
		case .movies: [.movie]
		case .tvshows: [.series]
		case .music: [.musicAlbum]
		case .boxsets: [.boxSet]
		default: nil
		}
		var parameters = Paths.GetItemsParameters()
		parameters.userID = userID
		parameters.parentID = parent.id
		parameters.isRecursive = types != nil
		parameters.includeItemTypes = types
		parameters.sortBy = [.sortName]
		parameters.sortOrder = [.ascending]
		parameters.startIndex = startIndex
		parameters.limit = limit
		parameters.fields = fields
		parameters.enableTotalRecordCount = true
		let result = try await jellyfin.client().send(Paths.getItems(parameters: parameters)).value
		return ItemPage(items: result.items ?? [], total: result.totalRecordCount ?? 0)
	}

	public func search(_ query: String) async throws -> [BaseItemDto] {
		var parameters = Paths.GetItemsParameters()
		parameters.userID = userID
		parameters.searchTerm = query
		parameters.isRecursive = true
		parameters.includeItemTypes = [.movie, .series, .episode, .boxSet, .musicAlbum, .audio, .musicVideo]
		parameters.limit = 60
		parameters.fields = fields
		return try await jellyfin.client().send(Paths.getItems(parameters: parameters)).value.items ?? []
	}

	public func item(_ id: String) async throws -> BaseItemDto {
		try await jellyfin.client().send(Paths.getItem(itemID: id, userID: userID)).value
	}

	public func seasons(seriesID: String) async throws -> [BaseItemDto] {
		try await jellyfin.client().send(Paths.getSeasons(seriesID: seriesID, parameters: .init(userID: userID, fields: fields))).value.items ?? []
	}

	public func episodes(seriesID: String, seasonID: String) async throws -> [BaseItemDto] {
		let parameters = Paths.GetEpisodesParameters(userID: userID, fields: fields, seasonID: seasonID)
		return try await jellyfin.client().send(Paths.getEpisodes(seriesID: seriesID, parameters: parameters)).value.items ?? []
	}

	// MARK: Images

	/// Image URL for an item; episodes fall back to the show's poster, backdrops to the parent's.
	public func imageURL(_ item: BaseItemDto, type: ImageType = .primary, maxWidth: Int = 400) -> URL? {
		if let id = item.id, let tag = item.imageTags?[type.rawValue] {
			return imageURL(itemID: id, tag: tag, type: type, maxWidth: maxWidth)
		}
		switch type {
		case .primary:
			if let id = item.seriesID, let tag = item.seriesPrimaryImageTag { return imageURL(itemID: id, tag: tag, type: type, maxWidth: maxWidth) }
		case .backdrop:
			if let id = item.id, let tag = item.backdropImageTags?.first { return imageURL(itemID: id, tag: tag, type: type, maxWidth: maxWidth) }
			if let id = item.parentBackdropItemID, let tag = item.parentBackdropImageTags?.first {
				return imageURL(itemID: id, tag: tag, type: type, maxWidth: maxWidth)
			}
		default:
			break
		}
		return nil
	}

	public func imageURL(itemID: String, tag: String?, type: ImageType = .primary, maxWidth: Int = 400) -> URL? {
		guard let tag, let client = try? jellyfin.client() else { return nil }
		return client.url(with: Paths.getItemImage(itemID: itemID, imageType: type.rawValue, parameters: .init(maxWidth: maxWidth, tag: tag)))
	}
}
