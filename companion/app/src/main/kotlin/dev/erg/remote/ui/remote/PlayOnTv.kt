package dev.erg.remote.ui.remote

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.erg.remote.data.RemoteRepository
import dev.erg.remote.data.displayName
import dev.erg.remote.data.isLikelyErg
import dev.erg.remote.ui.components.friendlyMessage
import dev.erg.remote.ui.library.title
import dev.erg.remote.ui.theme.Gruvbox
import kotlinx.coroutines.CancellationException
import org.jellyfin.sdk.model.api.SessionInfoDto

/**
 * Sends something to the chosen TV. When the last-used TV is online the action runs right away;
 * otherwise (or when [forcePicker]) a sheet lists the controllable sessions first.
 */
class TvTargetRequest(val forcePicker: Boolean = false, val action: suspend (SessionInfoDto) -> String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvTargetSheet(
	remote: RemoteRepository,
	request: TvTargetRequest?,
	onDismiss: () -> Unit,
	onResult: (String) -> Unit,
) {
	if (request == null) return
	var sessions by remember(request) { mutableStateOf<List<SessionInfoDto>?>(null) }
	var error by remember(request) { mutableStateOf<String?>(null) }
	var showPicker by remember(request) { mutableStateOf(false) }
	var attempt by remember(request) { mutableIntStateOf(0) }

	suspend fun run(session: SessionInfoDto) {
		try {
			remote.selectTarget(session)
			onResult(request.action(session))
		} catch (err: CancellationException) {
			throw err
		} catch (err: Exception) {
			onResult(err.friendlyMessage())
		}
		onDismiss()
	}

	LaunchedEffect(request, attempt) {
		try {
			val list = remote.sessions()
			sessions = list
			val target = list.firstOrNull { it.deviceId == remote.targetDeviceId.value }
			when {
				!request.forcePicker && target != null -> run(target)
				!request.forcePicker && list.size == 1 -> run(list.single())
				else -> showPicker = true
			}
		} catch (err: CancellationException) {
			throw err
		} catch (err: Exception) {
			error = err.friendlyMessage()
			showPicker = true
		}
	}

	if (!showPicker) return
	var chosen by remember(request) { mutableStateOf<SessionInfoDto?>(null) }
	LaunchedEffect(chosen) { chosen?.let { run(it) } }

	ModalBottomSheet(onDismissRequest = onDismiss) {
		Column(Modifier.padding(bottom = 24.dp)) {
			Text("Choose a TV", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
			val list = sessions
			when {
				error != null -> {
					Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(24.dp))
					TextButton(onClick = { error = null; attempt++ }, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Retry") }
				}
				list == null -> CircularProgressIndicator(Modifier.padding(24.dp).align(Alignment.CenterHorizontally))
				list.isEmpty() -> Text(
					"No TV is available. Open Erg on your TV, signed in as the same user, and try again.",
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					modifier = Modifier.padding(24.dp),
				)
				else -> LazyColumn {
					items(list, key = { it.id.orEmpty() }) { session ->
						SessionRow(session, selected = session.deviceId == remote.targetDeviceId.value, onClick = { chosen = session })
					}
				}
			}
		}
	}
}

@Composable
fun SessionRow(session: SessionInfoDto, selected: Boolean, onClick: () -> Unit) {
	Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
		Icon(Icons.Default.Tv, null, tint = if (session.isLikelyErg) Gruvbox.yellow else MaterialTheme.colorScheme.onSurfaceVariant)
		Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
			Text(session.displayName, style = MaterialTheme.typography.bodyLarge)
			val playing = session.nowPlayingItem
			Text(
				if (playing != null) "Playing ${playing.title}" else listOfNotNull(session.userName, session.applicationVersion?.let { "v$it" }).joinToString(" · "),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
		}
		if (selected) Icon(Icons.Default.CheckCircle, "Current TV", tint = Gruvbox.aqua)
	}
}

/** Opens the TV picker (or acts straight away on the current TV); provided by the main scaffold. */
val LocalTvTarget = androidx.compose.runtime.staticCompositionLocalOf<(TvTargetRequest) -> Unit> { error("No TV target host") }
