package org.jellyfin.androidtv.ui.home

import android.content.Context
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.constant.ChangeTriggerType
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.androidtv.preference.UserSettingPreferences
import org.jellyfin.androidtv.ui.browsing.BrowseRowDef
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber
import java.util.UUID

/** What a pinned home row shows. */
@Serializable
enum class PinnedRowType {
	COLLECTION, PLAYLIST, GENRE, STUDIO,
}

/** A row pinned to the home screen. [name] is cached for display; [id] is the Jellyfin item id. */
@Serializable
data class PinnedRow(
	val type: PinnedRowType,
	val id: String,
	val name: String,
)

/**
 * Reads and writes pinned rows. They're stored as JSON in the server-synced user settings, so
 * pins follow the user to other devices running Erg.
 */
object PinnedRows {
	private val json = Json { ignoreUnknownKeys = true }

	/**
	 * Erg: the stored entries, or null when the value isn't a readable list. Pins sync through the
	 * server, so an entry this version can't read (a newer pin type from another device, or one bad
	 * entry) is kept as is when saving, and an unreadable value is never overwritten; previously
	 * any decode failure read as "no pins" and the next change saved that, wiping them everywhere.
	 */
	private fun entries(prefs: UserSettingPreferences): List<JsonElement>? {
		val raw = prefs[prefs.pinnedRows]
		if (raw.isBlank()) return emptyList()
		return runCatching { json.parseToJsonElement(raw).jsonArray.toList() }
			.onFailure { Timber.w(it, "Ignoring unreadable pinned rows") }
			.getOrNull()
	}

	private fun decode(entry: JsonElement): PinnedRow? =
		runCatching { json.decodeFromJsonElement<PinnedRow>(entry) }.getOrNull()

	fun load(prefs: UserSettingPreferences): List<PinnedRow> =
		entries(prefs).orEmpty().mapNotNull(::decode)

	/** Saves [rows] plus the entries this version couldn't read. Does nothing if the stored value is unreadable. */
	private fun update(prefs: UserSettingPreferences, change: (MutableList<PinnedRow>) -> Boolean) {
		val entries = entries(prefs) ?: return
		val unreadable = entries.filter { decode(it) == null }
		val rows = entries.mapNotNull(::decode).toMutableList()
		if (!change(rows)) return
		val all = rows.map { json.encodeToJsonElement(it) } + unreadable
		prefs[prefs.pinnedRows] = json.encodeToString(JsonArray(all))
		// User settings live on the server; without a commit the change is gone after a restart
		ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.IO) {
			if (!prefs.commit()) Timber.w("Pinned rows weren't saved to the server")
		}
	}

	fun add(prefs: UserSettingPreferences, row: PinnedRow) = update(prefs) { rows ->
		if (rows.any { it.type == row.type && it.id == row.id }) return@update false
		rows += row
		true
	}

	fun remove(prefs: UserSettingPreferences, index: Int) = update(prefs) { rows ->
		if (index !in rows.indices) return@update false
		rows.removeAt(index)
		true
	}

	fun move(prefs: UserSettingPreferences, index: Int, by: Int) = update(prefs) { rows ->
		val target = index + by
		if (index !in rows.indices || target !in rows.indices) return@update false
		rows.add(target, rows.removeAt(index))
		true
	}

	/** The query behind a pinned row. */
	internal fun query(row: PinnedRow, userId: UUID?): GetItemsRequest? {
		val id = runCatching { UUID.fromString(row.id) }.getOrNull()
			?: row.id.takeIf { it.length == 32 }?.let { hex ->
				runCatching { UUID.fromString(hex.replace(Regex("(.{8})(.{4})(.{4})(.{4})(.{12})"), "$1-$2-$3-$4-$5")) }.getOrNull()
			}
			?: return null

		val base = GetItemsRequest(
			userId = userId,
			fields = ItemRepository.browseFields,
			imageTypeLimit = 1,
			enableTotalRecordCount = false,
			limit = ITEM_LIMIT,
		)
		val titles = setOf(BaseItemKind.MOVIE, BaseItemKind.SERIES)
		return when (row.type) {
			// Keep the collection's and playlist's own order
			PinnedRowType.COLLECTION -> base.copy(parentId = id)
			PinnedRowType.PLAYLIST -> base.copy(parentId = id)
			PinnedRowType.GENRE -> base.copy(
				genreIds = setOf(id), includeItemTypes = titles, recursive = true,
				sortBy = setOf(ItemSortBy.DATE_CREATED), sortOrder = setOf(SortOrder.DESCENDING),
			)
			PinnedRowType.STUDIO -> base.copy(
				studioIds = setOf(id), includeItemTypes = titles, recursive = true,
				sortBy = setOf(ItemSortBy.DATE_CREATED), sortOrder = setOf(SortOrder.DESCENDING),
			)
		}
	}

	/** Home rows for everything pinned, in the user's order. */
	fun rows(context: Context, prefs: UserSettingPreferences, userRepository: UserRepository): List<HomeFragmentRow> {
		val userId = userRepository.currentUser.value?.id
		return load(prefs).mapNotNull { row ->
			val query = query(row, userId) ?: return@mapNotNull null
			HomeFragmentBrowseRowDefRow(
				BrowseRowDef(row.name, query, ITEM_LIMIT, false, true, arrayOf(ChangeTriggerType.LibraryUpdated))
			)
		}
	}

	private const val ITEM_LIMIT = 30
}
