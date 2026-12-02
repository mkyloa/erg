package org.jellyfin.androidtv.ui.playback.overlay

import android.content.Context
import android.graphics.Paint
import android.util.TypedValue
import android.view.View
import androidx.core.content.ContextCompat
import androidx.leanback.widget.SeekBar
import org.jellyfin.androidtv.R
import timber.log.Timber

/**
 * Erg: leanback's seek bar draws its knob in plain white and its unplayed track in grey, with no
 * API to change them (only the played and buffered parts follow the theme). Repaint both from the
 * theme: the knob in focusBorderColor, the track in progressBackground. The fields are kept from
 * minification in proguard-rules.pro; if they can't be reached the bar keeps leanback's colors.
 */
object PlayerSeekBarTheme {
	@JvmStatic
	fun apply(row: View) {
		val bar = row.findViewById<SeekBar>(androidx.leanback.R.id.playback_progress) ?: return
		val context = bar.context
		setPaintColor(bar, "mKnobPaint", context.themeColor(R.attr.focusBorderColor))
		setPaintColor(bar, "mBackgroundPaint", context.themeColor(R.attr.progressBackground))
		bar.invalidate()
	}

	/** Resolves a color attribute, either a color value or a color resource. */
	@JvmStatic
	fun Context.themeColor(attr: Int): Int? {
		val value = TypedValue()
		if (!theme.resolveAttribute(attr, value, true)) return null
		return when {
			value.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT -> value.data
			value.resourceId != 0 -> runCatching { ContextCompat.getColor(this, value.resourceId) }.getOrNull()
			else -> null
		}
	}

	private fun setPaintColor(bar: SeekBar, field: String, color: Int?) {
		if (color == null) return
		runCatching {
			val paint = SeekBar::class.java.getDeclaredField(field).apply { isAccessible = true }.get(bar) as Paint
			paint.color = color
		}.onFailure { Timber.w(it, "Could not theme the seek bar's $field") }
	}
}
