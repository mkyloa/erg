package org.jellyfin.androidtv.ui.trailer

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.util.sdk.TrailerUtils
import timber.log.Timber

/**
 * Erg: plays a YouTube trailer in the app (see [YouTubeTrailers]). Whenever YouTube can't be read
 * or the stream fails to start, it hands the trailer to a YouTube app instead, as before.
 */
@OptIn(UnstableApi::class)
class TrailerPlayerActivity : FragmentActivity() {
	companion object {
		private const val EXTRA_VIDEO_ID = "video_id"

		/** A stream that fails after this much playback is reported, not handed to another app. */
		private const val FALLBACK_WINDOW_MS = 3_000L

		fun start(context: Context, videoId: String) {
			context.startActivity(
				Intent(context, TrailerPlayerActivity::class.java)
					.putExtra(EXTRA_VIDEO_ID, videoId)
					.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
			)
		}
	}

	private var player: ExoPlayer? = null
	private lateinit var playerView: PlayerView
	private lateinit var videoId: String

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		videoId = intent.getStringExtra(EXTRA_VIDEO_ID) ?: return finish()

		playerView = PlayerView(this).apply {
			layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
			setBackgroundColor(android.graphics.Color.BLACK)
			keepScreenOn = true
			setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
			// D-pad: OK shows the controls; the controls handle play/pause and seeking
			useController = true
			controllerShowTimeoutMs = 4_000
		}
		setContentView(playerView)

		val exoPlayer = ExoPlayer.Builder(this).build().also { player = it }
		playerView.player = exoPlayer
		exoPlayer.addListener(object : Player.Listener {
			override fun onPlaybackStateChanged(playbackState: Int) {
				if (playbackState == Player.STATE_ENDED) finish()
			}

			override fun onPlayerError(error: PlaybackException) {
				Timber.w(error, "In-app trailer playback failed")
				val early = (player?.currentPosition ?: 0L) < FALLBACK_WINDOW_MS
				if (early) fallBack() else {
					Toast.makeText(this@TrailerPlayerActivity, R.string.erg_trailer_failed, Toast.LENGTH_LONG).show()
					finish()
				}
			}
		})

		lifecycleScope.launch {
			val streams = try {
				YouTubeTrailers.resolve(videoId)
			} catch (err: CancellationException) {
				throw err
			} catch (err: Exception) {
				Timber.w(err, "Could not read YouTube trailer %s", videoId)
				null
			}
			if (streams == null) return@launch fallBack()

			exoPlayer.setMediaSource(mediaSource(streams))
			exoPlayer.playWhenReady = true
			exoPlayer.prepare()
		}
	}

	private fun mediaSource(streams: TrailerStreams): MediaSource {
		fun progressive(url: String): MediaSource {
			val dataSource = OkHttpDataSource.Factory(YouTubeTrailers.http)
				.setDefaultRequestProperties(YouTubeTrailers.requestHeaders(url))
			return ProgressiveMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(url))
		}

		val video = progressive(streams.videoUrl)
		val audio = streams.audioUrl ?: return video
		return MergingMediaSource(video, progressive(audio))
	}

	/** Hands the trailer to a YouTube app, or says nothing can play it. */
	private fun fallBack() {
		if (isFinishing) return
		if (!TrailerUtils.openYouTube(this, videoId)) {
			Toast.makeText(this, R.string.erg_trailer_unavailable, Toast.LENGTH_LONG).show()
		}
		finish()
	}

	override fun onStop() {
		super.onStop()
		// Leaving the trailer (Home, or another app) ends it
		if (!isChangingConfigurations) finish()
	}

	override fun onDestroy() {
		// Not set up when started without a video id
		if (::playerView.isInitialized) playerView.player = null
		player?.release()
		player = null
		super.onDestroy()
	}
}
