package org.jellyfin.androidtv.ui.playback.overlay

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.core.content.ContextCompat
import androidx.leanback.widget.PlaybackSeekDataProvider
import coil3.ImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.maxBitmapSize
import coil3.size.Dimension
import coil3.size.Size
import coil3.toBitmap
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.trickplayApi
import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.TrickplayInfoDto
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import java.util.UUID

class CustomSeekProvider(
	private val videoPlayerAdapter: VideoPlayerAdapter,
	private val imageLoader: ImageLoader,
	private val api: ApiClient,
	private val context: Context,
	private val forwardTime: Long
) : PlaybackSeekDataProvider() {
	private companion object {
		/** Decoded sheets to keep, by their size in memory. Two, at the server's default settings. */
		const val SHEET_CACHE_BYTES = 64L * 1024 * 1024

		/** Sheets to load at a time. Fast scrubbing leaves a sheet behind before it has arrived. */
		const val MAX_SHEET_REQUESTS = 2

		const val THUMBNAIL_CACHE_SIZE = 48

		/** The neighbouring sheet is loaded ahead once scrubbing is in the outer part of a sheet. */
		const val SHEET_EDGE_FRACTION = 4
	}

	/** A thumbnail the seek bar asked for while its sheet was still loading. */
	private class Waiting(val sheetIndex: Int, val tile: Int, val callback: ResultCallback)

	/** The thumbnails the server has for the playing video. */
	private class Trickplay(val item: BaseItemDto, val mediaSourceId: UUID, val info: TrickplayInfoDto) {
		val tilesPerSheet = info.tileWidth * info.tileHeight
		val lastTile = if (info.thumbnailCount > 0) info.thumbnailCount - 1 else Int.MAX_VALUE

		fun tileAt(positionMs: Long) = positionMs.floorDiv(info.interval).coerceIn(0, lastTile.toLong()).toInt()
	}

	private var currentSeekPositions = LongArray(0)

	/** True from the moment the seek bar asks for the positions until it lets them go. */
	private val scrubbing get() = currentSeekPositions.isNotEmpty()

	private var cachedPlaceholderThumbnail: Bitmap? = null

	// erg: the server stores thumbnails as sheets of many tiles. Loading a thumbnail used to decode
	// its whole sheet for that one tile, which can't keep up with scrubbing. A sheet is decoded once
	// and kept instead, so every other thumbnail on it is there at once. Used on the main thread only.
	@Suppress("MagicNumber")
	private val sheets = LinkedHashMap<Int, Bitmap>(4, 0.75f, true) // in order of use, oldest first
	private val sheetRequests = LinkedHashMap<Int, Disposable>() // wanted longest ago first
	private val failedSheets = mutableSetOf<Int>()
	private val thumbnails = LruCache<Int, Bitmap>(THUMBNAIL_CACHE_SIZE) // by tile
	private val waiting = mutableMapOf<Int, Waiting>() // by seek position

	override fun getSeekPositions(): LongArray {
		if (!videoPlayerAdapter.canSeek()) return LongArray(0)

		val currentSeekPosition = videoPlayerAdapter.currentPosition
		val videoEndPosition = videoPlayerAdapter.duration

		val firstSeekPosition = currentSeekPosition % forwardTime
		val lastSeekPosition = videoEndPosition - ((videoEndPosition - currentSeekPosition) % forwardTime)
		val seekPositionCount = ((lastSeekPosition - firstSeekPosition) / forwardTime).toInt() + 1

		val seekPositions = ArrayList<Long>(seekPositionCount + 2) // intermediate seek positions + beginning + end position
		seekPositions.add(0L)
		// Omit the first seek position if it represents the beginning of the video
		if (firstSeekPosition != 0L) {
			seekPositions.add(firstSeekPosition)
		}
		// Add all available seek positions but the last one
		for (i in 1..<seekPositionCount - 1) {
			seekPositions.add(firstSeekPosition + (i * forwardTime))
		}
		// Omit the last seek position if it represents the end of the video
		if (lastSeekPosition != videoEndPosition) {
			seekPositions.add(lastSeekPosition)
		}
		// Omit the video end seek position if it represents the beginning of the video
		if (videoEndPosition != 0L) {
			seekPositions.add(videoEndPosition)
		}

		// A sheet that couldn't be loaded gets another chance with each scrub
		failedSheets.clear()

		currentSeekPositions = seekPositions.toLongArray()
		return currentSeekPositions
	}

	private fun getTrickplay(): Trickplay? {
		val item = videoPlayerAdapter.currentlyPlayingItem ?: return null
		val mediaSource = videoPlayerAdapter.currentMediaSource ?: return null
		val mediaSourceId = mediaSource.id?.toUUIDOrNull() ?: return null
		val info = item.trickplay?.get(mediaSource.id)?.values?.firstOrNull() ?: return null
		if (minOf(info.tileWidth, info.tileHeight, info.width, info.height, info.interval) <= 0) return null

		return Trickplay(item, mediaSourceId, info)
	}

	override fun getThumbnail(index: Int, callback: ResultCallback) {
		if (index >= currentSeekPositions.size) return
		waiting.remove(index)

		val trickplay = getTrickplay() ?: return
		val tile = trickplay.tileAt(currentSeekPositions[index])
		val sheetIndex = tile / trickplay.tilesPerSheet

		val sheet = sheets[sheetIndex]
		val thumbnail = thumbnails[tile] ?: sheet?.let { cutThumbnail(it, tile, trickplay) }
		callback.onThumbnailLoaded(thumbnail ?: getPlaceholderThumbnail(trickplay.info.width, trickplay.info.height), index)
		if (sheet == null) {
			if (thumbnail == null) waiting[index] = Waiting(sheetIndex, tile, callback)
			loadSheet(sheetIndex, trickplay, ahead = false)
		}

		// Get the neighbouring sheet on its way before the scrubbing reaches it
		val neighbour = neighbouringSheet(tile, trickplay.tilesPerSheet)
		if (neighbour != null && neighbour * trickplay.tilesPerSheet <= trickplay.lastTile) loadSheet(neighbour, trickplay, ahead = true)
	}

	/**
	 * erg: keeps the sheet for the position that is playing loaded, so that the thumbnails are
	 * there with the first press. Without it they'd come a moment later, after loading the sheet.
	 * Called with every progress update, which makes it one sheet in memory while a video plays.
	 */
	fun keepWarm(positionMs: Long) {
		// While scrubbing the seek bar asks for what it shows
		if (scrubbing) return

		val trickplay = getTrickplay() ?: return
		val sheetIndex = trickplay.tileAt(positionMs) / trickplay.tilesPerSheet
		if (sheets[sheetIndex] == null) loadSheet(sheetIndex, trickplay, ahead = false)
	}

	/** @return the sheet next to the one [tile] is on, when the tile is near that end of its sheet */
	private fun neighbouringSheet(tile: Int, tilesPerSheet: Int): Int? {
		val sheetIndex = tile / tilesPerSheet
		val tileOnSheet = tile % tilesPerSheet
		val edge = tilesPerSheet / SHEET_EDGE_FRACTION
		return when {
			tileOnSheet >= tilesPerSheet - edge -> sheetIndex + 1
			tileOnSheet < edge && sheetIndex > 0 -> sheetIndex - 1
			else -> null
		}
	}

	/**
	 * @param ahead true for a sheet that isn't on screen yet. It only loads when there is room for
	 * it: a sheet that is on screen takes the place of the one wanted longest ago.
	 */
	private fun loadSheet(sheetIndex: Int, trickplay: Trickplay, ahead: Boolean) {
		if (sheetIndex in sheets || sheetIndex in failedSheets) return

		val loading = sheetRequests.remove(sheetIndex)
		if (loading != null) {
			// Still wanted, so now the last one to make room
			sheetRequests[sheetIndex] = loading
			return
		}

		if (ahead && sheetRequests.size >= MAX_SHEET_REQUESTS) return
		while (sheetRequests.size >= MAX_SHEET_REQUESTS) {
			val oldest = sheetRequests.keys.first()
			sheetRequests.remove(oldest)?.dispose()
			waiting.values.removeAll { it.sheetIndex == oldest }
		}

		val url = api.trickplayApi.getTrickplayTileImageUrl(
			itemId = trickplay.item.id,
			width = trickplay.info.width,
			index = sheetIndex,
			mediaSourceId = trickplay.mediaSourceId,
		)

		val request = imageLoader.enqueue(ImageRequest.Builder(context).apply {
			data(url)
			size(Size.ORIGINAL)
			maxBitmapSize(Size(Dimension.Undefined, Dimension.Undefined))
			// Thumbnails are cut from the sheet, which a hardware bitmap doesn't allow
			allowHardware(false)
			// Kept in sheets instead: one is tens of megabytes, which would push the posters out
			memoryCachePolicy(CachePolicy.DISABLED)
			httpHeaders(NetworkHeaders.Builder().apply {
				set(
					key = "Authorization",
					value = AuthorizationHeaderBuilder.buildHeader(
						api.clientInfo.name,
						api.clientInfo.version,
						api.deviceInfo.id,
						api.deviceInfo.name,
						api.accessToken
					)
				)
			}.build())

			target(
				onError = { _ ->
					sheetRequests.remove(sheetIndex)
					failedSheets.add(sheetIndex)
					waiting.values.removeAll { it.sheetIndex == sheetIndex }
				},
				onSuccess = { image ->
					sheetRequests.remove(sheetIndex)
					onSheetLoaded(sheetIndex, image.toBitmap(), trickplay)
				}
			)
		}.build())
		if (!request.isDisposed && sheetIndex !in sheets && sheetIndex !in failedSheets) sheetRequests[sheetIndex] = request
	}

	private fun onSheetLoaded(sheetIndex: Int, sheet: Bitmap, trickplay: Trickplay) {
		sheets[sheetIndex] = sheet
		// Between scrubs only the sheet for the playing position is kept
		trimSheets(if (scrubbing) SHEET_CACHE_BYTES else 0)

		val ready = waiting.filterValues { it.sheetIndex == sheetIndex }
		waiting.keys.removeAll(ready.keys)
		for ((index, thumbnail) in ready) {
			val bitmap = thumbnails[thumbnail.tile] ?: cutThumbnail(sheet, thumbnail.tile, trickplay) ?: continue
			thumbnail.callback.onThumbnailLoaded(bitmap, index)
		}
	}

	/** Drops the sheets used longest ago until the rest fit in [bytes]. The newest always stays. */
	private fun trimSheets(bytes: Long) {
		var total = sheets.values.sumOf { it.allocationByteCount.toLong() }
		val leastRecentlyUsed = sheets.entries.iterator()
		while (total > bytes && sheets.size > 1) {
			val sheet = leastRecentlyUsed.next().value
			total -= sheet.allocationByteCount
			leastRecentlyUsed.remove()
			// Nothing else has it: thumbnails are copies. Scrubbing across a film would otherwise
			// leave several sheets behind for the garbage collector to find.
			sheet.recycle()
		}
	}

	/** @return a copy of the tile's part of the sheet, or null when the sheet doesn't reach that far */
	private fun cutThumbnail(sheet: Bitmap, tile: Int, trickplay: Trickplay): Bitmap? {
		val info = trickplay.info
		val tileOnSheet = tile % trickplay.tilesPerSheet
		val x = (tileOnSheet % info.tileWidth) * info.width
		val y = (tileOnSheet / info.tileWidth) * info.height
		if (x + info.width > sheet.width || y + info.height > sheet.height) return null

		var thumbnail = Bitmap.createBitmap(sheet, x, y, info.width, info.height)
		// A sheet of a single tile comes back as itself
		if (thumbnail === sheet) thumbnail = sheet.copy(sheet.config ?: Bitmap.Config.ARGB_8888, false)
		thumbnails.put(tile, thumbnail)
		return thumbnail
	}

	override fun reset() {
		for (request in sheetRequests.values) {
			if (!request.isDisposed) request.dispose()
		}
		sheetRequests.clear()
		waiting.clear()
		thumbnails.evictAll()
		// The last one used is the best guess until keepWarm gets the one for the playing position
		trimSheets(0)

		currentSeekPositions = LongArray(0)
	}

	fun getPlaceholderThumbnail(width: Int, height: Int): Bitmap {
		if (cachedPlaceholderThumbnail?.width == width && cachedPlaceholderThumbnail?.height == height) {
			return cachedPlaceholderThumbnail!!
		}

		val color = ContextCompat.getColor(context, R.color.black_transparent_light)
		val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
		result.eraseColor(color)
		cachedPlaceholderThumbnail = result
		return result
	}
}
