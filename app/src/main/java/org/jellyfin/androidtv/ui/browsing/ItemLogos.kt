package org.jellyfin.androidtv.ui.browsing

import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

/** Erg: which items show a logo in place of their text title. */
object ItemLogos {
	/**
	 * Episodes and seasons keep their text name: their logo would be the series' logo, which hides
	 * which season or episode it is and repeats on every card of a row.
	 */
	@JvmStatic
	fun usesOwnName(item: BaseItemDto?): Boolean =
		item?.type == BaseItemKind.EPISODE || item?.type == BaseItemKind.SEASON
}
