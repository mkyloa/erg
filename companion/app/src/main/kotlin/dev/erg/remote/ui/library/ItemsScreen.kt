package dev.erg.remote.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.erg.remote.AppContainer
import dev.erg.remote.data.LibraryRepository
import dev.erg.remote.ui.components.EmptyBox
import dev.erg.remote.ui.components.ErrorBox
import dev.erg.remote.ui.components.PosterCard
import dev.erg.remote.ui.components.friendlyMessage
import dev.erg.remote.ui.nav.LocalNavigator
import dev.erg.remote.ui.nav.retain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.CollectionType
import java.util.UUID

/** Children of a folder, loaded a page at a time as the grid scrolls. */
private class PagedChildren(private val scope: CoroutineScope, private val library: LibraryRepository, private val parentId: UUID) {
	val items = mutableStateListOf<BaseItemDto>()
	var parent by mutableStateOf<BaseItemDto?>(null)
	var total by mutableStateOf<Int?>(null)
	var error by mutableStateOf<String?>(null)
	var loading by mutableStateOf(false)
	private var job: Job? = null

	val hasMore get() = total == null || items.size < (total ?: 0)

	init {
		loadMore()
	}

	fun loadMore() {
		if (loading || !hasMore) return
		loading = true
		error = null
		job = scope.launch {
			try {
				val folder = parent ?: library.item(parentId).also { parent = it }
				val page = library.children(folder, startIndex = items.size)
				items += page.items
				total = if (page.items.isEmpty()) items.size else page.total
			} catch (err: CancellationException) {
				throw err
			} catch (err: Exception) {
				error = err.friendlyMessage()
			} finally {
				loading = false
			}
		}
	}

	fun retry() {
		error = null
		loadMore()
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemsScreen(app: AppContainer, parentId: UUID, title: String) {
	val navigator = LocalNavigator.current
	val paged = retain("children") { PagedChildren(scope, app.library, parentId) }
	val gridState = rememberLazyGridState()
	val wide = paged.parent?.collectionType in setOf(CollectionType.MUSIC, CollectionType.HOMEVIDEOS, CollectionType.MUSICVIDEOS)

	val nearEnd by remember {
		derivedStateOf {
			val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
			last >= gridState.layoutInfo.totalItemsCount - 12
		}
	}
	LaunchedEffect(nearEnd) { if (nearEnd) paged.loadMore() }

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text(title) },
				navigationIcon = { IconButton(onClick = { navigator.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
			)
		},
	) { padding ->
		Box(Modifier.fillMaxSize().padding(padding)) {
			when {
				paged.items.isEmpty() && paged.error != null -> ErrorBox(paged.error!!, onRetry = paged::retry)
				paged.items.isEmpty() && paged.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
				paged.items.isEmpty() -> EmptyBox("Nothing here")
				else -> LazyVerticalGrid(
					state = gridState,
					columns = GridCells.Adaptive(if (wide) 150.dp else 110.dp),
					contentPadding = PaddingValues(16.dp),
					horizontalArrangement = Arrangement.spacedBy(12.dp),
					verticalArrangement = Arrangement.spacedBy(12.dp),
				) {
					items(paged.items, key = { it.id }) { item ->
						PosterCard(
							title = item.title,
							subtitle = item.subtitle,
							imageUrl = app.library.imageUrl(item, maxWidth = 300),
							width = null,
							aspectRatio = if (wide) 1f else 2f / 3f,
							progress = item.watchProgress,
							badge = item.userData?.unplayedItemCount?.takeIf { it > 0 }?.toString(),
							onClick = { navigator.openItem(item) },
						)
					}
					if (paged.loading || paged.error != null) {
						item(span = { GridItemSpan(maxLineSpan) }) {
							Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
								if (paged.error != null) ErrorBox(paged.error!!, onRetry = paged::retry) else CircularProgressIndicator()
							}
						}
					}
				}
			}
		}
	}
}

