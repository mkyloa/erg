package dev.erg.remote.ui.seerr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.erg.remote.AppContainer
import dev.erg.remote.seerr.SeerrClient
import dev.erg.remote.seerr.SeerrException
import dev.erg.remote.ui.components.friendlyMessage
import dev.erg.remote.ui.theme.Gruvbox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One-tap Seerr sign-in: Seerr starts a Jellyfin Quick Connect request, the phone approves the code
 * with its own Jellyfin session, then Seerr signs in as that user. Needs Quick Connect enabled in
 * Jellyfin and Seerr configured against the same Jellyfin server.
 */
suspend fun signInWithJellyfin(app: AppContainer) {
	val init = app.seerr.quickConnectInitiate()
	app.jellyfin.authorizeQuickConnect(init.code)
	repeat(QC_ATTEMPTS) {
		if (app.seerr.quickConnectCheck(init.secret)) {
			app.seerr.quickConnectAuthenticate(init.secret)
			return
		}
		delay(QC_POLL_MS)
	}
	throw SeerrException("Seerr didn't see the approval. Try again or use your password.")
}

/** Setting up Seerr: server address and sign-in. Shown on Discover until signed in, and on the account page. */
@Composable
fun SeerrSetup(app: AppContainer, modifier: Modifier = Modifier) {
	val scope = rememberCoroutineScope()
	var address by rememberSaveable { mutableStateOf(app.seerr.serverUrl.orEmpty()) }
	var username by rememberSaveable { mutableStateOf(app.jellyfin.account.value?.userName.orEmpty()) }
	var password by remember { mutableStateOf("") }
	var showPassword by rememberSaveable { mutableStateOf(false) }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }

	fun attempt(block: suspend () -> Unit) {
		if (busy) return
		val normalized = SeerrClient.normalizeUrl(address)
		if (normalized == null) {
			error = "Enter your Seerr address"
			return
		}
		app.seerr.serverUrl = normalized
		busy = true
		error = null
		scope.launch {
			try {
				block()
			} catch (err: CancellationException) {
				throw err
			} catch (err: Exception) {
				error = err.friendlyMessage()
			} finally {
				busy = false
			}
		}
	}

	Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
		Text("Seerr", style = MaterialTheme.typography.titleLarge, color = Gruvbox.yellow)
		Text(
			"Discover and request movies and shows, as on Erg. Requests are made as your Seerr user.",
			style = MaterialTheme.typography.bodyMedium,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
		)
		OutlinedTextField(
			value = address,
			onValueChange = { address = it },
			label = { Text("Seerr address") },
			placeholder = { Text("seerr.local:5055") },
			singleLine = true,
			keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
			modifier = Modifier.fillMaxWidth(),
		)
		error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
		Button(onClick = { attempt { signInWithJellyfin(app) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
			if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
			else Text("Sign in as ${app.jellyfin.account.value?.userName ?: "my Jellyfin user"}")
		}
		if (!showPassword) {
			TextButton(onClick = { showPassword = true }) { Text("Use a Jellyfin password instead") }
		} else {
			OutlinedTextField(
				value = username,
				onValueChange = { username = it },
				label = { Text("Jellyfin username") },
				singleLine = true,
				modifier = Modifier.fillMaxWidth(),
			)
			OutlinedTextField(
				value = password,
				onValueChange = { password = it },
				label = { Text("Password") },
				singleLine = true,
				visualTransformation = PasswordVisualTransformation(),
				keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
				modifier = Modifier.fillMaxWidth(),
			)
			OutlinedButton(
				onClick = { attempt { app.seerr.signInJellyfin(username.trim(), password) } },
				enabled = !busy && username.isNotBlank(),
				modifier = Modifier.fillMaxWidth(),
			) { Text("Sign in with password") }
		}
	}
}

@Composable
fun SeerrAccountSection(app: AppContainer) {
	val user by app.seerr.signedInUser.collectAsState()
	val scope = rememberCoroutineScope()
	LaunchedEffect(Unit) { runCatching { app.seerr.refreshUser() } }

	// Reading the user here recomposes this section when a sign-in or sign-out changes it
	if (user == null && !app.seerr.hasSession) {
		SeerrSetup(app)
		return
	}
	Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
		Text("Seerr", style = MaterialTheme.typography.titleLarge, color = Gruvbox.yellow)
		Text("Signed in as ${user?.name ?: "…"}", style = MaterialTheme.typography.bodyMedium)
		Text(app.seerr.serverUrl.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
		OutlinedButton(onClick = { scope.launch { app.seerr.signOut() } }) { Text("Sign out of Seerr") }
	}
}

private const val QC_ATTEMPTS = 10
private const val QC_POLL_MS = 1_000L
