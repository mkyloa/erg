package dev.erg.remote.ui.remote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.erg.remote.AppContainer
import dev.erg.remote.data.displayName
import dev.erg.remote.data.supports
import dev.erg.remote.ui.components.ErrorBox
import dev.erg.remote.ui.components.LocalSnackbar
import dev.erg.remote.ui.components.RemoteImage
import dev.erg.remote.ui.components.SectionTitle
import dev.erg.remote.ui.components.action
import dev.erg.remote.ui.components.friendlyMessage
import dev.erg.remote.ui.library.formatDuration
import dev.erg.remote.ui.library.subtitle
import dev.erg.remote.ui.library.ticksToMs
import dev.erg.remote.ui.library.title
import dev.erg.remote.ui.nav.retain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jellyfin.sdk.model.api.GeneralCommandType
import org.jellyfin.sdk.model.api.PlaystateCommand
import org.jellyfin.sdk.model.api.SessionInfoDto

private class RemoteState {
	var sessions by mutableStateOf<List<SessionInfoDto>?>(null)
	var error by mutableStateOf<String?>(null)
	/** When [sessions] was fetched, to move the position along between polls. */
	var fetchedAt by mutableLongStateOf(0L)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(app: AppContainer) {
	val state = retain("remote") { RemoteState() }
	val targetDeviceId by app.remote.targetDeviceId.collectAsStateCompat()
	var pickTarget by remember { mutableStateOf(false) }
	var polling by remember { mutableStateOf(false) }
	var refreshKey by remember { mutableLongStateOf(0L) }

	// Poll only while the screen is on and the app is in the foreground
	LifecycleResumeEffect(Unit) {
		polling = true
		onPauseOrDispose { polling = false }
	}
	LaunchedEffect(polling, refreshKey) {
		while (polling) {
			try {
				state.sessions = app.remote.sessions()
				state.fetchedAt = System.currentTimeMillis()
				state.error = null
			} catch (err: CancellationException) {
				throw err
			} catch (err: Exception) {
				state.error = err.friendlyMessage()
			}
			delay(POLL_MS)
		}
	}

	val sessions = state.sessions
	val target = sessions?.firstOrNull { it.deviceId == targetDeviceId }
		?: sessions?.singleOrNull()?.also { app.remote.selectTarget(it) }

	Scaffold(
		topBar = {
			TopAppBar(
				title = {
					Column {
						Text("Remote")
						if (target != null) Text(target.displayName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
					}
				},
				actions = {
					if (!sessions.isNullOrEmpty()) IconButton(onClick = { pickTarget = true }) { Icon(Icons.Default.SwapHoriz, "Choose TV") }
				},
			)
		},
	) { padding ->
		Box(Modifier.fillMaxSize().padding(padding)) {
			when {
				sessions == null && state.error != null -> ErrorBox(state.error!!, onRetry = { refreshKey++ })
				sessions == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
				sessions.isEmpty() -> ErrorBox(
					"No TV found.\n\nOpen Erg on your TV, signed in to the same server as the same user. " +
						"Erg only listens for commands while it's on screen.",
					onRetry = { refreshKey++ },
				)
				target == null -> TargetList(sessions, onSelect = { app.remote.selectTarget(it) })
				else -> Controls(app, target, state.fetchedAt, onChanged = { refreshKey++ })
			}
		}
	}

	if (pickTarget) {
		TvTargetSheet(
			remote = app.remote,
			request = remember { TvTargetRequest(forcePicker = true) { "Controlling ${it.displayName}" } },
			onDismiss = { pickTarget = false },
			onResult = {},
		)
	}
}

@Composable
private fun TargetList(sessions: List<SessionInfoDto>, onSelect: (SessionInfoDto) -> Unit) {
	Column {
		SectionTitle("Choose a TV to control")
		sessions.forEach { SessionRow(it, selected = false, onClick = { onSelect(it) }) }
	}
}

@Composable
private fun Controls(app: AppContainer, session: SessionInfoDto, fetchedAt: Long, onChanged: () -> Unit) {
	val scope = rememberCoroutineScope()
	val snackbar = LocalSnackbar.current
	val sessionId = session.id ?: return
	val item = session.nowPlayingItem
	val playState = session.playState
	val paused = playState?.isPaused == true

	fun send(block: suspend () -> Unit) = scope.action(snackbar) {
		block()
		// Erg reports the new state right after a command; refresh sooner than the next poll
		delay(400)
		onChanged()
	}

	Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
		if (item == null) {
			Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
				Text(
					"Nothing is playing on ${session.displayName}. Pick something in Home or Search and tap \"Play on TV\".",
					textAlign = TextAlign.Center,
					modifier = Modifier.padding(24.dp),
				)
			}
		} else {
			RemoteImage(
				app.library.imageUrl(item, maxWidth = 600),
				Modifier.width(200.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)),
			)
			Spacer(Modifier.height(16.dp))
			Text(item.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
			item.subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
			Spacer(Modifier.height(16.dp))

			SeekBar(
				positionMs = ticksToMs(playState?.positionTicks),
				durationMs = ticksToMs(item.runTimeTicks),
				paused = paused,
				canSeek = playState?.canSeek != false,
				fetchedAt = fetchedAt,
				onSeek = { ms -> send { app.remote.seek(sessionId, ms) } },
			)
		}

		Spacer(Modifier.height(8.dp))
		Row(horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
			ControlButton(Icons.Default.SkipPrevious, "Previous") { send { app.remote.playstate(sessionId, PlaystateCommand.PREVIOUS_TRACK) } }
			ControlButton(Icons.Default.FastRewind, "Rewind") { send { app.remote.playstate(sessionId, PlaystateCommand.REWIND) } }
			FilledIconButton(
				// PlayPause toggles in both of Erg's players; Pause/Unpause both toggle in its video player (see README)
				onClick = { send { app.remote.playstate(sessionId, PlaystateCommand.PLAY_PAUSE) } },
				modifier = Modifier.size(72.dp),
				colors = IconButtonDefaults.filledIconButtonColors(),
			) {
				Icon(if (paused || item == null) Icons.Default.PlayArrow else Icons.Default.Pause, if (paused) "Play" else "Pause", Modifier.size(40.dp))
			}
			ControlButton(Icons.Default.FastForward, "Fast forward") { send { app.remote.playstate(sessionId, PlaystateCommand.FAST_FORWARD) } }
			ControlButton(Icons.Default.SkipNext, "Next") { send { app.remote.playstate(sessionId, PlaystateCommand.NEXT_TRACK) } }
		}
		Spacer(Modifier.height(8.dp))
		OutlinedButton(onClick = { send { app.remote.playstate(sessionId, PlaystateCommand.STOP) } }, enabled = item != null) {
			Icon(Icons.Default.Stop, null)
			Text("Stop", Modifier.padding(start = 8.dp))
		}

		// Erg only advertises volume commands when the TV's volume isn't fixed (most HDMI boxes have fixed volume)
		if (session.supports(GeneralCommandType.VOLUME_UP)) {
			Spacer(Modifier.height(16.dp))
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				ControlButton(Icons.AutoMirrored.Filled.VolumeOff, "Mute") { send { app.remote.command(sessionId, GeneralCommandType.TOGGLE_MUTE) } }
				ControlButton(Icons.AutoMirrored.Filled.VolumeDown, "Volume down") { send { app.remote.command(sessionId, GeneralCommandType.VOLUME_DOWN) } }
				Text(playState?.volumeLevel?.let { "$it%" } ?: "", Modifier.width(48.dp), textAlign = TextAlign.Center)
				ControlButton(Icons.AutoMirrored.Filled.VolumeUp, "Volume up") { send { app.remote.command(sessionId, GeneralCommandType.VOLUME_UP) } }
			}
		}

		val queue = session.nowPlayingQueueFullItems.orEmpty()
		if (queue.size > 1) {
			Spacer(Modifier.height(16.dp))
			SectionTitle("Queue", Modifier.fillMaxWidth())
			queue.forEach { queued ->
				Text(
					listOfNotNull(queued.title, queued.subtitle).joinToString(" · "),
					style = MaterialTheme.typography.bodyMedium,
					color = if (queued.id == item?.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
					modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
				)
			}
		}
	}
}

@Composable
private fun SeekBar(positionMs: Long, durationMs: Long, paused: Boolean, canSeek: Boolean, fetchedAt: Long, onSeek: (Long) -> Unit) {
	var dragging by remember { mutableStateOf<Float?>(null) }
	var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
	LaunchedEffect(paused, fetchedAt) {
		while (!paused) {
			now = System.currentTimeMillis()
			delay(500)
		}
	}
	// Between polls, move the position along by wall-clock time while playing
	val estimated = if (paused) positionMs else positionMs + (now - fetchedAt).coerceIn(0, POLL_MS * 2)
	val duration = durationMs.coerceAtLeast(1)
	val shown = dragging?.let { (it * duration).toLong() } ?: estimated.coerceAtMost(duration)

	Column(Modifier.fillMaxWidth()) {
		Slider(
			value = (shown.toFloat() / duration).coerceIn(0f, 1f),
			onValueChange = { dragging = it },
			onValueChangeFinished = {
				dragging?.let { onSeek((it * duration).toLong()) }
				dragging = null
			},
			enabled = canSeek && durationMs > 0,
		)
		Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
			Text(formatDuration(shown), style = MaterialTheme.typography.labelMedium)
			Text(if (durationMs > 0) "-" + formatDuration(durationMs - shown) else "", style = MaterialTheme.typography.labelMedium)
		}
	}
}

@Composable
private fun ControlButton(icon: ImageVector, description: String, onClick: () -> Unit) {
	IconButton(onClick = onClick, modifier = Modifier.size(56.dp)) { Icon(icon, description, Modifier.size(32.dp)) }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateCompat() = collectAsState()

private const val POLL_MS = 2_000L
