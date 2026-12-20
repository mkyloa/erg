package dev.erg.remote.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.erg.remote.AppContainer
import dev.erg.remote.ui.components.Load
import dev.erg.remote.ui.components.LoadContent
import dev.erg.remote.ui.components.PosterCard
import dev.erg.remote.ui.components.SectionTitle
import dev.erg.remote.ui.components.rememberLoader
import dev.erg.remote.ui.nav.LocalNavigator
import dev.erg.remote.ui.nav.Navigator
import dev.erg.remote.ui.nav.Screen
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ImageType

private data class HomeData(val resume: List<BaseItemDto>, val nextUp: List<BaseItemDto>, val libraries: List<BaseItemDto>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(app: AppContainer) {
	val navigator = LocalNavigator.current
	val loader = rememberLoader {
		coroutineScope {
			val resume = async { runCatching { app.library.resume() }.getOrDefault(emptyList()) }
			val nextUp = async { runCatching { app.library.nextUp() }.getOrDefault(emptyList()) }
			val libraries = async { app.library.libraries() }
			HomeData(resume.await(), nextUp.await(), libraries.await())
		}
	}
	val account = app.jellyfin.account.value

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text(account?.serverName ?: "Home") },
				actions = {
					IconButton(onClick = { navigator.push(Screen.Account) }) { Icon(Icons.Default.AccountCircle, "Account") }
				},
			)
		},
	) { padding ->
		PullToRefreshBox(isRefreshing = loader.state is Load.Loading, onRefresh = loader::reload, modifier = Modifier.fillMaxSize().padding(padding)) {
			LoadContent(loader) { data ->
				LazyColumn(state = rememberLazyListState(), contentPadding = PaddingValues(bottom = 16.dp)) {
					if (data.resume.isNotEmpty()) item { ItemRow("Continue watching", data.resume, app, wide = true) }
					if (data.nextUp.isNotEmpty()) item { ItemRow("Next up", data.nextUp, app, wide = true) }
					item { ItemRow("Libraries", data.libraries, app, wide = true) }
				}
			}
		}
	}
}

@Composable
fun ItemRow(title: String, items: List<BaseItemDto>, app: AppContainer, wide: Boolean = false) {
	val navigator = LocalNavigator.current
	SectionTitle(title)
	LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
		items(items, key = { it.id }) { item ->
			val image = if (wide) app.library.imageUrl(item, ImageType.THUMB) ?: app.library.imageUrl(item, ImageType.BACKDROP) ?: app.library.imageUrl(item)
			else app.library.imageUrl(item)
			PosterCard(
				title = item.title,
				subtitle = item.subtitle,
				imageUrl = image,
				width = if (wide) 220.dp else 120.dp,
				aspectRatio = if (wide) 16f / 9f else 2f / 3f,
				progress = item.watchProgress,
				onClick = { navigator.openItem(item) },
			)
		}
	}
}

fun Navigator.openItem(item: BaseItemDto) {
	if (item.isBrowsable) push(Screen.Items(item.id, item.name.orEmpty())) else push(Screen.Item(item.id))
}
