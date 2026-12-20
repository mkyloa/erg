package org.jellyfin.androidtv.ui.trailer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.VideoStream
import timber.log.Timber
import java.net.URI
import java.util.concurrent.TimeUnit

/** The streams to play for a YouTube trailer: video plus a separate audio track, or one muxed stream. */
data class TrailerStreams(
	val title: String?,
	val videoUrl: String,
	/** Null when [videoUrl] already carries the audio. */
	val audioUrl: String?,
)

/**
 * Erg: plays YouTube trailers in the app. NewPipe's extractor turns a watch link into stream URLs.
 * YouTube changes often, so every failure here is expected: callers fall back to a YouTube app.
 */
object YouTubeTrailers {
	/** Above this, trailers only cost bandwidth on a TV-sized picture that's on screen for 2 minutes. */
	private const val MAX_HEIGHT = 1080

	private const val BROWSER_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

	internal val http: OkHttpClient by lazy {
		OkHttpClient.Builder()
			.connectTimeout(15, TimeUnit.SECONDS)
			.readTimeout(30, TimeUnit.SECONDS)
			.build()
	}

	@Volatile private var initialized = false

	private fun ensureInitialized() {
		if (initialized) return
		synchronized(this) {
			if (!initialized) {
				NewPipe.init(OkHttpDownloader(http), Localization.DEFAULT)
				initialized = true
			}
		}
	}

	/** The YouTube video id in [url] (watch, short, embed and youtu.be links), or null. */
	fun videoId(url: String?): String? {
		val uri = runCatching { URI(url?.trim() ?: return null) }.getOrNull() ?: return null
		val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
		val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
		val v = uri.rawQuery.orEmpty().split('&')
			.firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
		val id = when {
			host == "youtu.be" -> segments.firstOrNull()
			host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtube-nocookie.com" -> when (segments.firstOrNull()) {
				"embed", "shorts", "v", "live" -> segments.getOrNull(1)
				else -> v
			}
			else -> null
		}
		return id?.takeIf { VIDEO_ID.matches(it) }
	}

	private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

	/** Resolves [videoId] to playable streams, or null when YouTube didn't give any we can play. */
	suspend fun resolve(videoId: String): TrailerStreams? = withContext(Dispatchers.IO) {
		ensureInitialized()
		val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
		pick(info.name, info.videoOnlyStreams, info.audioStreams, info.videoStreams)
			.also { if (it == null) Timber.w("No playable YouTube streams for %s", videoId) }
	}

	internal fun pick(
		title: String?,
		videoOnly: List<VideoStream>,
		audio: List<AudioStream>,
		muxed: List<VideoStream>,
	): TrailerStreams? {
		// The height comes from YouTube's format table; the "1080p" label is there when it isn't
		fun VideoStream.lines() = height.takeIf { it > 0 } ?: resolution?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
		fun VideoStream.playable() = isUrl && deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && lines() in 1..MAX_HEIGHT
		// H.264 decodes everywhere; VP9 and AV1 depend on the TV, so they only win on resolution
		fun VideoStream.rank() = lines() * 10 + when {
			codec?.startsWith("avc") == true -> 2
			format == MediaFormat.MPEG_4 -> 1
			else -> 0
		}

		val video = videoOnly.filter { it.playable() }.maxByOrNull { it.rank() }
		val sound = audio
			.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
			// The original language (not a dub or audio description), then AAC (m4a), then bitrate
			.maxByOrNull {
				(if (it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL) 10_000_000 else 0) +
					(if (it.format == MediaFormat.M4A) 1_000_000 else 0) + it.averageBitrate.coerceAtLeast(0)
			}
		if (video != null && sound != null) return TrailerStreams(title, video.content, sound.content)

		val single = muxed.filter { !it.isVideoOnly && it.playable() }.maxByOrNull { it.rank() }
		return single?.let { TrailerStreams(title, it.content, null) }
	}

	/** Headers YouTube expects when fetching a stream URL; depends on which client produced it. */
	fun requestHeaders(url: String): Map<String, String> = when {
		YoutubeParsingHelper.isVisionOsStreamingUrl(url) ->
			mapOf("User-Agent" to YoutubeParsingHelper.getVisionOsUserAgent(Localization.DEFAULT))
		else -> mapOf(
			"User-Agent" to BROWSER_USER_AGENT,
			"Origin" to "https://www.youtube.com",
			"Referer" to "https://www.youtube.com/",
		)
	}

	private class OkHttpDownloader(private val client: OkHttpClient) : Downloader() {
		override fun execute(request: Request): Response {
			val body = request.dataToSend()?.toRequestBody()
			val builder = okhttp3.Request.Builder()
				.url(request.url())
				.method(request.httpMethod(), body ?: if (request.httpMethod() == "POST") ByteArray(0).toRequestBody() else null)
				.header("User-Agent", BROWSER_USER_AGENT)
			request.headers().forEach { (name, values) ->
				builder.removeHeader(name)
				values.forEach { builder.addHeader(name, it) }
			}

			client.newCall(builder.build()).execute().use { response ->
				// YouTube answers 429 with a captcha page when it rate-limits
				if (response.code == 429) throw ReCaptchaException("YouTube rate limit", request.url())
				return Response(
					response.code,
					response.message,
					response.headers.toMultimap(),
					response.body?.string().orEmpty(),
					response.request.url.toString(),
				)
			}
		}
	}
}
