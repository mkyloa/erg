package org.jellyfin.androidtv.data.repository

import android.os.SystemClock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.userViewsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.CollectionType

interface UserViewsRepository {
	val views: Flow<Collection<BaseItemDto>>

	fun isSupported(collectionType: CollectionType?): Boolean
	fun allowViewSelection(collectionType: CollectionType?): Boolean
	fun allowGridView(collectionType: CollectionType?): Boolean
}

class UserViewsRepositoryImpl(
	private val api: ApiClient,
) : UserViewsRepository {
	// Erg: the home rows and the toolbar both ask for the views while the home screen loads. They
	// share one request: an answer is reused for a few seconds, for the same signed-in session only.
	private val recentMutex = Mutex()
	private var recentToken: String? = null
	private var recentAt = 0L
	private var recentViews: List<BaseItemDto>? = null

	override val views = flow {
		val filteredViews = recentMutex.withLock {
			val token = api.accessToken
			val now = SystemClock.elapsedRealtime()
			recentViews?.takeIf { recentToken == token && now - recentAt < RECENT_MILLIS } ?: run {
				val views by api.userViewsApi.getUserViews()
				views.items.filter { isSupported(it.collectionType) }.also {
					recentViews = it
					recentToken = token
					recentAt = SystemClock.elapsedRealtime()
				}
			}
		}
		emit(filteredViews)
	}.flowOn(Dispatchers.IO)

	override fun isSupported(collectionType: CollectionType?) = collectionType !in unsupportedCollectionTypes
	override fun allowViewSelection(collectionType: CollectionType?) = collectionType !in disallowViewSelectionCollectionTypes
	override fun allowGridView(collectionType: CollectionType?) = collectionType !in disallowGridViewCollectionTypes

	private companion object {
		private const val RECENT_MILLIS = 5_000L

		private val unsupportedCollectionTypes = arrayOf(
			CollectionType.BOOKS,
			CollectionType.FOLDERS
		)

		private val disallowViewSelectionCollectionTypes = arrayOf(
			CollectionType.LIVETV,
			CollectionType.MUSIC,
			CollectionType.PHOTOS,
		)

		private val disallowGridViewCollectionTypes = arrayOf(
			CollectionType.LIVETV,
			CollectionType.MUSIC
		)
	}
}
