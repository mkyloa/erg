package org.jellyfin.androidtv.ui.composable.item

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import org.jellyfin.androidtv.ui.base.JellyfinTheme

@Composable
@Stable
fun ItemCard(
	modifier: Modifier = Modifier,
	image: @Composable BoxScope.() -> Unit,
	overlay: (@Composable BoxScope.() -> Unit)? = null,
	shape: Shape = rememberCardShape(),
	// Erg: false while an opaque image fills the card. The surface would be painted and then
	// completely covered, and on TV GPUs every extra layer under a row of posters costs frame time.
	// Read while drawing, so a change repaints the card without recomposing it.
	showSurface: () -> Boolean = { true },
) {
	val surface = JellyfinTheme.colorScheme.surface
	Box(
		modifier = modifier
			.clip(shape)
			.drawBehind { if (showSurface()) drawRect(surface) }
	) {
		image()

		if (overlay != null) {
			Box(
				modifier = Modifier.fillMaxSize(),
				content = overlay
			)
		}
	}
}
