package dev.erg.remote.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.erg.remote.AppContainer
import dev.erg.remote.ui.components.EmptyBox
import dev.erg.remote.ui.components.ErrorBox
import dev.erg.remote.ui.components.RemoteImage
import dev.erg.remote.ui.components.friendlyMessage
import dev.erg.remote.ui.nav.LocalNavigator
import dev.erg.remote.ui.nav.retain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

private class SearchState {
	var query by mutableStateOf("")
	var results by mutableStateOf<List<BaseItemDto>?>(null)
	var error by mutableStateOf<String?>(null)
	var loading by mutableStateOf(false)
}

@Composable
fun SearchScreen(app: AppContainer) {
	val state = retain("search") { SearchState() }
	val navigator = LocalNavigator.current

	LaunchedEffect(state.query) {
		val query = state.query.trim()
		if (query.length < 2) {
			state.results = null
			state.error = null
			return@LaunchedEffect
		}
		delay(DEBOUNCE_MS)
		state.loading = true
		try {
			state.results = app.library.search(query)
			state.error = null
		} catch (err: CancellationException) {
			throw err
		} catch (err: Exception) {
			state.error = err.friendlyMessage()
		} finally {
			state.loading = false
		}
	}

	Column(Modifier.fillMaxSize()) {
		OutlinedTextField(
			value = state.query,
			onValueChange = { state.query = it },
			placeholder = { Text("Search your library") },
			leadingIcon = { Icon(Icons.Default.Search, null) },
			trailingIcon = {
				if (state.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
				else if (state.query.isNotEmpty()) IconButton(onClick = { state.query = "" }) { Icon(Icons.Default.Clear, "Clear") }
			},
			singleLine = true,
			keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
			modifier = Modifier.fillMaxWidth().padding(16.dp),
		)
		val results = state.results
		Box(Modifier.fillMaxSize()) {
			when {
				state.error != null -> ErrorBox(state.error!!)
				results == null -> EmptyBox("Movies, shows, episodes and music")
				results.isEmpty() -> EmptyBox("No matches for \"${state.query.trim()}\"")
				else -> LazyColumn {
					items(results, key = { it.id }) { item ->
						SearchRow(item, app.library.imageUrl(item, maxWidth = 200)) { navigator.openItem(item) }
					}
				}
			}
		}
	}
}

@Composable
fun SearchRow(item: BaseItemDto, imageUrl: String?, onClick: () -> Unit) {
	Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
		RemoteImage(imageUrl, Modifier.width(56.dp).size(width = 56.dp, height = 84.dp).clip(RoundedCornerShape(6.dp)))
		Column(Modifier.padding(start = 12.dp)) {
			Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
			Text(
				listOfNotNull(item.type.label, item.subtitle).joinToString(" · "),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
	}
}

val BaseItemKind.label: String
	get() = when (this) {
		BaseItemKind.MOVIE -> "Movie"
		BaseItemKind.SERIES -> "Show"
		BaseItemKind.EPISODE -> "Episode"
		BaseItemKind.BOX_SET -> "Collection"
		BaseItemKind.MUSIC_ALBUM -> "Album"
		BaseItemKind.AUDIO -> "Song"
		BaseItemKind.MUSIC_VIDEO -> "Music video"
		else -> serialName
	}

private const val DEBOUNCE_MS = 350L
