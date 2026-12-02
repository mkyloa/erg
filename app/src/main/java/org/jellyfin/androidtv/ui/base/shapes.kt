package org.jellyfin.androidtv.ui.base

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

object ShapeDefaults {
	val ExtraSmall: CornerBasedShape = RoundedCornerShape(4.0.dp)
	val Small: CornerBasedShape = RoundedCornerShape(8.0.dp)
	val Medium: CornerBasedShape = RoundedCornerShape(12.0.dp)
	val Large: CornerBasedShape = RoundedCornerShape(16.0.dp)
	val ExtraLarge: CornerBasedShape = RoundedCornerShape(28.0.dp)
}

@Immutable
data class Shapes(
	val extraSmall: CornerBasedShape = ShapeDefaults.ExtraSmall,
	val small: CornerBasedShape = ShapeDefaults.Small,
	val medium: CornerBasedShape = ShapeDefaults.Medium,
	val large: CornerBasedShape = ShapeDefaults.Large,
	val extraLarge: CornerBasedShape = ShapeDefaults.ExtraLarge,
)

/** Erg: all square, used while the card corner setting is Square (the default). */
private val SquareShapes = RoundedCornerShape(0.dp).let { Shapes(it, it, it, it, it) }

/**
 * Erg: panels, settings rows, popovers and dialogs follow Settings > Customization > Card corners:
 * square when cards are square, the original rounded set otherwise.
 */
internal fun currentAppShapes(): Shapes {
	val style = org.jellyfin.androidtv.ui.composable.item.CornerTarget.CARDS.picked.value
		?: runCatching {
			org.koin.mp.KoinPlatform.getKoinOrNull()?.getOrNull<org.jellyfin.androidtv.preference.UserPreferences>()
				?.get(org.jellyfin.androidtv.preference.UserPreferences.cardCorners)
		}.getOrNull()
	return if (style == null || style == org.jellyfin.androidtv.preference.constant.CornerStyle.SQUARE) SquareShapes else Shapes()
}

/** Set by [JellyfinTheme]; when absent the card corner setting decides. */
val LocalShapes = staticCompositionLocalOf<Shapes?> { null }
