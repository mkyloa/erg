package org.jellyfin.androidtv.ui.settings.compat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.jellyfin.androidtv.util.applyTheme
import org.jellyfin.androidtv.ui.navigation.ProvideRouter
import org.jellyfin.androidtv.ui.settings.composable.SettingsDialog
import org.jellyfin.androidtv.ui.settings.composable.SettingsRouterContent
import org.jellyfin.androidtv.ui.settings.routes
import org.koin.compose.viewmodel.koinActivityViewModel

@Composable
fun MainActivitySettings() {
	val viewModel = koinActivityViewModel<SettingsViewModel>()
	val visible by viewModel.visible.collectAsState()
	val startRoute by viewModel.startRoute.collectAsState()

	// Erg: Compose screens follow a theme change at once, the XML screens only after the activity
	// is recreated, which used to wait for the next resume. Apply it as the settings close (not
	// while they're open, which would close them mid-change).
	val context = androidx.compose.ui.platform.LocalContext.current
	val activity = remember(context) {
		generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
			.firstNotNullOfOrNull { it as? androidx.fragment.app.FragmentActivity }
	}
	var wasVisible by remember { androidx.compose.runtime.mutableStateOf(visible) }
	androidx.compose.runtime.LaunchedEffect(visible) {
		if (wasVisible && !visible) activity?.applyTheme()
		wasVisible = visible
	}

	// Re-create the router when asked to open on a different screen
	key(startRoute) {
		ProvideRouter(routes, startRoute) {
			SettingsDialog(
				visible = visible,
				onDismissRequest = { viewModel.hide() }
			) {
				SettingsRouterContent()
			}
		}
	}
}
