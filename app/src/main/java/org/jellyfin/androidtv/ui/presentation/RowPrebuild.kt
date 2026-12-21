package org.jellyfin.androidtv.ui.presentation

import android.view.KeyEvent
import android.view.View
import androidx.leanback.app.RowsSupportFragment
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.VerticalGridView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// How many screen heights of rows below the visible area are kept built
private const val PREBUILT_SCREENS = 4
private const val PREBUILD_STEP_MILLIS = 300L

/**
 * Erg: build the rows below the screen ahead of time instead of when they scroll into view.
 * Building a row of cards takes several frames' worth of work on a TV, which was a visible hitch
 * on every move down to a new row.
 *
 * The area grows in steps once the rows have content, so the building is spread over many short
 * pauses while the screen settles rather than one long freeze when it opens. Safe to call before
 * the fragment has a view.
 */
fun RowsSupportFragment.prebuildRows() {
	viewLifecycleOwnerLiveData.observe(this) { owner ->
		if (owner != null) verticalGridView?.let { grid -> keepUpInsideRows(grid) }
		owner?.lifecycleScope?.launch {
			val screen = resources.displayMetrics.heightPixels
			var space = 0
			while (space < screen * PREBUILT_SCREENS) {
				delay(PREBUILD_STEP_MILLIS)
				if ((adapter?.size() ?: 0) == 0) continue
				space += screen / 2
				verticalGridView?.setExtraLayoutSpace(space)
			}
		}
	}
}

/**
 * Erg: Up from a row that has rows above it must land on one of them, never outside the list.
 *
 * The screen is hosted in Compose, whose root handles the D-pad before the views' own focus
 * search runs: it picks the nearest focusable straight above on the whole screen. That is the
 * row above only while its selected card lines up with the focused one. After scrolling a row
 * sideways it no longer does, and the toolbar (straight above) won instead, with the rows in
 * between out of reach. So take Up here first, using leanback's own search.
 */
private fun RowsSupportFragment.keepUpInsideRows(grid: VerticalGridView) {
	grid.setOnKeyInterceptListener { event ->
		if (event.keyCode != KeyEvent.KEYCODE_DPAD_UP || event.action != KeyEvent.ACTION_DOWN) return@setOnKeyInterceptListener false
		val position = grid.selectedPosition
		// From the first row Up leaves the list as before
		if (position <= 0) return@setOnKeyInterceptListener false
		val focused = grid.findFocus() ?: return@setOnKeyInterceptListener false

		val next = focused.focusSearch(View.FOCUS_UP)
		when {
			// Leanback keeps focus in place while it scrolls (or scrolls to an unbuilt row itself)
			next === focused -> true
			next != null && generateSequence(next) { it.parent as? View }.any { it === grid } -> {
				next.requestFocus(View.FOCUS_UP)
				true
			}
			else -> {
				// The search found nothing in the list: go to the nearest row above with content
				val target = (position - 1 downTo 0).firstOrNull { index ->
					val row = adapter?.get(index)
					row !is ListRow || row.adapter.size() > 0
				} ?: return@setOnKeyInterceptListener false
				val rowView = grid.layoutManager?.findViewByPosition(target)
				if (rowView == null || !rowView.requestFocus()) grid.setSelectedPositionSmooth(target)
				true
			}
		}
	}
}
