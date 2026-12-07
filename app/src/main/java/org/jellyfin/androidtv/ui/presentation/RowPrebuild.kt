package org.jellyfin.androidtv.ui.presentation

import androidx.leanback.app.RowsSupportFragment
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
