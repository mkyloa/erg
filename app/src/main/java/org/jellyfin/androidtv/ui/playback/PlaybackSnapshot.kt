package org.jellyfin.androidtv.ui.playback

import android.os.Bundle
import org.jellyfin.androidtv.util.createBundle

/**
 * What the video player needs to continue where it was. The player gives up its decoder while Erg is
 * in the background, and starts again from this when Erg comes back.
 */
data class PlaybackSnapshot(
	val positionMs: Int,
	val paused: Boolean,
	/** Null when playback hadn't started yet, the player then picks the tracks itself. */
	val tracks: Tracks?,
) {
	/** Jellyfin stream indexes, -1 for no subtitle. [audio] is null when it isn't known. */
	data class Tracks(val audio: Int?, val subtitle: Int, val secondSubtitle: Int)

	fun toBundle() = createBundle {
		putInt(KEY_POSITION, positionMs)
		putBoolean(KEY_PAUSED, paused)
		if (tracks == null) return@createBundle
		tracks.audio?.let { putInt(KEY_AUDIO, it) }
		putInt(KEY_SUBTITLE, tracks.subtitle)
		putInt(KEY_SECOND_SUBTITLE, tracks.secondSubtitle)
	}

	companion object {
		private const val KEY_POSITION = "position"
		private const val KEY_PAUSED = "paused"
		private const val KEY_AUDIO = "audio"
		private const val KEY_SUBTITLE = "subtitle"
		private const val KEY_SECOND_SUBTITLE = "secondSubtitle"

		@JvmStatic
		fun fromBundle(bundle: Bundle) = PlaybackSnapshot(
			positionMs = bundle.getInt(KEY_POSITION),
			paused = bundle.getBoolean(KEY_PAUSED),
			tracks = if (!bundle.containsKey(KEY_SUBTITLE)) null else Tracks(
				audio = if (bundle.containsKey(KEY_AUDIO)) bundle.getInt(KEY_AUDIO) else null,
				subtitle = bundle.getInt(KEY_SUBTITLE),
				secondSubtitle = bundle.getInt(KEY_SECOND_SUBTITLE, -1),
			),
		)
	}
}
