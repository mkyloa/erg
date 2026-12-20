package dev.erg.remote.ui.seerr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.erg.remote.AppContainer
import dev.erg.remote.seerr.MEDIA_PERSON
import dev.erg.remote.seerr.SeerrMediaStatus
import dev.erg.remote.seerr.SeerrPage
import dev.erg.remote.seerr.SeerrResult
import dev.erg.remote.seerr.seerrImageUrl
import dev.erg.remote.ui.components.EmptyBox
import dev.erg.remote.ui.components.ErrorBox
import dev.erg.remote.ui.components.LoadContent
import dev.erg.remote.ui.components.PosterCard
import dev.erg.remote.ui.components.SectionTitle
import dev.erg.remote.ui.components.friendlyMessage
import dev.erg.remote.ui.components.rememberLoader
import dev.erg.remote.ui.nav.LocalNavigator
import dev.erg.remote.ui.nav.Screen
import dev.erg.remote.ui.nav.retain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private data class DiscoverRow(val title: String, val results: List<SeerrResult>)

private class DiscoverSearch {
	var query by mutableStateOf("")
	var results by mutableStateOf<List<SeerrResult>?>(null)
	var error by mutableStateOf<String?>(null)
	var loading by mutableStateOf(false)
}

@Composable
fun DiscoverScreen(app: AppContainer) {
	val user by app.seerr.signedInUser.collectAsState()
	if (user == null && !app.seerr.hasSession) {
		Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { SeerrSetup(app) }
		return
	}

	val search = retain("seerr-search") { DiscoverSearch() }
	LaunchedEffect(search.query) {
		val query = search.query.trim()
		if (query.length < 2) {
			search.results = null
			return@LaunchedEffect
		}
		delay(400)
		search.loading = true
		try {
			search.results = app.seerr.search(query).results.filter { it.mediaType != MEDIA_PERSON }
			search.error = null
		} catch (err: CancellationException) {
			throw err
		} catch (err: Exception) {
			search.error = err.friendlyMessage()
		} finally {
			search.loading = false
		}
	}

	Column(Modifier.fillMaxSize()) {
		OutlinedTextField(
			value = search.query,
			onValueChange = { search.query = it },
			placeholder = { Text("Search movies and shows to request") },
			leadingIcon = { Icon(Icons.Default.Search, null) },
			trailingIcon = {
				if (search.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
				else if (search.query.isNotEmpty()) IconButton(onClick = { search.query = "" }) { Icon(Icons.Default.Clear, "Clear") }
			},
			singleLine = true,
			keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
			modifier = Modifier.fillMaxWidth().padding(16.dp),
		)
		val results = search.results
		Box(Modifier.fillMaxSize()) {
			when {
				search.query.trim().length >= 2 && search.error != null -> ErrorBox(search.error!!)
				results != null && results.isEmpty() -> EmptyBox("No matches on Seerr")
				results != null -> ResultGrid(results)
				else -> DiscoverRows(app)
			}
		}
	}
}

@Composable
private fun DiscoverRows(app: AppContainer) {
	val loader = rememberLoader("rows") {
		coroutineScope {
			// Same rows as Erg's Seerr discover screen; a failing row is left out instead of failing the page
			suspend fun row(title: String, load: suspend () -> SeerrPage) = runCatching { DiscoverRow(title, load().results) }
			val rows = listOf(
				async { row("Trending") { app.seerr.trending() } },
				async { row("Popular movies") { app.seerr.popularMovies() } },
				async { row("Popular shows") { app.seerr.popularTv() } },
				async { row("Upcoming movies") { app.seerr.upcomingMovies() } },
				async { row("Upcoming shows") { app.seerr.upcomingTv() } },
			).map { it.await() }
			rows.mapNotNull { it.getOrNull() }.filter { it.results.isNotEmpty() }
				.ifEmpty { throw rows.firstNotNullOfOrNull { it.exceptionOrNull() } ?: IllegalStateException("Seerr returned nothing") }
		}
	}
	LoadContent(loader) { rows ->
		LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
			items(rows, key = { it.title }) { row ->
				SectionTitle(row.title)
				LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					items(row.results.filter { it.mediaType != MEDIA_PERSON }, key = { "${it.mediaType}-${it.id}" }) { SeerrCard(it, Modifier) }
				}
			}
		}
	}
}

@Composable
private fun ResultGrid(results: List<SeerrResult>) {
	LazyVerticalGrid(
		columns = GridCells.Adaptive(110.dp),
		contentPadding = PaddingValues(16.dp),
		horizontalArrangement = Arrangement.spacedBy(12.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		items(results, key = { "${it.mediaType}-${it.id}" }) { SeerrCard(it, Modifier, fill = true) }
	}
}

@Composable
private fun SeerrCard(result: SeerrResult, modifier: Modifier, fill: Boolean = false) {
	val navigator = LocalNavigator.current
	PosterCard(
		title = result.displayTitle,
		subtitle = listOfNotNull(result.year, if (result.isTv) "Show" else "Movie").joinToString(" · "),
		imageUrl = seerrImageUrl(result.posterPath, "w342"),
		width = if (fill) null else 120.dp,
		badge = result.status.badge,
		modifier = modifier,
		onClick = { navigator.push(Screen.SeerrDetail(result.id, isMovie = !result.isTv)) },
	)
}

/** Short status label for posters, as Erg shows on its Seerr tiles. */
val SeerrMediaStatus.badge: String?
	get() = when (this) {
		SeerrMediaStatus.AVAILABLE -> "Available"
		SeerrMediaStatus.PARTIALLY_AVAILABLE -> "Partial"
		SeerrMediaStatus.PROCESSING -> "Processing"
		SeerrMediaStatus.PENDING -> "Requested"
		else -> null
	}

