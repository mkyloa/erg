package org.jellyfin.androidtv.ui.playback.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.leanback.widget.SeekBar
import kotlin.math.roundToInt

/**
 * erg: makes leanback's seek bar answer the remote while scrubbing. On its own the bar jumps to
 * each new position, which for one step of a long film is a pixel or two, so a press can go
 * unseen. Here the knob swells for as long as left or right is down, as if it were held, and
 * glides to each new position instead of jumping there.
 *
 * Leanback keeps its seek bar to itself, with no other way to reach the one in the player's row.
 */
@SuppressLint("RestrictedApi", "PrivateResource")
class SeekBarMotion(val bar: SeekBar) {
	private companion object {
		const val GLIDE_MS = 140L
		const val GRAB_MS = 90L
		const val RELEASE_MS = 220L
		const val GRABBED_SCALE = 1.7f
	}

	// SeekBar has no getter for its knob size, which it takes from this dimension
	private val restRadius = bar.resources.getDimensionPixelSize(androidx.leanback.R.dimen.lb_playback_transport_progressbar_active_radius)
	private var radius = restRadius.toFloat()
	private var shownProgress = bar.progress
	private var glide: ValueAnimator? = null
	private var swell: ValueAnimator? = null

	/** Scrubbing begins: the next [moved] glides from where the bar is now. */
	fun start() {
		glide?.cancel()
		shownProgress = bar.progress
	}

	/** The bar was just set to a new position: glide there from the one on screen. */
	fun moved() {
		val target = bar.progress
		glide?.cancel()
		if (target == shownProgress) return

		bar.progress = shownProgress
		glide = ValueAnimator.ofInt(shownProgress, target).apply {
			duration = GLIDE_MS
			interpolator = DecelerateInterpolator()
			addUpdateListener {
				shownProgress = it.animatedValue as Int
				bar.progress = shownProgress
			}
			start()
		}
	}

	/** Left or right went down. */
	fun grab() = swellTo(restRadius * GRABBED_SCALE, GRAB_MS, overshoot = false)

	/** Left or right was let go. */
	fun release() = swellTo(restRadius.toFloat(), RELEASE_MS, overshoot = true)

	/** Scrubbing is over: the bar shows the player's position again. */
	fun finish() {
		// Not cancelled, which would leave the bar partway until the player's next progress update
		glide?.end()
		glide = null
		swell?.cancel()
		swell = null
		setRadius(restRadius.toFloat())
	}

	private fun swellTo(target: Float, duration: Long, overshoot: Boolean) {
		swell?.cancel()
		if (radius == target) return

		swell = ValueAnimator.ofFloat(radius, target).apply {
			this.duration = duration
			interpolator = if (overshoot) OvershootInterpolator() else DecelerateInterpolator()
			addUpdateListener { setRadius(it.animatedValue as Float) }
			start()
		}
	}

	private fun setRadius(value: Float) {
		radius = value
		bar.setActiveRadius(value.roundToInt())
	}
}
