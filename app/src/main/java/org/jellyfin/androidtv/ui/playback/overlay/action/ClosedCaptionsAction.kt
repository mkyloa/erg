package org.jellyfin.androidtv.ui.playback.overlay.action

import android.content.Context
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.widget.PopupMenu
import android.widget.Toast
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.overlay.CustomPlaybackTransportControlGlue
import org.jellyfin.androidtv.ui.playback.overlay.VideoPlayerAdapter
import org.jellyfin.androidtv.ui.playback.rememberSecondSubtitleChoice
import org.jellyfin.androidtv.ui.playback.rememberSubtitleChoice
import org.jellyfin.androidtv.ui.playback.setSecondSubtitleIndex
import org.jellyfin.androidtv.ui.playback.setSubtitleIndex
import org.jellyfin.sdk.model.api.MediaStreamType
import timber.log.Timber

class ClosedCaptionsAction(
	context: Context,
	customPlaybackTransportControlGlue: CustomPlaybackTransportControlGlue,
) : CustomAction(context, customPlaybackTransportControlGlue) {
	private var popup: PopupMenu? = null

	init {
		initializeWithIcon(R.drawable.ic_select_subtitle)
	}

	override fun handleClickAction(
		playbackController: PlaybackController,
		videoPlayerAdapter: VideoPlayerAdapter,
		context: Context,
		view: View,
	) {
		if (playbackController.currentStreamInfo == null) {
			Timber.w("StreamInfo null trying to obtain subtitles")
			Toast.makeText(context, "Unable to obtain subtitle info", Toast.LENGTH_LONG).show()
			return
		}

		videoPlayerAdapter.leanbackOverlayFragment.setFading(false)
		removePopup()
		val subtitles = playbackController.currentMediaSource.mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE }
		popup = PopupMenu(context, view, Gravity.END).apply {
			with(menu) {
				var order = 0
				add(0, -1, order++, context.getString(R.string.lbl_none)).apply {
					isChecked = playbackController.subtitleStreamIndex == -1
				}

				for (sub in subtitles) {
					add(0, sub.index, order++, sub.displayTitle).apply {
						isChecked = sub.index == playbackController.subtitleStreamIndex
					}
				}

				setGroupCheckable(0, true, false)

				// Erg: a second subtitle, shown at the top of the screen
				if (subtitles.size > 1) {
					val second = subtitles.firstOrNull { it.index == playbackController.secondSubtitleStreamIndex }
					val current = second?.displayTitle ?: context.getString(R.string.lbl_none)
					add(SECOND_SUBTITLE_GROUP, Menu.NONE, order, context.getString(R.string.erg_second_subtitle, current))
				}
			}
			setOnDismissListener {
				videoPlayerAdapter.leanbackOverlayFragment.setFading(true)
				popup = null
			}
			setOnMenuItemClickListener { item ->
				if (item.groupId == SECOND_SUBTITLE_GROUP) {
					// This menu closes after the click, open the next one once it's gone
					view.post { showSecondSubtitleMenu(playbackController, videoPlayerAdapter, context, view) }
					return@setOnMenuItemClickListener true
				}
				playbackController.rememberSubtitleChoice(item.itemId)
				playbackController.setSubtitleIndex(item.itemId)
				true
			}
		}
		popup?.show()
	}

	private fun showSecondSubtitleMenu(
		playbackController: PlaybackController,
		videoPlayerAdapter: VideoPlayerAdapter,
		context: Context,
		view: View,
	) {
		// Playback can end before the posted call gets here
		if (!view.isAttachedToWindow || playbackController.currentStreamInfo == null) return

		videoPlayerAdapter.leanbackOverlayFragment.setFading(false)
		popup = PopupMenu(context, view, Gravity.END).apply {
			with(menu) {
				var order = 0
				add(0, -1, order++, context.getString(R.string.lbl_none)).apply {
					isChecked = playbackController.secondSubtitleStreamIndex == -1
				}

				for (sub in playbackController.currentMediaSource.mediaStreams.orEmpty()) {
					if (sub.type != MediaStreamType.SUBTITLE || sub.index == playbackController.subtitleStreamIndex) continue

					add(0, sub.index, order++, sub.displayTitle).apply {
						isChecked = sub.index == playbackController.secondSubtitleStreamIndex
					}
				}

				setGroupCheckable(0, true, false)
			}
			setOnDismissListener {
				videoPlayerAdapter.leanbackOverlayFragment.setFading(true)
				popup = null
			}
			setOnMenuItemClickListener { item ->
				if (playbackController.setSecondSubtitleIndex(item.itemId)) {
					playbackController.rememberSecondSubtitleChoice(item.itemId)
				} else {
					Toast.makeText(context, R.string.erg_second_subtitle_unavailable, Toast.LENGTH_LONG).show()
				}
				true
			}
		}
		popup?.show()
	}

	fun removePopup() {
		popup?.dismiss()
	}

	private companion object {
		const val SECOND_SUBTITLE_GROUP = 1
	}
}
