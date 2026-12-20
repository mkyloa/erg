package org.jellyfin.androidtv.ui.trailer

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.VideoStream

private fun video(id: String, resolution: String, format: MediaFormat, videoOnly: Boolean = true, delivery: DeliveryMethod = DeliveryMethod.PROGRESSIVE_HTTP) =
	VideoStream.Builder()
		.setId(id)
		.setContent("https://video/$id", true)
		.setMediaFormat(format)
		.setDeliveryMethod(delivery)
		.setIsVideoOnly(videoOnly)
		.setResolution(resolution)
		.build()

private fun audio(id: String, format: MediaFormat, bitrate: Int, type: AudioTrackType? = null) =
	AudioStream.Builder()
		.setId(id)
		.setContent("https://audio/$id", true)
		.setMediaFormat(format)
		.setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
		.setAverageBitrate(bitrate)
		.apply { if (type != null) setAudioTrackType(type) }
		.build()

class YouTubeTrailersTests : FunSpec({
	test("video ids from the link shapes Jellyfin and Seerr use") {
		YouTubeTrailers.videoId("https://www.youtube.com/watch?v=Way9Dexny3w") shouldBe "Way9Dexny3w"
		YouTubeTrailers.videoId("http://youtube.com/watch?feature=share&v=Way9Dexny3w&t=4") shouldBe "Way9Dexny3w"
		YouTubeTrailers.videoId("https://youtu.be/Way9Dexny3w?si=x") shouldBe "Way9Dexny3w"
		YouTubeTrailers.videoId("https://m.youtube.com/embed/Way9Dexny3w") shouldBe "Way9Dexny3w"
		YouTubeTrailers.videoId("https://www.youtube.com/shorts/Way9Dexny3w") shouldBe "Way9Dexny3w"
		YouTubeTrailers.videoId("https://vimeo.com/123456").shouldBeNull()
		YouTubeTrailers.videoId("https://notyoutube.com/watch?v=Way9Dexny3w").shouldBeNull()
		YouTubeTrailers.videoId("https://www.youtube.com/watch?v=short").shouldBeNull()
		YouTubeTrailers.videoId(null).shouldBeNull()
	}

	test("picks the best video up to 1080p, H.264 over others at the same size, with original audio") {
		val picked = YouTubeTrailers.pick(
			title = "Trailer",
			videoOnly = listOf(
				video("2160", "2160p", MediaFormat.WEBM),
				video("1080webm", "1080p", MediaFormat.WEBM),
				video("1080mp4", "1080p", MediaFormat.MPEG_4),
				video("720", "720p", MediaFormat.MPEG_4),
				video("dash", "1080p", MediaFormat.MPEG_4, delivery = DeliveryMethod.DASH),
			),
			audio = listOf(
				audio("dub", MediaFormat.M4A, 256_000, AudioTrackType.DUBBED),
				audio("opus", MediaFormat.WEBMA_OPUS, 160_000, AudioTrackType.ORIGINAL),
				audio("aac", MediaFormat.M4A, 128_000, AudioTrackType.ORIGINAL),
			),
			muxed = emptyList(),
		)
		picked shouldBe TrailerStreams("Trailer", "https://video/1080mp4", "https://audio/aac")
	}

	test("falls back to a muxed stream, and to nothing") {
		YouTubeTrailers.pick(
			title = null,
			videoOnly = emptyList(),
			audio = emptyList(),
			muxed = listOf(video("360", "360p", MediaFormat.MPEG_4, videoOnly = false)),
		) shouldBe TrailerStreams(null, "https://video/360", null)
		YouTubeTrailers.pick(null, emptyList(), emptyList(), emptyList()).shouldBeNull()
	}
})
