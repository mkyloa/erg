package org.jellyfin.androidtv.ui.itemdetail

import androidx.core.view.isVisible
import androidx.leanback.widget.Row
import android.widget.FrameLayout
import org.jellyfin.androidtv.data.model.InfoItem
import org.jellyfin.sdk.model.api.BaseItemDto

class MyDetailsOverviewRow @JvmOverloads constructor(
	var item: BaseItemDto,
	var imageDrawable: String? = null,
	var summary: String? = null,
	var infoItem1: InfoItem? = null,
	var infoItem2: InfoItem? = null,
	var infoItem3: InfoItem? = null,
	var selectedMediaSourceIndex: Int = 0,
) : Row() {
	// Erg: shown in place of the text title when set
	var logoUrl: String? = null

	private val _actions = mutableListOf<FrameLayout>()
	val actions get() = _actions.toList()
	val visibleActions get() = _actions.count { it.isVisible }

	/** Erg: called when the visible buttons reach under the poster, so some can fold into More. */
	var onButtonsOverflow: Runnable? = null

	fun clearActions() = _actions.clear()
	fun addAction(button: FrameLayout) = _actions.add(button)
}
