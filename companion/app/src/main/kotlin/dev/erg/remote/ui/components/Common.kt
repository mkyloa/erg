package dev.erg.remote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.erg.remote.ui.theme.Gruvbox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("No snackbar host") }

/** Runs a one-off action (a remote command, a request) and reports failures in the snackbar. */
fun CoroutineScope.action(snackbar: SnackbarHostState, success: String? = null, block: suspend () -> Unit) = launch {
	try {
		block()
		if (success != null) snackbar.showSnackbar(success)
	} catch (err: CancellationException) {
		throw err
	} catch (err: Exception) {
		snackbar.showSnackbar(err.friendlyMessage())
	}
}

@Composable
fun <T> LoadContent(loader: Loader<T>, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
	when (val state = loader.state) {
		Load.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
		is Load.Failed -> ErrorBox(state.message, modifier, onRetry = loader::reload)
		is Load.Ok -> content(state.value)
	}
}

@Composable
fun ErrorBox(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
	Column(
		modifier.fillMaxSize().padding(32.dp),
		verticalArrangement = Arrangement.Center,
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
		if (onRetry != null) {
			Spacer(Modifier.height(16.dp))
			Button(onClick = onRetry) { Text("Retry") }
		}
	}
}

@Composable
fun EmptyBox(message: String, modifier: Modifier = Modifier) = ErrorBox(message, modifier)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
	Text(
		text,
		style = MaterialTheme.typography.titleMedium,
		color = MaterialTheme.colorScheme.primary,
		modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
	)
}

/** Remote image with a flat placeholder in the Gruvbox surface color. */
@Composable
fun RemoteImage(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
	Box(modifier.background(Gruvbox.bg1)) {
		if (url != null) AsyncImage(model = url, contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize())
	}
}

/** A poster tile with a title and subtitle under it. */
@Composable
fun PosterCard(
	title: String,
	subtitle: String?,
	imageUrl: String?,
	modifier: Modifier = Modifier,
	width: Dp? = 120.dp,
	aspectRatio: Float = 2f / 3f,
	progress: Float? = null,
	badge: String? = null,
	onClick: () -> Unit,
) {
	val sized = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
	Column(sized.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(bottom = 4.dp)) {
		Box {
			RemoteImage(imageUrl, Modifier.fillMaxWidth().aspectRatio(aspectRatio).clip(RoundedCornerShape(8.dp)))
			if (progress != null && progress > 0f) {
				Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Gruvbox.bg0h.copy(alpha = 0.7f))) {
					Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(Gruvbox.yellow))
				}
			}
			if (badge != null) {
				Text(
					badge,
					style = MaterialTheme.typography.labelSmall,
					color = Gruvbox.bg0,
					modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
						.background(Gruvbox.aqua, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
				)
			}
		}
		Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp))
		if (!subtitle.isNullOrBlank()) {
			Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp))
		}
	}
}
