package org.jellyfin.androidtv.ui.playback.mpv

/**
 * Maps Jellyfin media stream indexes to the container's own stream indexes (mpv's `ff-index`).
 *
 * Jellyfin numbers external streams (sidecar subtitle or audio files) in the same index space as
 * the streams inside the container, so every embedded stream after an external one is shifted up
 * by one. Counting the external indexes below a stream undoes that, whether the server lists
 * external streams first (current servers) or last.
 */
object MpvStreamIndex {
	/** The container stream index of the embedded stream with [jellyfinIndex]. */
	fun toContainer(jellyfinIndex: Int, externalIndexes: Collection<Int>): Int =
		jellyfinIndex - externalIndexes.count { it < jellyfinIndex }

	/** The Jellyfin index of the embedded stream at [containerIndex]. */
	fun toJellyfin(containerIndex: Int, externalIndexes: Collection<Int>): Int {
		var index = containerIndex
		for (external in externalIndexes.sorted()) {
			if (external <= index) index++ else break
		}
		return index
	}
}
