package dev.erg.remote.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.erg.remote.AppContainer
import dev.erg.remote.BuildConfig
import dev.erg.remote.ui.nav.LocalNavigator
import dev.erg.remote.ui.seerr.SeerrAccountSection
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(app: AppContainer) {
	val navigator = LocalNavigator.current
	val account by app.jellyfin.account.collectAsState()
	val scope = rememberCoroutineScope()

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("Account") },
				navigationIcon = { IconButton(onClick = { navigator.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
			)
		},
	) { padding ->
		Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
			ListItem(headlineContent = { Text(account?.userName.orEmpty()) }, supportingContent = { Text("Jellyfin user") })
			ListItem(headlineContent = { Text(account?.serverName.orEmpty()) }, supportingContent = { Text(account?.serverUrl.orEmpty()) })
			OutlinedButton(
				onClick = { scope.launch { app.seerr.signOut(); app.jellyfin.signOut() } },
				modifier = Modifier.fillMaxWidth().padding(16.dp),
			) {
				Icon(Icons.AutoMirrored.Filled.Logout, null)
				Text("Sign out", Modifier.padding(start = 8.dp))
			}
			HorizontalDivider()
			SeerrAccountSection(app)
			HorizontalDivider()
			ListItem(headlineContent = { Text("Erg Remote ${BuildConfig.VERSION_NAME}") }, supportingContent = { Text("Companion for the Erg Android TV app") })
		}
	}
}
