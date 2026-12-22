package org.jellyfin.androidtv.ui.playback

class PlaybackControllerContainer {
	var playbackController: PlaybackController? = null

	/** Erg: true while the video player is in the background, waiting to continue when Erg comes back. */
	var playerInBackground = false
}
