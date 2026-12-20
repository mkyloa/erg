package dev.erg.remote.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.erg.remote.AppContainer
import dev.erg.remote.data.displayName
import dev.erg.remote.ui.components.LoadContent
import dev.erg.remote.ui.components.RemoteImage
import dev.erg.remote.ui.components.SectionTitle
import dev.erg.remote.ui.components.rememberLoader
import dev.erg.remote.ui.nav.LocalNavigator
import dev.erg.remote.ui.nav.retain
import dev.erg.remote.ui.remote.LocalTvTarget
import dev.erg.remote.ui.remote.TvTargetRequest
import dev.erg.remote.ui.theme.Gruvbox
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.PlayCommand
import java.util.UUID

/** What a details page loaded: the item and, for shows and seasons, what's inside. */
private data class ItemData(
	val item: BaseItemDto,
	val seasons: List<BaseItemDto> = emptyList(),
	val episodes: List<BaseItemDto> = emptyList(),
	val nextUp: BaseItemDto? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemScreen(app: AppContainer, itemId: UUID) {
	val navigator = LocalNavigator.current
	val loader = rememberLoader {
		val item = app.library.item(itemId)
		when (item.type) {
			BaseItemKind.SERIES -> ItemData(item, seasons = app.library.seasons(item.id), nextUp = runCatching { app.library.nextUp(item.id) }.getOrNull())
			BaseItemKind.SEASON -> ItemData(item, episodes = app.library.episodes(item.seriesId ?: item.id, item.id))
			else -> ItemData(item)
		}
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = {},
				navigationIcon = { IconButton(onClick = { navigator.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
				colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
			)
		},
	) { padding ->
		LoadContent(loader, Modifier.padding(padding)) { data -> ItemContent(app, data) }
	}
}

@Composable
private fun ItemContent(app: AppContainer, data: ItemData) {
	val item = data.item
	val navigator = LocalNavigator.current
	val playOnTv = LocalTvTarget.current

	/** What "Play" plays: a show's next episode, a season's first unwatched episode, or the item itself. */
	fun playRequest(command: PlayCommand, fromStart: Boolean = false, forcePicker: Boolean = false): TvTargetRequest {
		val (ids, index) = when (item.type) {
			BaseItemKind.SERIES -> listOf((data.nextUp ?: item).id) to null
			BaseItemKind.SEASON -> data.episodes.map { it.id } to data.episodes.indexOfFirst { it.userData?.played != true }.coerceAtLeast(0)
			else -> listOf(item.id) to null
		}
		return TvTargetRequest(forcePicker) { session ->
			app.remote.play(
				sessionId = session.id!!,
				itemIds = ids,
				command = command,
				startPositionTicks = if (fromStart) 0 else null,
				startIndex = index,
			)
			when (command) {
				PlayCommand.PLAY_NEXT -> "Playing next on ${session.displayName}"
				PlayCommand.PLAY_LAST -> "Added to the queue on ${session.displayName}"
				else -> "Playing on ${session.displayName}"
			}
		}
	}

	LazyColumn(Modifier.fillMaxSize()) {
		item {
			Box {
				RemoteImage(app.library.imageUrl(item, ImageType.BACKDROP, maxWidth = 1280), Modifier.fillMaxWidth().aspectRatio(16f / 9f))
				Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Gruvbox.bg0))))
			}
			Row(Modifier.padding(horizontal = 16.dp).offset(y = (-48).dp)) {
				RemoteImage(app.library.imageUrl(item), Modifier.width(110.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)))
				Column(Modifier.padding(start = 16.dp, top = 52.dp)) {
					Text(item.title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
					val facts = listOfNotNull(
						if (item.type == BaseItemKind.EPISODE) item.subtitle else item.productionYear?.toString(),
						item.runtimeText,
						item.officialRating,
						item.communityRating?.let { "★ %.1f".format(it) },
					)
					Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
				}
			}
		}

		if (item.isPlayable) item {
			Column(Modifier.padding(horizontal = 16.dp).offset(y = (-32).dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
				val resumable = (item.watchProgress ?: 0f) > 0f
				val playLabel = when {
					item.type == BaseItemKind.SERIES && data.nextUp != null -> "Play ${data.nextUp.episodeCode ?: "next episode"} on TV"
					resumable -> "Resume on TV"
					else -> "Play on TV"
				}
				var menu by remember { mutableStateOf(false) }
				Row(verticalAlignment = Alignment.CenterVertically) {
					Button(onClick = { playOnTv(playRequest(PlayCommand.PLAY_NOW)) }, modifier = Modifier.weight(1f)) {
						Icon(Icons.Default.PlayArrow, null)
						Text(playLabel, Modifier.padding(start = 8.dp))
					}
					Box {
						IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
						DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
							if (resumable) DropdownMenuItem(
								text = { Text("Play from the beginning") },
								leadingIcon = { Icon(Icons.Default.Replay, null) },
								onClick = { menu = false; playOnTv(playRequest(PlayCommand.PLAY_NOW, fromStart = true)) },
							)
							DropdownMenuItem(
								text = { Text("Show on TV") },
								leadingIcon = { Icon(Icons.Default.Tv, null) },
								onClick = {
									menu = false
									playOnTv(TvTargetRequest { session ->
										app.remote.showOnTv(session.id!!, item.id, item.type, item.name)
										"Opened on ${session.displayName}"
									})
								},
							)
							DropdownMenuItem(
								text = { Text("Choose another TV…") },
								onClick = { menu = false; playOnTv(playRequest(PlayCommand.PLAY_NOW, forcePicker = true)) },
							)
						}
					}
				}
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					OutlinedButton(onClick = { playOnTv(playRequest(PlayCommand.PLAY_NEXT)) }, modifier = Modifier.weight(1f)) {
						Icon(Icons.AutoMirrored.Filled.QueueMusic, null, Modifier.size(18.dp))
						Text("Play next", Modifier.padding(start = 6.dp))
					}
					OutlinedButton(onClick = { playOnTv(playRequest(PlayCommand.PLAY_LAST)) }, modifier = Modifier.weight(1f)) {
						Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, Modifier.size(18.dp))
						Text("Add to queue", Modifier.padding(start = 6.dp))
					}
				}
			}
		}

		item {
			Column(Modifier.padding(horizontal = 16.dp).offset(y = (-24).dp)) {
				if (!item.genres.isNullOrEmpty()) {
					FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
						item.genres!!.take(5).forEach { FilterChip(selected = false, onClick = {}, label = { Text(it) }) }
					}
				}
				item.overview?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
			}
		}

		if (data.seasons.isNotEmpty()) {
			item { SectionTitle("Seasons") }
		}
		items(data.seasons, key = { it.id }) { season ->
			SearchRow(season, app.library.imageUrl(season, maxWidth = 200)) { navigator.openItem(season) }
		}

		if (data.episodes.isNotEmpty()) item { SectionTitle("Episodes") }
		items(data.episodes, key = { it.id }) { episode ->
			EpisodeRow(app, episode) { navigator.openItem(episode) }
		}
		item { Box(Modifier.height(24.dp)) }
	}
}

@Composable
private fun EpisodeRow(app: AppContainer, episode: BaseItemDto, onClick: () -> Unit) {
	Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
		RemoteImage(app.library.imageUrl(episode, maxWidth = 320), Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)))
		Column(Modifier.weight(1f).padding(start = 12.dp)) {
			Text("${episode.indexNumber ?: ""}. ${episode.name.orEmpty()}", style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
			Text(
				listOfNotNull(episode.runtimeText, if (episode.userData?.played == true) "Watched" else null).joinToString(" · "),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
		}
	}
}
