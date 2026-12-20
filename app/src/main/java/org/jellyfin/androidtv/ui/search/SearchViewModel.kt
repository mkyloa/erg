package org.jellyfin.androidtv.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.seerr.SeerrClient
import org.jellyfin.androidtv.seerr.SeerrResult
import timber.log.Timber
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemKind
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class SearchViewModel(
	private val searchRepository: SearchRepository,
	private val seerr: SeerrClient,
) : ViewModel() {
	companion object {
		private val debounceDuration = 600.milliseconds

		private val groups = mapOf(
			R.string.lbl_movies to setOf(BaseItemKind.MOVIE),
			R.string.lbl_series to setOf(BaseItemKind.SERIES),
			R.string.lbl_episodes to setOf(BaseItemKind.EPISODE),
			R.string.lbl_videos to setOf(BaseItemKind.VIDEO),
			R.string.lbl_programs to setOf(BaseItemKind.LIVE_TV_PROGRAM),
			R.string.channels to setOf(BaseItemKind.LIVE_TV_CHANNEL),
			R.string.lbl_playlists to setOf(BaseItemKind.PLAYLIST),
			R.string.lbl_artists to setOf(BaseItemKind.MUSIC_ARTIST),
			R.string.lbl_albums to setOf(BaseItemKind.MUSIC_ALBUM),
			R.string.lbl_songs to setOf(BaseItemKind.AUDIO),
			R.string.photo_albums to setOf(BaseItemKind.PHOTO_ALBUM),
			R.string.photos to setOf(BaseItemKind.PHOTO),
			R.string.lbl_collections to setOf(BaseItemKind.BOX_SET),
			R.string.lbl_people to setOf(BaseItemKind.PERSON),
		)
	}

	private var searchJob: Job? = null
	private var seerrJob: Job? = null

	// Erg: titles from Seerr that are not in the library, so they can be requested from search
	private val _seerrResults = MutableStateFlow<List<SeerrResult>>(emptyList())
	val seerrResults = _seerrResults.asStateFlow()

	// Erg: Seerr's trending titles, shown before anything is typed
	private val _trending = MutableStateFlow<List<SeerrResult>>(emptyList())
	val trending = _trending.asStateFlow()

	val seerrEnabled get() = seerr.hasSession

	init {
		if (seerr.hasSession) viewModelScope.launch {
			_trending.value = runCatching { seerr.trending().results.requestable(includeAvailable = true) }
				.onFailure { Timber.w(it, "Seerr trending failed") }
				.getOrDefault(emptyList())
		}
	}

	private var previousQuery: String? = null

	private val _searchResultsFlow = MutableStateFlow<Collection<SearchResultGroup>>(emptyList())
	val searchResultsFlow = _searchResultsFlow.asStateFlow()

	// Erg: a failed search showed "No results"; say it failed and offer to retry instead
	private val _libraryFailed = MutableStateFlow(false)
	val libraryFailed = _libraryFailed.asStateFlow()
	private val _seerrFailed = MutableStateFlow(false)
	val seerrFailed = _seerrFailed.asStateFlow()

	/** Runs [query] again, even though it's the same as the last one. */
	fun retry(query: String) {
		previousQuery = null
		searchImmediately(query)
	}

	private val _isSearching = MutableStateFlow(false)
	/** True from the moment a query is accepted (including the debounce) until its results arrive. */
	val isSearching = _isSearching.asStateFlow()

	fun searchImmediately(query: String) = searchDebounced(query, 0.milliseconds)

	fun searchDebounced(query: String, debounce: Duration = debounceDuration): Boolean {
		val trimmed = query.trim()
		if (trimmed == previousQuery) return false
		previousQuery = trimmed

		searchJob?.cancel()
		seerrJob?.cancel()
		_seerrResults.value = emptyList()
		_libraryFailed.value = false
		_seerrFailed.value = false

		if (trimmed.isBlank()) {
			_isSearching.value = false
			_searchResultsFlow.value = emptyList()
			return true
		}

		// Separate from the library search, so a slow Seerr never holds up library results
		if (seerr.hasSession) seerrJob = viewModelScope.launch {
			delay(debounce)
			_seerrResults.value = try {
				seerr.search(trimmed).results.requestable(includeAvailable = false)
			} catch (err: CancellationException) {
				// A newer query replaced this one; don't overwrite its results
				throw err
			} catch (err: Exception) {
				Timber.w(err, "Seerr search failed")
				_seerrFailed.value = true
				emptyList()
			}
		}

		_isSearching.value = true
		searchJob = viewModelScope.launch {
			delay(debounce)

			val results = groups.map { (stringRes, itemKinds) ->
				async { stringRes to searchRepository.search(trimmed, itemKinds) }
			}.awaitAll()
			// Every group failing means the server couldn't be searched, not that nothing matched
			_libraryFailed.value = results.all { (_, result) -> result.isFailure }
			_searchResultsFlow.value = results
				.map { (stringRes, result) -> SearchResultGroup(stringRes, result.getOrNull().orEmpty()) }
				.filter { it.items.isNotEmpty() }
			_isSearching.value = false
		}

		return true
	}
}

/** Movies and shows only; [includeAvailable] false drops what is already in the library. */
private fun List<SeerrResult>.requestable(includeAvailable: Boolean) = this
	.filter { it.isMovie || it.isTv }
	.filter { includeAvailable || !it.status.isAvailable }
	.take(SEERR_ROW_LIMIT)

private const val SEERR_ROW_LIMIT = 20
