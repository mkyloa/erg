package org.jellyfin.androidtv.ui.playback

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.data.compat.StreamInfo
import org.jellyfin.androidtv.ui.playback.dovi.asBaseLayer
import org.jellyfin.androidtv.ui.playback.dovi.isDolbyVisionProfile7
import org.jellyfin.androidtv.ui.playback.dovi.withFrameRate
import org.jellyfin.androidtv.ui.playback.mpv.MpvStreamIndex
import org.jellyfin.androidtv.util.profile.MediaCodecCapabilitiesTest
import org.jellyfin.androidtv.util.profile.createDeviceProfile
import org.jellyfin.androidtv.util.profile.createMpvDeviceProfile
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod

private fun dv(codecs: String) = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION).setCodecs(codecs).build()

/** A device with HEVC HDR10 but no Dolby Vision decoder. */
private fun hdr10OnlyDevice() = mockk<MediaCodecCapabilitiesTest>(relaxed = true) {
	every { supportsHevc() } returns true
	every { supportsHevcMain10() } returns true
	every { supportsHevcHDR10() } returns true
	every { supportsHevcDolbyVision() } returns false
	every { supportsHevcDolbyVisionEL() } returns false
	every { supportsAVC() } returns true
}

private fun profileFor(fallback: Boolean) = createDeviceProfile(
	mediaTest = hdr10OnlyDevice(),
	maxBitrate = 100_000_000,
	isAC3PrefEnabled = true,
	isEAC3PrefEnabled = true,
	isDTSPrefEnabled = false,
	isTrueHDPrefEnabled = false,
	downMixAudio = false,
	assDirectPlay = false,
	pgsDirectPlay = true,
	userAVCLevel = null,
	userHEVCLevel = null,
	forceEnabledHdr = emptySet(),
	forceDisabledHdr = emptySet(),
	doviProfile7Fallback = fallback,
)

/** Range types the HEVC codec profile tells the server it can't play. */
private fun unsupportedHevcRanges(fallback: Boolean): List<String> =
	profileFor(fallback).codecProfiles
		.filter { it.codec == "hevc" }
		.flatMap { it.applyConditions }
		.flatMap { it.value.orEmpty().split('|') }

class ErgPlaybackTests : FunSpec({
	test("mpv stream index skips external streams listed before embedded ones") {
		// Jellyfin: 0 = external .srt, 1 = video, 2 = audio eng, 3 = audio jpn
		val external = listOf(0)
		MpvStreamIndex.toContainer(1, external) shouldBe 0
		MpvStreamIndex.toContainer(3, external) shouldBe 2
		MpvStreamIndex.toJellyfin(2, external) shouldBe 3
		MpvStreamIndex.toJellyfin(0, external) shouldBe 1
	}

	test("mpv stream index is unchanged without external streams or when they come last") {
		MpvStreamIndex.toContainer(2, emptyList()) shouldBe 2
		MpvStreamIndex.toJellyfin(2, emptyList()) shouldBe 2
		// Jellyfin: 0 = video, 1 = audio, 2 = embedded sub, 3 = external .srt
		MpvStreamIndex.toContainer(2, listOf(3)) shouldBe 2
		MpvStreamIndex.toJellyfin(2, listOf(3)) shouldBe 2
	}

	test("mpv stream index round-trips with several external streams") {
		val external = listOf(0, 1, 2)
		for (container in 0..5) {
			val jellyfin = MpvStreamIndex.toJellyfin(container, external)
			(jellyfin in external) shouldBe false
			MpvStreamIndex.toContainer(jellyfin, external) shouldBe container
		}
	}

	test("Dolby Vision profile 7 is detected from the codecs string") {
		dv("dvhe.07.06").isDolbyVisionProfile7() shouldBe true
		dv("dvh1.07.06").isDolbyVisionProfile7() shouldBe true
		dv("dvhe.08.06").isDolbyVisionProfile7() shouldBe false
		Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).setCodecs("hvc1.2.4.L153").build().isDolbyVisionProfile7() shouldBe false
	}

	test("profile 7 is presented as its HEVC base layer, other formats untouched") {
		val p7 = dv("dvhe.07.06")
		val base = p7.asBaseLayer()
		base.sampleMimeType shouldBe MimeTypes.VIDEO_H265
		base.codecs.shouldBeNull()

		val p8 = dv("dvhe.08.06")
		p8.asBaseLayer() shouldBeSameInstanceAs p8
	}

	test("device profile direct plays profile 7 only when the fallback is on") {
		unsupportedHevcRanges(fallback = false) shouldContain "DOVIWithEL"
		unsupportedHevcRanges(fallback = true) shouldNotContain "DOVIWithEL"
		// Profile 5 still needs a real Dolby Vision decoder either way
		unsupportedHevcRanges(fallback = true) shouldContain "DOVI"
	}

	test("mpv profile direct plays any container and codec") {
		val profile = createMpvDeviceProfile(maxBitrate = 50_000_000)
		val video = profile.directPlayProfiles.single { it.type == DlnaProfileType.VIDEO }
		video.container.orEmpty() shouldBe ""
		video.videoCodec.isNullOrEmpty() shouldBe true
		video.audioCodec.isNullOrEmpty() shouldBe true
		profile.maxStreamingBitrate shouldBe 50_000_000

		val ass = profile.subtitleProfiles.filter { it.format == "ass" }.map { it.method }
		ass shouldContain SubtitleDeliveryMethod.EMBED
		ass shouldContain SubtitleDeliveryMethod.EXTERNAL
		val pgs = profile.subtitleProfiles.filter { it.format == "pgssub" }.map { it.method }
		pgs shouldContain SubtitleDeliveryMethod.EMBED
	}

	test("the server's frame rate is used only when the file has none") {
		val matroska = dv("dvhe.08.06")
		matroska.withFrameRate(23.976f).frameRate shouldBe 23.976f
		matroska.withFrameRate(23.976f).codecs shouldBe "dvhe.08.06"
		matroska.withFrameRate(Format.NO_VALUE.toFloat()) shouldBeSameInstanceAs matroska

		val mp4 = matroska.buildUpon().setFrameRate(25f).build()
		mp4.withFrameRate(23.976f) shouldBeSameInstanceAs mp4
	}

	test("source frame rate comes from the server, except for transcodes and interlaced video") {
		fun info(method: PlayMethod, real: Float?, average: Float?, interlaced: Boolean = false): StreamInfo {
			val video = mockk<MediaStream> {
				every { type } returns MediaStreamType.VIDEO
				every { isInterlaced } returns interlaced
				every { realFrameRate } returns real
				every { averageFrameRate } returns average
			}
			val source = mockk<MediaSourceInfo> { every { mediaStreams } returns listOf(video) }
			return mockk { every { mediaSource } returns source; every { playMethod } returns method }
		}

		val unknown = Format.NO_VALUE.toFloat()
		getSourceFrameRate(info(PlayMethod.DIRECT_PLAY, 23.976f, 24f)) shouldBe 23.976f
		getSourceFrameRate(info(PlayMethod.DIRECT_STREAM, null, 25f)) shouldBe 25f
		getSourceFrameRate(info(PlayMethod.DIRECT_PLAY, null, null)) shouldBe unknown
		getSourceFrameRate(info(PlayMethod.DIRECT_PLAY, 0f, null)) shouldBe unknown
		getSourceFrameRate(info(PlayMethod.TRANSCODE, 23.976f, 23.976f)) shouldBe unknown
		getSourceFrameRate(info(PlayMethod.DIRECT_PLAY, 25f, 25f, interlaced = true)) shouldBe unknown
	}
})
