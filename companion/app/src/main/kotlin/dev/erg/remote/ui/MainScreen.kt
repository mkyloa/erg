package dev.erg.remote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import dev.erg.remote.AppContainer
import dev.erg.remote.ui.account.AccountScreen
import dev.erg.remote.ui.components.LocalSnackbar
import dev.erg.remote.ui.library.HomeScreen
import dev.erg.remote.ui.library.ItemScreen
import dev.erg.remote.ui.library.ItemsScreen
import dev.erg.remote.ui.library.SearchScreen
import dev.erg.remote.ui.nav.LocalEntry
import dev.erg.remote.ui.nav.LocalNavigator
import dev.erg.remote.ui.nav.Navigator
import dev.erg.remote.ui.nav.Screen
import dev.erg.remote.ui.nav.Tab
import dev.erg.remote.ui.remote.LocalTvTarget
import dev.erg.remote.ui.remote.RemoteScreen
import dev.erg.remote.ui.remote.TvTargetRequest
import dev.erg.remote.ui.remote.TvTargetSheet
import dev.erg.remote.ui.seerr.DiscoverScreen
import dev.erg.remote.ui.seerr.SeerrDetailScreen
import kotlinx.coroutines.launch

private data class TabSpec(val tab: Tab, val label: String, val icon: ImageVector)

private val tabs = listOf(
	TabSpec(Tab.Home, "Home", Icons.Default.Home),
	TabSpec(Tab.Search, "Search", Icons.Default.Search),
	TabSpec(Tab.Remote, "Remote", Icons.Default.SettingsRemote),
	TabSpec(Tab.Discover, "Discover", Icons.Default.Explore),
)

@Composable
fun MainScreen(app: AppContainer, navigator: Navigator, onExit: () -> Unit) {
	val snackbar = remember { SnackbarHostState() }
	val scope = rememberCoroutineScope()
	val saveable = rememberSaveableStateHolder()
	var tvRequest by remember { mutableStateOf<TvTargetRequest?>(null) }

	BackHandler(enabled = navigator.canGoBack) { if (!navigator.back()) onExit() }

	CompositionLocalProvider(
		LocalNavigator provides navigator,
		LocalSnackbar provides snackbar,
		LocalTvTarget provides { tvRequest = it },
	) {
		Scaffold(
			snackbarHost = { SnackbarHost(snackbar) },
			bottomBar = {
				NavigationBar {
					tabs.forEach { spec ->
						NavigationBarItem(
							selected = navigator.tab == spec.tab,
							onClick = { navigator.select(spec.tab) },
							icon = { Icon(spec.icon, null) },
							label = { Text(spec.label) },
						)
					}
				}
			},
		) { padding ->
			Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
				val entry = navigator.current
				saveable.SaveableStateProvider(entry.key) {
					CompositionLocalProvider(LocalEntry provides entry) {
						when (val screen = entry.screen) {
							Screen.Home -> HomeScreen(app)
							Screen.Search -> SearchScreen(app)
							Screen.Remote -> RemoteScreen(app)
							Screen.Discover -> DiscoverScreen(app)
							Screen.Account -> AccountScreen(app)
							is Screen.Items -> ItemsScreen(app, screen.parentId, screen.title)
							is Screen.Item -> ItemScreen(app, screen.itemId)
							is Screen.SeerrDetail -> SeerrDetailScreen(app, screen.tmdbId, screen.isMovie)
						}
					}
				}
			}
		}

		TvTargetSheet(
			remote = app.remote,
			request = tvRequest,
			onDismiss = { tvRequest = null },
			onResult = { message -> scope.launch { snackbar.showSnackbar(message) } },
		)
	}
}
