package dev.erg.remote.ui.seerr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.erg.remote.AppContainer
import dev.erg.remote.data.displayName
import dev.erg.remote.seerr.SeerrDetails
import dev.erg.remote.seerr.SeerrMediaStatus
import dev.erg.remote.seerr.SeerrRequestOptions
import dev.erg.remote.seerr.seerrImageUrl
import dev.erg.remote.ui.components.LoadContent
import dev.erg.remote.ui.components.LocalSnackbar
import dev.erg.remote.ui.components.RemoteImage
import dev.erg.remote.ui.components.friendlyMessage
import dev.erg.remote.ui.components.rememberLoader
import dev.erg.remote.ui.nav.LocalNavigator
import dev.erg.remote.ui.nav.Screen
import dev.erg.remote.ui.remote.LocalTvTarget
import dev.erg.remote.ui.remote.TvTargetRequest
import dev.erg.remote.ui.theme.Gruvbox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeerrDetailScreen(app: AppContainer, tmdbId: Int, isMovie: Boolean) {
	val navigator = LocalNavigator.current
	val loader = rememberLoader { if (isMovie) app.seerr.movie(tmdbId) else app.seerr.tv(tmdbId) }

	Scaffold(
		topBar = {
			TopAppBar(
				title = {},
				navigationIcon = { IconButton(onClick = { navigator.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
				colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
			)
		},
	) { padding ->
		LoadContent(loader, Modifier.padding(padding)) { details -> Details(app, details, isMovie, onRequested = loader::reload) }
	}
}

@Composable
private fun Details(app: AppContainer, details: SeerrDetails, isMovie: Boolean, onRequested: () -> Unit) {
	Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
		Box {
			RemoteImage(seerrImageUrl(details.backdropPath, "w1280"), Modifier.fillMaxWidth().aspectRatio(16f / 9f))
			Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Gruvbox.bg0))))
		}
		Row(Modifier.padding(horizontal = 16.dp).offset(y = (-48).dp)) {
			RemoteImage(seerrImageUrl(details.posterPath, "w342"), Modifier.width(110.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)))
			Column(Modifier.padding(start = 16.dp, top = 52.dp)) {
				Text(details.displayTitle, style = MaterialTheme.typography.headlineSmall)
				val facts = listOfNotNull(
					details.year,
					details.runtimeMinutes?.takeIf { it > 0 }?.let { if (it >= 60) "${it / 60}h ${it % 60}m" else "${it}m" },
					details.voteAverage?.takeIf { it > 0 }?.let { "★ %.1f".format(it) },
				)
				Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
				details.status.badge?.let { AssistChip(onClick = {}, label = { Text(it) }) }
			}
		}

		Column(Modifier.padding(horizontal = 16.dp).offset(y = (-32).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
			details.mediaInfo?.downloadProgress(false)?.let { progress ->
				Text("Downloading… ${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
				LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
			}
			WatchActions(app, details)
			RequestActions(app, details, isMovie, onRequested)
			details.tagline?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = Gruvbox.fg3) }
			details.overview?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
			if (details.genres.isNotEmpty()) Text(details.genres.joinToString(" · ") { it.name }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
			if (details.makers.isNotEmpty()) Text((if (isMovie) "Directed by " else "Created by ") + details.makers.joinToString(), style = MaterialTheme.typography.bodySmall)
			if (details.cast.isNotEmpty()) Text("Starring " + details.cast.take(6).mapNotNull { it.name }.joinToString(), style = MaterialTheme.typography.bodySmall)
		}
	}
}

/** Available titles link to the Jellyfin item, so they can be played on the TV straight from here. */
@Composable
private fun WatchActions(app: AppContainer, details: SeerrDetails) {
	if (!details.status.isAvailable) return
	val itemId = details.mediaInfo?.jellyfinMediaId?.let(::parseJellyfinId) ?: return
	val navigator = LocalNavigator.current
	val playOnTv = LocalTvTarget.current
	Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		Button(
			onClick = {
				playOnTv(TvTargetRequest { session ->
					// A show's id plays nothing by itself; open it in the library so an episode can be picked
					app.remote.play(session.id!!, listOf(itemId))
					"Playing on ${session.displayName}"
				})
			},
			modifier = Modifier.weight(1f),
			enabled = details.numberOfSeasons == null && details.seasons.isEmpty(),
		) {
			Icon(Icons.Default.PlayArrow, null)
			Text("Play on TV", Modifier.padding(start = 8.dp))
		}
		OutlinedButton(onClick = { navigator.push(Screen.Item(itemId)) }, modifier = Modifier.weight(1f)) { Text("Open in library") }
	}
}

/** Jellyfin ids come from Seerr without dashes. */
internal fun parseJellyfinId(raw: String): UUID? = runCatching {
	val hex = raw.replace("-", "")
	if (hex.length != 32) return null
	UUID.fromString("${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}")
}.getOrNull()

@Composable
private fun RequestActions(app: AppContainer, details: SeerrDetails, isMovie: Boolean, onRequested: () -> Unit) {
	val user by app.seerr.signedInUser.collectAsState()
	val scope = rememberCoroutineScope()
	val snackbar = LocalSnackbar.current
	var is4k by remember { mutableStateOf(false) }
	var busy by remember { mutableStateOf(false) }
	val can4k = user?.canRequest4k(isMovie) == true
	val missing = details.missingSeasons(is4k)
	val selected = remember(details, is4k) { mutableStateListOf<Int>().apply { addAll(missing.map { it.seasonNumber }) } }

	fun request() {
		busy = true
		scope.launch {
			try {
				val options = SeerrRequestOptions(is4k = is4k)
				if (isMovie) app.seerr.requestMovie(details.id, options) else app.seerr.requestTv(details.id, selected.sorted(), options)
				snackbar.showSnackbar("Requested ${details.displayTitle}")
				onRequested()
			} catch (err: CancellationException) {
				throw err
			} catch (err: Exception) {
				snackbar.showSnackbar(err.friendlyMessage())
			} finally {
				busy = false
			}
		}
	}

	if (can4k) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Text("4K", Modifier.weight(1f))
			Switch(checked = is4k, onCheckedChange = { is4k = it })
		}
	}

	val status = details.status(is4k)
	if (isMovie) {
		if (!status.isRequestable) {
			Text(statusText(status), color = Gruvbox.aqua)
			return
		}
		Button(onClick = ::request, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
			if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(if (is4k) "Request in 4K" else "Request")
		}
		return
	}

	if (missing.isEmpty()) {
		Text(if (details.requestableSeasons.isEmpty()) "No seasons to request yet" else "Every season is in the library or requested", color = Gruvbox.aqua)
		return
	}
	Text("Seasons", style = MaterialTheme.typography.titleSmall)
	details.requestableSeasons.forEach { season ->
		val seasonStatus = details.seasonStatus(season.seasonNumber, is4k)
		val requestable = seasonStatus.isRequestable
		Row(
			Modifier.fillMaxWidth().clickable(enabled = requestable) {
				if (season.seasonNumber in selected) selected.remove(season.seasonNumber) else selected.add(season.seasonNumber)
			},
			verticalAlignment = Alignment.CenterVertically,
		) {
			Checkbox(checked = !requestable || season.seasonNumber in selected, onCheckedChange = null, enabled = requestable, modifier = Modifier.padding(8.dp))
			Column(Modifier.weight(1f)) {
				Text(season.name ?: "Season ${season.seasonNumber}")
				Text(
					listOfNotNull(season.episodeCount?.let { "$it episodes" }, if (!requestable) statusText(seasonStatus) else null).joinToString(" · "),
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
			}
		}
	}
	Button(onClick = ::request, enabled = !busy && selected.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
		if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
		else Text("Request ${selected.size} season${if (selected.size == 1) "" else "s"}${if (is4k) " in 4K" else ""}")
	}
}

private fun statusText(status: SeerrMediaStatus) = when (status) {
	SeerrMediaStatus.AVAILABLE -> "Available"
	SeerrMediaStatus.PARTIALLY_AVAILABLE -> "Partly available"
	SeerrMediaStatus.PROCESSING -> "Requested, downloading"
	SeerrMediaStatus.PENDING -> "Requested, waiting for approval"
	else -> ""
}
