package dev.erg.remote.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.api.client.extensions.userViewsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.SortOrder
import java.util.UUID

data class ItemPage(val items: List<BaseItemDto>, val total: Int)

class LibraryRepository(private val jellyfin: JellyfinRepository) {
	private val api get() = jellyfin.api
	private val userId get() = jellyfin.account.value?.userId

	private val fields = listOf(ItemFields.OVERVIEW, ItemFields.PRIMARY_IMAGE_ASPECT_RATIO, ItemFields.GENRES, ItemFields.CHILD_COUNT)

	suspend fun libraries(): List<BaseItemDto> = io {
		api.userViewsApi.getUserViews(userId = userId).content.items
			// Erg's remote control can't do anything useful with these
			.filterNot { it.collectionType == CollectionType.LIVETV }
	}

	suspend fun resume(): List<BaseItemDto> = io {
		api.itemsApi.getResumeItems(userId = userId, limit = 20, mediaTypes = listOf(MediaType.VIDEO), fields = fields).content.items
	}

	suspend fun nextUp(): List<BaseItemDto> = io {
		api.tvShowsApi.getNextUp(userId = userId, limit = 20, fields = fields).content.items
	}

	/** The episode to continue a show with, or null when it is finished or not started. */
	suspend fun nextUp(seriesId: UUID): BaseItemDto? = io {
		api.tvShowsApi.getNextUp(userId = userId, seriesId = seriesId, limit = 1, fields = fields).content.items.firstOrNull()
	}

	suspend fun latest(parentId: UUID): List<BaseItemDto> = io {
		api.userLibraryApi.getLatestMedia(userId = userId, parentId = parentId, limit = 20, fields = fields).content
	}

	/** Children of a library or folder, sorted by name. Movie/show libraries list their titles recursively. */
	suspend fun children(parent: BaseItemDto, startIndex: Int, limit: Int = PAGE): ItemPage = io {
		val types = when (parent.collectionType) {
			CollectionType.MOVIES -> listOf(BaseItemKind.MOVIE)
			CollectionType.TVSHOWS -> listOf(BaseItemKind.SERIES)
			CollectionType.MUSIC -> listOf(BaseItemKind.MUSIC_ALBUM)
			CollectionType.BOXSETS -> listOf(BaseItemKind.BOX_SET)
			else -> null
		}
		val result = api.itemsApi.getItems(
			userId = userId,
			parentId = parent.id,
			recursive = types != null,
			includeItemTypes = types,
			sortBy = listOf(ItemSortBy.SORT_NAME),
			sortOrder = listOf(SortOrder.ASCENDING),
			startIndex = startIndex,
			limit = limit,
			fields = fields,
			enableTotalRecordCount = true,
		).content
		ItemPage(result.items, result.totalRecordCount)
	}

	suspend fun search(query: String): List<BaseItemDto> = io {
		api.itemsApi.getItems(
			userId = userId,
			searchTerm = query,
			recursive = true,
			includeItemTypes = listOf(
				BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.EPISODE,
				BaseItemKind.BOX_SET, BaseItemKind.MUSIC_ALBUM, BaseItemKind.AUDIO, BaseItemKind.MUSIC_VIDEO,
			),
			limit = 60,
			fields = fields,
		).content.items
	}

	suspend fun item(id: UUID): BaseItemDto = io { api.userLibraryApi.getItem(itemId = id, userId = userId).content }

	suspend fun seasons(seriesId: UUID): List<BaseItemDto> = io {
		api.tvShowsApi.getSeasons(seriesId = seriesId, userId = userId, fields = fields).content.items
	}

	suspend fun episodes(seriesId: UUID, seasonId: UUID): List<BaseItemDto> = io {
		api.tvShowsApi.getEpisodes(seriesId = seriesId, userId = userId, seasonId = seasonId, fields = fields).content.items
	}

	/** Image URL for an item, falling back to the series poster for episodes without their own. */
	fun imageUrl(item: BaseItemDto, type: ImageType = ImageType.PRIMARY, maxWidth: Int = 400): String? {
		val tag = item.imageTags?.get(type)
		if (tag != null) return api.imageApi.getItemImageUrl(itemId = item.id, imageType = type, tag = tag, maxWidth = maxWidth)
		if (type == ImageType.PRIMARY) {
			val seriesId = item.seriesId
			val seriesTag = item.seriesPrimaryImageTag
			if (seriesId != null && seriesTag != null) {
				return api.imageApi.getItemImageUrl(itemId = seriesId, imageType = type, tag = seriesTag, maxWidth = maxWidth)
			}
		}
		if (type == ImageType.BACKDROP) {
			val backdrop = item.backdropImageTags?.firstOrNull()
			if (backdrop != null) return api.imageApi.getItemImageUrl(itemId = item.id, imageType = type, tag = backdrop, maxWidth = maxWidth)
			val parentBackdrop = item.parentBackdropImageTags?.firstOrNull()
			val parentId = item.parentBackdropItemId
			if (parentBackdrop != null && parentId != null) {
				return api.imageApi.getItemImageUrl(itemId = parentId, imageType = type, tag = parentBackdrop, maxWidth = maxWidth)
			}
		}
		return null
	}

	fun imageUrl(itemId: UUID, tag: String?, type: ImageType = ImageType.PRIMARY, maxWidth: Int = 400): String? =
		tag?.let { api.imageApi.getItemImageUrl(itemId = itemId, imageType = type, tag = it, maxWidth = maxWidth) }

	private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

	companion object {
		const val PAGE = 60
	}
}
