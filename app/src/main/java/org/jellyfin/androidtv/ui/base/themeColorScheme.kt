package org.jellyfin.androidtv.ui.base

import android.content.Context
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.annotation.AttrRes
import androidx.annotation.StyleRes
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import org.jellyfin.androidtv.R

/**
 * Erg: Compose colors built from an XML app theme, so Compose screens match the leanback screens
 * for every theme, not just the ones with a hand-written scheme. Anything a theme doesn't set keeps
 * the value from [fallback].
 */
fun xmlThemeColorScheme(context: Context, @StyleRes style: Int, fallback: ColorScheme = colorScheme()): ColorScheme {
	val themed = ContextThemeWrapper(context, style)
	fun color(@AttrRes attr: Int): Color? = themed.resolveColor(attr)

	val background = color(android.R.attr.windowBackground) ?: color(R.attr.defaultBackground) ?: fallback.background
	val text = color(R.attr.textColorPrimary) ?: color(android.R.attr.textColorPrimary) ?: fallback.text
	val textMuted = color(R.attr.textColorSecondary) ?: color(android.R.attr.textColorSecondary) ?: fallback.textMuted
	val accent = color(androidx.appcompat.R.attr.colorAccent) ?: color(android.R.attr.colorAccent)
	val button = color(R.attr.buttonDefaultNormalBackground) ?: fallback.button
	val buttonHighlight = color(R.attr.buttonDefaultHighlightBackground)
	val surface = color(R.attr.surfaceColor) ?: fallback.surface
	val progressBackground = color(R.attr.progressBackground)
	val progressPrimary = color(R.attr.progressPrimary)
	val progressSecondary = color(R.attr.progressSecondary)
	val inputStroke = color(R.attr.inputDefaultStrokeColor)

	return fallback.copy(
		background = background,
		onBackground = text,
		button = button,
		onButton = color(R.attr.buttonTextColor) ?: text,
		// The focused button and tile is a solid fill in the text color, as in the gruvbox scheme
		buttonFocused = text,
		onButtonFocused = background,
		buttonDisabled = button.copy(alpha = 0.2f),
		onButtonDisabled = textMuted.copy(alpha = 0.6f),
		buttonActive = (accent ?: text).copy(alpha = 0.3f),
		onButtonActive = text,
		input = button,
		onInput = text,
		inputFocused = inputStroke ?: accent ?: fallback.inputFocused,
		onInputFocused = text,
		rangeControlBackground = progressBackground ?: fallback.rangeControlBackground,
		rangeControlFill = progressPrimary ?: accent ?: fallback.rangeControlFill,
		rangeControlKnob = text,
		seekbarBuffer = progressSecondary ?: fallback.seekbarBuffer,
		badge = accent ?: fallback.badge,
		onBadge = background,
		listHeader = text,
		listOverline = textMuted,
		listHeadline = text,
		listCaption = textMuted,
		listButtonFocused = buttonHighlight ?: fallback.listButtonFocused,
		surface = surface,
		scrim = background.copy(alpha = 0.67f),
		text = text,
		textMuted = textMuted,
		highlight = text,
		onHighlight = background,
		control = accent ?: fallback.control,
		controlOutline = textMuted,
		onControl = background,
	)
}

private fun Context.resolveColor(@AttrRes attr: Int): Color? {
	val value = TypedValue()
	if (!theme.resolveAttribute(attr, value, true)) return null
	val argb = when {
		value.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT -> value.data
		value.resourceId != 0 -> runCatching { ContextCompat.getColor(this, value.resourceId) }.getOrNull()
		else -> null
	} ?: return null
	return Color(argb)
}
