package dev.erg.remote.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Gruvbox dark palette (github.com/morhetz/gruvbox, MIT), the same values as Erg's colors_gruvbox.xml. */
object Gruvbox {
	val bg0h = Color(0xFF1D2021)
	val bg0 = Color(0xFF282828)
	val bg1 = Color(0xFF3C3836)
	val bg2 = Color(0xFF504945)
	val bg3 = Color(0xFF665C54)
	val bg4 = Color(0xFF7C6F64)
	val gray = Color(0xFF928374)
	val fg = Color(0xFFEBDBB2)
	val fg2 = Color(0xFFD5C4A1)
	val fg3 = Color(0xFFBDAE93)
	val fg4 = Color(0xFFA89984)
	val red = Color(0xFFFB4934)
	val green = Color(0xFFB8BB26)
	val yellow = Color(0xFFFABD2F)
	val blue = Color(0xFF83A598)
	val purple = Color(0xFFD3869B)
	val aqua = Color(0xFF8EC07C)
	val orange = Color(0xFFFE8019)
}

private val GruvboxDark = darkColorScheme(
	primary = Gruvbox.yellow,
	onPrimary = Gruvbox.bg0,
	primaryContainer = Gruvbox.bg2,
	onPrimaryContainer = Gruvbox.fg,
	secondary = Gruvbox.aqua,
	onSecondary = Gruvbox.bg0,
	secondaryContainer = Gruvbox.bg2,
	onSecondaryContainer = Gruvbox.fg,
	tertiary = Gruvbox.blue,
	onTertiary = Gruvbox.bg0,
	tertiaryContainer = Gruvbox.bg2,
	onTertiaryContainer = Gruvbox.fg,
	background = Gruvbox.bg0,
	onBackground = Gruvbox.fg,
	surface = Gruvbox.bg0,
	onSurface = Gruvbox.fg,
	surfaceVariant = Gruvbox.bg1,
	onSurfaceVariant = Gruvbox.fg4,
	surfaceContainerLowest = Gruvbox.bg0h,
	surfaceContainerLow = Gruvbox.bg0,
	surfaceContainer = Gruvbox.bg1,
	surfaceContainerHigh = Gruvbox.bg1,
	surfaceContainerHighest = Gruvbox.bg2,
	outline = Gruvbox.bg4,
	outlineVariant = Gruvbox.bg2,
	error = Gruvbox.red,
	onError = Gruvbox.bg0,
	inverseSurface = Gruvbox.fg,
	inverseOnSurface = Gruvbox.bg0,
	scrim = Color(0xAA1D2021),
)

@Composable
fun ErgTheme(content: @Composable () -> Unit) {
	MaterialTheme(colorScheme = GruvboxDark, content = content)
}
