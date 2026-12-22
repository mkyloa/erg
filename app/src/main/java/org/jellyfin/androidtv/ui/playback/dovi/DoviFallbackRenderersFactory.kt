package org.jellyfin.androidtv.ui.playback.dovi

import android.content.Context
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import timber.log.Timber

/**
 * Plays Dolby Vision profile 7 on devices without a decoder for it.
 *
 * Profile 7 (UHD Blu-ray) carries an HDR10-compatible HEVC base layer plus an enhancement layer.
 * Media3 has no fallback for it, so such files fail or are transcoded. When [enabled], this
 * presents profile 7 streams to the decoder as plain HEVC: the device's regular HEVC decoder plays
 * the HDR10 base layer and ignores the enhancement layer. Other Dolby Vision profiles are untouched.
 *
 * Also tells the decoder the video's frame rate when the file doesn't, see [sourceFrameRate].
 */
@OptIn(UnstableApi::class)
class DoviFallbackRenderersFactory(
	context: Context,
	private val enabled: Boolean,
) : DefaultRenderersFactory(context) {
	/**
	 * Frame rate of the current video according to the server, or [Format.NO_VALUE]. Media3 reads none
	 * from Matroska files, which leaves the decoder and the TV's picture processing to work it out.
	 *
	 * A precaution, not a proven fix: a MediaTek TV was seen discarding every second frame of a 24 fps
	 * film in its own frame rate limiter ("PqLink: frameRateControl: Drop input index" in logcat; no
	 * counter in the app or in Android shows it), but that could not be reproduced with or without this.
	 * Set it before preparing the player.
	 */
	@Volatile
	var sourceFrameRate: Float = Format.NO_VALUE.toFloat()

	override fun buildVideoRenderers(
		context: Context,
		extensionRendererMode: Int,
		mediaCodecSelector: MediaCodecSelector,
		enableDecoderFallback: Boolean,
		eventHandler: Handler,
		eventListener: VideoRendererEventListener,
		allowedVideoJoiningTimeMs: Long,
		out: ArrayList<Renderer>,
	) {
		super.buildVideoRenderers(
			context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback,
			eventHandler, eventListener, allowedVideoJoiningTimeMs, out,
		)

		// Swap the platform video renderer for ours; keep extension renderers
		val index = out.indexOfFirst { it.javaClass == MediaCodecVideoRenderer::class.java }
		if (index == -1) return
		out[index] = DoviFallbackVideoRenderer(
			context, mediaCodecSelector, allowedVideoJoiningTimeMs, enableDecoderFallback,
			eventHandler, eventListener,
			doviFallback = enabled,
			sourceFrameRate = { sourceFrameRate },
		)
	}
}

@OptIn(UnstableApi::class)
private class DoviFallbackVideoRenderer(
	context: Context,
	mediaCodecSelector: MediaCodecSelector,
	allowedJoiningTimeMs: Long,
	enableDecoderFallback: Boolean,
	eventHandler: Handler,
	eventListener: VideoRendererEventListener,
	private val doviFallback: Boolean,
	private val sourceFrameRate: () -> Float,
) : MediaCodecVideoRenderer(
	context,
	MediaCodecAdapter.Factory.getDefault(context),
	mediaCodecSelector,
	allowedJoiningTimeMs,
	enableDecoderFallback,
	eventHandler,
	eventListener,
	MAX_DROPPED_FRAMES_TO_NOTIFY,
) {
	private fun Format.forDecoder() = if (doviFallback) asBaseLayer() else this

	override fun onInputFormatChanged(formatHolder: FormatHolder): DecoderReuseEvaluation? {
		formatHolder.format = formatHolder.format?.withFrameRate(sourceFrameRate())
		return super.onInputFormatChanged(formatHolder)
	}

	override fun supportsFormat(mediaCodecSelector: MediaCodecSelector, format: Format): Int =
		super.supportsFormat(mediaCodecSelector, format.forDecoder())

	override fun getDecoderInfos(
		mediaCodecSelector: MediaCodecSelector,
		format: Format,
		requiresSecureDecoder: Boolean,
	): List<MediaCodecInfo> {
		val target = format.forDecoder()
		if (target !== format) Timber.i("Playing Dolby Vision profile 7 base layer with an HEVC decoder")
		return super.getDecoderInfos(mediaCodecSelector, target, requiresSecureDecoder)
	}

	override fun getMediaFormat(
		format: Format,
		codecMimeType: String,
		codecMaxValues: CodecMaxValues,
		codecOperatingRate: Float,
		deviceNeedsNoPostProcessWorkaround: Boolean,
		tunnelingAudioSessionId: Int,
	): MediaFormat = super.getMediaFormat(
		// Without this, Media3 would set a Dolby Vision profile on the HEVC decoder
		if (codecMimeType == MimeTypes.VIDEO_H265) format.forDecoder() else format,
		codecMimeType, codecMaxValues, codecOperatingRate, deviceNeedsNoPostProcessWorkaround, tunnelingAudioSessionId,
	)

	private companion object {
		const val MAX_DROPPED_FRAMES_TO_NOTIFY = 50
	}
}

/** True for Dolby Vision profile 7 (dual layer, HDR10-compatible base layer). */
@OptIn(UnstableApi::class)
internal fun Format.isDolbyVisionProfile7(): Boolean {
	if (sampleMimeType != MimeTypes.VIDEO_DOLBY_VISION) return false
	codecs?.lowercase()?.let { if (it.startsWith("dvhe.07") || it.startsWith("dvh1.07")) return true }
	return runCatching { MediaCodecUtil.getCodecProfileAndLevel(this)?.first == CodecProfileLevel.DolbyVisionProfileDvheDtb }
		.getOrDefault(false)
}

/** The same stream described as its HEVC base layer, or this format when it isn't profile 7. */
@OptIn(UnstableApi::class)
internal fun Format.asBaseLayer(): Format =
	if (isDolbyVisionProfile7()) buildUpon().setSampleMimeType(MimeTypes.VIDEO_H265).setCodecs(null).build()
	else this

/** This format with [frameRate] filled in, or unchanged when it has its own or [frameRate] is unknown. */
@OptIn(UnstableApi::class)
internal fun Format.withFrameRate(frameRate: Float): Format =
	if (this.frameRate > 0 || !(frameRate > 0)) this
	else buildUpon().setFrameRate(frameRate).build()
