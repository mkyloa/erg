package org.jellyfin.androidtv.ui.playback

class PlaybackControllerContainer {
	var playbackController: PlaybackController? = null

	/** erg: true while the video player is in the background, waiting to continue when erg comes back. */
	var playerInBackground = false
}
