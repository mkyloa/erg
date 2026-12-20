package dev.erg.remote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import dev.erg.remote.ui.MainScreen
import dev.erg.remote.ui.login.LoginScreen
import dev.erg.remote.ui.nav.Navigator
import dev.erg.remote.ui.theme.ErgTheme

class MainActivity : ComponentActivity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(0), navigationBarStyle = SystemBarStyle.dark(0))
		super.onCreate(savedInstanceState)
		val app = (application as ErgRemoteApp).container

		setContent {
			ErgTheme {
				val account by app.jellyfin.account.collectAsState()
				val navigator = remember { Navigator() }
				if (account == null) {
					navigator.reset()
					androidx.compose.material3.Surface { LoginScreen(app.jellyfin) }
				} else {
					MainScreen(app, navigator, onExit = ::finish)
				}
			}
		}
	}
}
