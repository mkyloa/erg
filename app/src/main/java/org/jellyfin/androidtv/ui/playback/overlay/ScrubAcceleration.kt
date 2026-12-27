package org.jellyfin.androidtv.ui.playback.overlay

import kotlin.math.max
import kotlin.math.min

/**
 * Erg: how far the seek bar moves for each event of a held left/right key.
 *
 * A tap, and the first moment of a hold, move one step at a time, so a nearby scene can be hit
 * exactly. After that the speed ramps up to one that crosses the whole video in [FULL_SWEEP_MS]:
 * the other end of a film is a few seconds away, while a short episode never gets faster than it
 * can be stopped in. The speed follows the time the key has been held, not the number of events,
 * because remotes repeat at different rates.
 *
 * @param stepMs the distance of one step
 * @param durationMs the length of the video
 */
class ScrubAcceleration(
	private val stepMs: Long,
	private val durationMs: Long,
) {
	companion object {
		/** A hold shorter than this moves one step per event, as a row of taps would. */
		const val RAMP_START_MS = 600L

		/** A hold this long has reached the top speed. */
		const val RAMP_END_MS = 2600L

		/** The top speed crosses the whole video in this time. */
		const val FULL_SWEEP_MS = 6000L

		/** Longer gaps between events count as this, so a hiccup doesn't turn into a leap. */
		const val MAX_EVENT_GAP_MS = 150L
	}

	// The part of a step the speed has earned but that hasn't been moved yet
	private var carry = 0.0

	/** Call when a key goes down: each hold starts slow again. */
	fun reset() {
		carry = 0.0
	}

	/**
	 * @param holdMs how long the key has been down
	 * @param sinceLastMs the time since the previous event of this hold
	 * @return the number of steps to move for this event, at least one
	 */
	fun stepsFor(holdMs: Long, sinceLastMs: Long): Int {
		if (stepMs <= 0 || durationMs <= 0 || holdMs <= RAMP_START_MS) return 1

		val ramp = min(1.0, (holdMs - RAMP_START_MS).toDouble() / (RAMP_END_MS - RAMP_START_MS))
		// In milliseconds of video per millisecond held. Easing in keeps the start of the ramp gentle.
		val speed = durationMs.toDouble() / FULL_SWEEP_MS * ramp * ramp
		carry += speed * sinceLastMs.coerceIn(0, MAX_EVENT_GAP_MS) / stepMs

		val steps = max(1, carry.toInt())
		carry = max(0.0, carry - steps)
		return steps
	}
}
