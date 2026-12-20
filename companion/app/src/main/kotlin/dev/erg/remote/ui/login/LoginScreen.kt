package dev.erg.remote.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.erg.remote.data.FoundServer
import dev.erg.remote.data.JellyfinRepository
import dev.erg.remote.ui.components.friendlyMessage
import dev.erg.remote.ui.theme.Gruvbox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(jellyfin: JellyfinRepository) {
	var server by remember { mutableStateOf<FoundServer?>(null) }

	Column(
		Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Spacer(Modifier.height(48.dp))
		Text("Erg Remote", style = MaterialTheme.typography.headlineLarge, color = Gruvbox.yellow)
		Text(
			"Browse your Jellyfin library, control Erg on your TV, and request titles through Seerr.",
			style = MaterialTheme.typography.bodyMedium,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			textAlign = TextAlign.Center,
			modifier = Modifier.padding(top = 8.dp, bottom = 32.dp),
		)

		val found = server
		if (found == null) {
			ServerStep(jellyfin, onFound = { server = it })
		} else {
			Text(found.name, style = MaterialTheme.typography.titleLarge)
			Text(found.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
			TextButton(onClick = { server = null }) { Text("Change server") }
			Spacer(Modifier.height(8.dp))
			SignInStep(jellyfin, found)
		}
	}
}

@Composable
private fun ServerStep(jellyfin: JellyfinRepository, onFound: (FoundServer) -> Unit) {
	var address by rememberSaveable { mutableStateOf(jellyfin.lastServerUrl.orEmpty()) }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	val scope = rememberCoroutineScope()

	fun connect() {
		if (address.isBlank() || busy) return
		busy = true
		error = null
		scope.launch {
			try {
				onFound(jellyfin.findServer(address))
			} catch (err: CancellationException) {
				throw err
			} catch (err: Exception) {
				error = err.friendlyMessage()
			} finally {
				busy = false
			}
		}
	}

	OutlinedTextField(
		value = address,
		onValueChange = { address = it },
		label = { Text("Server address") },
		placeholder = { Text("jellyfin.local:8096") },
		singleLine = true,
		isError = error != null,
		supportingText = { Text(error ?: "The address you use for Jellyfin in a browser") },
		keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
		keyboardActions = KeyboardActions(onGo = { connect() }),
		modifier = Modifier.fillMaxWidth(),
	)
	Spacer(Modifier.height(16.dp))
	Button(onClick = ::connect, enabled = !busy && address.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
		if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Connect")
	}
}

@Composable
private fun SignInStep(jellyfin: JellyfinRepository, server: FoundServer) {
	var tab by rememberSaveable { mutableIntStateOf(0) }
	PrimaryTabRow(selectedTabIndex = tab) {
		Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Quick Connect") })
		Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Password") })
	}
	Spacer(Modifier.height(24.dp))
	when (tab) {
		0 -> QuickConnect(jellyfin, server, onUnavailable = { tab = 1 })
		else -> Password(jellyfin, server)
	}
}

@Composable
private fun QuickConnect(jellyfin: JellyfinRepository, server: FoundServer, onUnavailable: () -> Unit) {
	var code by remember { mutableStateOf<String?>(null) }
	var error by remember { mutableStateOf<String?>(null) }
	var attempt by remember { mutableIntStateOf(0) }

	// Same flow as Erg's UserLoginQuickConnectFragment: initiate, poll until approved, then sign in
	LaunchedEffect(server, attempt) {
		code = null
		error = null
		try {
			val initial = jellyfin.quickConnectInitiate(server.address)
			code = initial.code
			val secret = initial.secret
			while (true) {
				delay(POLL_MS)
				if (jellyfin.quickConnectState(server.address, secret).authenticated) {
					jellyfin.signInQuickConnect(server, secret)
					break
				}
			}
		} catch (err: CancellationException) {
			throw err
		} catch (err: Exception) {
			error = err.friendlyMessage()
		}
	}

	Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
		val current = code
		when {
			error != null -> {
				Text(error!!, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
				Button(onClick = { attempt++ }) { Text("Try again") }
				TextButton(onClick = onUnavailable) { Text("Use password instead") }
			}
			current == null -> CircularProgressIndicator()
			else -> {
				Text(current.chunked(3).joinToString(" "), fontFamily = FontFamily.Monospace, fontSize = 40.sp, color = Gruvbox.yellow)
				Text(
					"Approve this code from a device that is already signed in: in Jellyfin's web or mobile app open " +
						"your profile, then Quick Connect, and enter the code.",
					textAlign = TextAlign.Center,
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
				Text("Waiting for approval…", style = MaterialTheme.typography.labelMedium)
			}
		}
	}
}

@Composable
private fun Password(jellyfin: JellyfinRepository, server: FoundServer) {
	var username by rememberSaveable { mutableStateOf("") }
	var password by remember { mutableStateOf("") }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	val scope = rememberCoroutineScope()

	fun signIn() {
		if (username.isBlank() || busy) return
		busy = true
		error = null
		scope.launch {
			try {
				jellyfin.signInPassword(server, username.trim(), password)
			} catch (err: CancellationException) {
				throw err
			} catch (err: Exception) {
				error = err.friendlyMessage()
				busy = false
			}
		}
	}

	OutlinedTextField(
		value = username,
		onValueChange = { username = it },
		label = { Text("Username") },
		singleLine = true,
		keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
		modifier = Modifier.fillMaxWidth(),
	)
	Spacer(Modifier.height(8.dp))
	OutlinedTextField(
		value = password,
		onValueChange = { password = it },
		label = { Text("Password") },
		singleLine = true,
		visualTransformation = PasswordVisualTransformation(),
		isError = error != null,
		supportingText = error?.let { { Text(it) } },
		keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
		keyboardActions = KeyboardActions(onGo = { signIn() }),
		modifier = Modifier.fillMaxWidth(),
	)
	Spacer(Modifier.height(16.dp))
	Button(onClick = ::signIn, enabled = !busy && username.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
		if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Sign in")
	}
}

private const val POLL_MS = 3_000L
