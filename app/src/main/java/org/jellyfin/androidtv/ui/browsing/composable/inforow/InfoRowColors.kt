package org.jellyfin.androidtv.ui.browsing.composable.inforow

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import org.jellyfin.androidtv.ui.base.JellyfinTheme

/**
 * Colors used in the [BaseItemInfoRow]. Erg: taken from the theme; for themes without their own
 * Compose colors these come out as the old fixed white/black/green/red.
 */
object InfoRowColors {
	private const val CHIP_ALPHA = 0.7f

	/** Plain text (year, runtime, ends at). */
	val Transparent: Pair<Color, Color>
		@Composable get() = Color.Transparent to JellyfinTheme.colorScheme.text

	/** Filled chip (rating, resolution, codecs). */
	val Default: Pair<Color, Color>
		@Composable get() = JellyfinTheme.colorScheme.highlight.copy(alpha = CHIP_ALPHA) to JellyfinTheme.colorScheme.onHighlight

	/** "Continuing" and similar good-news chips. */
	val Green: Pair<Color, Color>
		@Composable get() = JellyfinTheme.colorScheme.successDim.copy(alpha = CHIP_ALPHA) to JellyfinTheme.colorScheme.text

	/** "Ended" and similar chips. */
	val Red: Pair<Color, Color>
		@Composable get() = JellyfinTheme.colorScheme.error.copy(alpha = CHIP_ALPHA) to JellyfinTheme.colorScheme.text
}
