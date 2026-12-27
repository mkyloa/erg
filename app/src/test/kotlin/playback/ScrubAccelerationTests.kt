package org.jellyfin.androidtv.ui.playback

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.ui.playback.overlay.ScrubAcceleration

class ScrubAccelerationTests : FunSpec({
	val step = 10_000L
	val film = 2 * 60 * 60 * 1000L
	val episode = 22 * 60 * 1000L

	/** Holds a key that repeats every [interval] ms and returns the distance covered after [heldMs]. */
	fun hold(acceleration: ScrubAcceleration, heldMs: Long, interval: Long = 50, firstRepeat: Long = 400): Long {
		acceleration.reset()
		var steps = 1L // the press itself
		var time = firstRepeat
		while (time <= heldMs) {
			steps += acceleration.stepsFor(time, interval)
			time += interval
		}
		return steps * step
	}

	test("the start of a hold moves one step per event") {
		val acceleration = ScrubAcceleration(step, film)
		acceleration.stepsFor(400, 50) shouldBe 1
		acceleration.stepsFor(ScrubAcceleration.RAMP_START_MS, 50) shouldBe 1
	}

	test("a long hold on a film moves several steps per event") {
		val acceleration = ScrubAcceleration(step, film)
		// 2 h in 6 s is 60 s of video per 50 ms
		acceleration.stepsFor(ScrubAcceleration.RAMP_END_MS, 50) shouldBe 6
		acceleration.stepsFor(10_000, 50) shouldBe 6
	}

	test("a film is crossed in a few seconds") {
		val acceleration = ScrubAcceleration(step, film)
		hold(acceleration, 6_000) shouldBeLessThan film
		hold(acceleration, 9_000) shouldBeInRange film..(2 * film)
	}

	test("a short episode never moves faster than one step per event") {
		val acceleration = ScrubAcceleration(step, episode)
		// 22 min in 6 s is 11 s of video per 50 ms: one step, the rest is carried over
		acceleration.stepsFor(5_000, 50) shouldBe 1
		acceleration.stepsFor(5_050, 50) shouldBe 1
	}

	test("the distance doesn't depend on how fast the remote repeats") {
		val fast = hold(ScrubAcceleration(step, film), 5_000, interval = 50)
		val slow = hold(ScrubAcceleration(step, film), 5_000, interval = 125)
		// Once past one step per event, speed is all that counts
		slow shouldBeInRange (fast * 8 / 10)..(fast * 12 / 10)
	}

	test("a pause between events doesn't turn into a leap") {
		val acceleration = ScrubAcceleration(step, film)
		acceleration.stepsFor(5_000, 5_000) shouldBe acceleration.also { it.reset() }.stepsFor(5_000, ScrubAcceleration.MAX_EVENT_GAP_MS)
	}

	test("each hold starts slow again") {
		val acceleration = ScrubAcceleration(step, film)
		acceleration.stepsFor(5_000, 50) shouldBeGreaterThan 1
		acceleration.reset()
		acceleration.stepsFor(450, 50) shouldBe 1
	}

	test("a video of unknown length moves one step per event") {
		ScrubAcceleration(step, 0).stepsFor(5_000, 50) shouldBe 1
		ScrubAcceleration(0, film).stepsFor(5_000, 50) shouldBe 1
	}
})
