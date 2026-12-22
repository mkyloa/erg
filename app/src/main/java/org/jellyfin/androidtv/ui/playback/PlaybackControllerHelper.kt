package org.jellyfin.androidtv.ui.playback

import androidx.annotation.OptIn
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentAction
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentRepository
import org.jellyfin.androidtv.util.sdk.end
import org.jellyfin.androidtv.util.sdk.start
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.liveTvApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.koin.android.ext.android.inject
import org.koin.java.KoinJavaComponent
import timber.log.Timber
import java.util.UUID

fun PlaybackController.getLiveTvChannel(
	id: UUID,
	callback: (channel: BaseItemDto) -> Unit,
) {
	val api by fragment.inject<ApiClient>()

	fragment.lifecycleScope.launch {
		runCatching {
			withContext(Dispatchers.IO) {
				api.liveTvApi.getChannel(id).content
			}
		}.onSuccess { channel ->
			callback(channel)
		}
	}
}

@OptIn(UnstableApi::class)
fun PlaybackController.disableDefaultSubtitles() {
	Timber.i("Disabling non-baked subtitles")

	if (mVideoManager.isMpv) {
		mVideoManager.selectMpvSubtitle(-1)
		return
	}

	with(mVideoManager.mExoPlayer.trackSelector!!) {
		parameters = parameters.buildUpon()
			.clearOverridesOfType(C.TRACK_TYPE_TEXT)
			.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
			.build()
	}
}

@OptIn(UnstableApi::class)
@JvmOverloads
fun PlaybackController.setSubtitleIndex(index: Int, force: Boolean = false) {
	// Erg: remote "set subtitle" commands can arrive after playback ended, when the fragment is
	// gone; fragment.inject below then threw a NullPointerException
	if (fragment == null || currentlyPlayingItem == null || !hasInitializedVideoManager()) return

	Timber.i("Switching subtitles from index ${mCurrentOptions.subtitleStreamIndex} to $index")

	// Already using this subtitle index
	if (mCurrentOptions.subtitleStreamIndex == index && !force) return

	// Erg: the regular subtitle takes over a track that was the second one
	if (index >= 0 && index == mSecondSubtitleIndex) setSecondSubtitleIndex(-1)

	// Save subtitle language preference for restoration after NextUp screen
	val videoQueueManager by fragment.inject<VideoQueueManager>()
	if (index == -1) {
		// Use empty string to indicate "subtitles explicitly disabled" vs null meaning "no preference"
		videoQueueManager.setLastPlayedSubtitleLanguageIsoCode("")
	} else {
		val stream = currentMediaSource?.mediaStreams?.firstOrNull { it.type == MediaStreamType.SUBTITLE && it.index == index }
		videoQueueManager.setLastPlayedSubtitleLanguageIsoCode(stream?.language)
	}

	// Disable subtitles
	if (index == -1) {
		mCurrentOptions.subtitleStreamIndex = -1

		if (burningSubs) {
			Timber.i("Disabling subtitle baking")

			stop()
			burningSubs = false
			play(mCurrentPosition, -1)
		} else {
			disableDefaultSubtitles()
		}
	} else if (burningSubs) {
		Timber.i("Restarting playback to disable subtitle baking")

		// If we're currently burning subs and want to switch streams we need some special behavior
		// to stop the current baked subs. We can just stop & start with the new subtitle index for that
		stop()
		burningSubs = false
		mCurrentOptions.subtitleStreamIndex = index
		play(mCurrentPosition, index)
	} else {
		val mediaSource = currentMediaSource
		val stream = mediaSource.mediaStreams?.firstOrNull { it.type == MediaStreamType.SUBTITLE && it.index == index }
		if (stream == null) {
			Timber.w("Failed to find correct media stream")
			return setSubtitleIndex(-1)
		}

		when {
			stream.deliveryMethod == SubtitleDeliveryMethod.ENCODE || shouldBurnInSubtitles(currentStreamInfo.playMethod) -> {
				Timber.i("Restarting playback for subtitle baking")

				stop()
				burningSubs = true
				mCurrentOptions.subtitleStreamIndex = index
				play(mCurrentPosition, index)
			}

			mVideoManager.isMpv && (stream.deliveryMethod == SubtitleDeliveryMethod.EXTERNAL ||
				stream.deliveryMethod == SubtitleDeliveryMethod.EMBED) -> {
				// mpv maps Jellyfin indexes to its own tracks
				if (mVideoManager.selectMpvSubtitle(index)) {
					Timber.i("Enabled subtitle $index in mpv")
					mCurrentOptions.subtitleStreamIndex = index
				} else {
					Timber.w("mpv has no track for subtitle $index")
					return setSubtitleIndex(-1)
				}
			}

			stream.deliveryMethod == SubtitleDeliveryMethod.EXTERNAL ||
				stream.deliveryMethod == SubtitleDeliveryMethod.EMBED ||
				stream.deliveryMethod == SubtitleDeliveryMethod.HLS -> {
				val group = findSubtitleGroup(stream, stream.deliveryMethod)
				if (group == null) {
					Timber.w("Failed to find correct subtitle group for method ${stream.deliveryMethod}")
					return setSubtitleIndex(-1)
				}

				Timber.i("Enabling subtitle group $index via method ${stream.deliveryMethod}")
				mCurrentOptions.subtitleStreamIndex = index
				with(mVideoManager.mExoPlayer.trackSelector!!) {
					parameters = parameters.buildUpon()
						.clearOverridesOfType(C.TRACK_TYPE_TEXT)
						.addOverride(TrackSelectionOverride(group, 0))
						.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
						.build()
				}
			}

			stream.deliveryMethod == SubtitleDeliveryMethod.DROP || stream.deliveryMethod == null -> {
				Timber.i("Dropping subtitles")
				setSubtitleIndex(-1)
			}
		}
	}
}

/** The ExoPlayer track group playing a subtitle stream, or null when the current media doesn't have it. */
@OptIn(UnstableApi::class)
private fun PlaybackController.findSubtitleGroup(stream: MediaStream, deliveryMethod: SubtitleDeliveryMethod?): TrackGroup? {
	val groups = mVideoManager.mExoPlayer.currentTracks.groups

	// External subtitles need to be resolved differently
	if (deliveryMethod == SubtitleDeliveryMethod.EXTERNAL) {
		return groups.firstOrNull { group ->
			// Verify this is a group with a single format (the subtitles) that is added by us. Because ExoPlayer uses a
			// MergingMediaSource, each external subtitle format id is prefixed with its source index (normally starting at 1,
			// increasing for each external subttitle). So we only check the end of the id
			group.length == 1 && group.getTrackFormat(0).id?.endsWith(":JF_EXTERNAL:${stream.index}") == true
		}?.mediaTrackGroup
	}

	// The server does not send a reliable index in all cases, so calculate it manually
	val localIndex = currentMediaSource?.mediaStreams.orEmpty()
		.filter { it.type == MediaStreamType.SUBTITLE }
		.filter {
			if (deliveryMethod == SubtitleDeliveryMethod.EMBED) {
				// ExoPlayer exposes every subtitle track of the container, including the ones the server
				// would burn in (ASS/SSA without libass), so they must be counted to match its track groups
				!it.isExternal
			} else {
				it.deliveryMethod == SubtitleDeliveryMethod.EMBED || it.deliveryMethod == SubtitleDeliveryMethod.HLS
			}
		}
		.indexOf(stream)

	if (localIndex == -1) {
		Timber.w("Failed to find local subtitle index")
		return null
	}

	return groups
		.filter { it.type == C.TRACK_TYPE_TEXT }
		.filterNot { it.length == 1 && it.getTrackFormat(0).id?.endsWith(":JF_EXTERNAL:${stream.index}") == true }
		.getOrNull(localIndex)
		?.mediaTrackGroup
}

/**
 * Erg: shows a second subtitle (-1 for none) at the top of the screen, together with the regular one.
 *
 * @return false when the current stream doesn't carry that subtitle, e.g. because it was left out of a transcode
 */
fun PlaybackController.setSecondSubtitleIndex(index: Int): Boolean {
	if (fragment == null || currentlyPlayingItem == null || !hasInitializedVideoManager()) return false

	Timber.i("Switching second subtitle from index $mSecondSubtitleIndex to $index")
	mSecondSubtitleIndex = index
	if (applySecondSubtitle()) return true

	mSecondSubtitleIndex = -1
	applySecondSubtitle()
	return false
}

/** Erg: selects the current second subtitle in the player, which forgets it with each new stream. */
@OptIn(UnstableApi::class)
fun PlaybackController.applySecondSubtitle(): Boolean {
	val index = mSecondSubtitleIndex
	if (mVideoManager.isMpv) {
		return mVideoManager.selectMpvSecondSubtitle(index).also { selected ->
			if (!selected) {
				Timber.w("mpv has no track for second subtitle $index")
				mVideoManager.selectMpvSecondSubtitle(-1)
			}
		}
	}

	if (index < 0) {
		mVideoManager.setSecondSubtitleGroup(null)
		return true
	}

	val stream = currentMediaSource?.mediaStreams?.firstOrNull { it.type == MediaStreamType.SUBTITLE && it.index == index }
	val group = stream?.let {
		val deliveryMethod = when (it.deliveryMethod) {
			SubtitleDeliveryMethod.EXTERNAL,
			SubtitleDeliveryMethod.EMBED,
			SubtitleDeliveryMethod.HLS -> it.deliveryMethod
			// The server would burn this one in, but in the original file the player can read it itself
			else -> if (!it.isExternal && currentStreamInfo?.playMethod == PlayMethod.DIRECT_PLAY) SubtitleDeliveryMethod.EMBED else null
		}
		if (deliveryMethod == null) null else findSubtitleGroup(it, deliveryMethod)
	}
	val supported = group != null && mVideoManager.mExoPlayer.currentTracks.groups.any { it.mediaTrackGroup == group && it.isTrackSupported(0) }

	mVideoManager.setSecondSubtitleGroup(if (supported) group else null)
	if (!supported) Timber.w("Second subtitle $index is not available in this stream")
	return supported
}

fun PlaybackController.applyMediaSegments(
	item: BaseItemDto,
	callback: () -> Unit,
) {
	val mediaSegmentRepository by fragment.inject<MediaSegmentRepository>()

	fragment?.clearSkipOverlay()
	fragment.lifecycleScope.launch {
		val mediaSegments = runCatching {
			mediaSegmentRepository.getSegmentsForItem(item)
		}.getOrNull().orEmpty()

		for (mediaSegment in mediaSegments) {
			val action = mediaSegmentRepository.getMediaSegmentAction(mediaSegment)

			when (action) {
				MediaSegmentAction.SKIP -> addSkipAction(mediaSegment)
				MediaSegmentAction.ASK_TO_SKIP -> addAskToSkipAction(mediaSegment)
				MediaSegmentAction.NOTHING -> Unit
			}
		}

		callback()
	}
}

@OptIn(UnstableApi::class)
private fun PlaybackController.addSkipAction(mediaSegment: MediaSegmentDto) {
	// Works for both engines. We don't seek on the player directly as not all media is seekable;
	// the controller's seek checks this and can start a transcode at the requested position
	mVideoManager.addPositionCallback(mediaSegment.start.inWholeMilliseconds) {
		fragment.lifecycleScope.launch(Dispatchers.Main) {
			seek(mediaSegment.end.inWholeMilliseconds, true)
		}
	}
}

@OptIn(UnstableApi::class)
private fun PlaybackController.addAskToSkipAction(mediaSegment: MediaSegmentDto) {
	mVideoManager.addPositionCallback(mediaSegment.start.inWholeMilliseconds) {
		fragment?.askToSkip(mediaSegment.end)
	}
}


/** Remembers a subtitle the user picked (-1 = off) for this series. */
fun PlaybackController.rememberSubtitleChoice(index: Int) {
	// Remote commands can arrive after playback ended, when the fragment is already gone
	val item = currentlyPlayingItem ?: return
	val trackMemory = KoinJavaComponent.get<TrackMemory>(TrackMemory::class.java)
	val stream = if (index < 0) null else currentMediaSource?.mediaStreams?.firstOrNull { it.type == MediaStreamType.SUBTITLE && it.index == index }
	if (index >= 0 && stream == null) return
	trackMemory.rememberSubtitle(item, stream)
	// Erg: a track can't be both, see setSubtitleIndex
	if (index >= 0 && index == mSecondSubtitleIndex) trackMemory.rememberSecondSubtitle(item, null)
}

/** Erg: remembers the second subtitle the user picked (-1 = none) for this series. */
fun PlaybackController.rememberSecondSubtitleChoice(index: Int) {
	val item = currentlyPlayingItem ?: return
	val trackMemory = KoinJavaComponent.get<TrackMemory>(TrackMemory::class.java)
	val stream = if (index < 0) null else currentMediaSource?.mediaStreams?.firstOrNull { it.type == MediaStreamType.SUBTITLE && it.index == index }
	trackMemory.rememberSecondSubtitle(item, stream)
}

/** Remembers an audio track the user picked for this series. */
fun PlaybackController.rememberAudioChoice(index: Int) {
	val item = currentlyPlayingItem ?: return
	val trackMemory = KoinJavaComponent.get<TrackMemory>(TrackMemory::class.java)
	val stream = currentMediaSource?.mediaStreams?.firstOrNull { it.type == MediaStreamType.AUDIO && it.index == index } ?: return
	trackMemory.rememberAudio(item, stream)
}
