package org.jellyfin.androidtv.ui.playback.subtitle

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TextRenderer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.trackselection.MappingTrackSelector
import androidx.media3.exoplayer.video.VideoRendererEventListener

/**
 * Shows a second subtitle track at the same time as the regular one.
 *
 * ExoPlayer plays one track per track type, so the second subtitle gets its own text renderer with a
 * track type of its own. No track is ever mapped to that renderer by itself; [SecondSubtitleTrackSelector]
 * hands it the chosen one. Regular subtitle selection, including turning subtitles off, is unaffected.
 */
@UnstableApi
private const val TRACK_TYPE_SECOND_SUBTITLE = C.TRACK_TYPE_CUSTOM_BASE + 1

@OptIn(UnstableApi::class)
private class SecondSubtitleRenderer(output: TextOutput, looper: Looper) : ForwardingRenderer(TextRenderer(output, looper)) {
	private val capabilities = object : RendererCapabilities {
		override fun getName() = "SecondSubtitleRenderer"
		override fun getTrackType() = TRACK_TYPE_SECOND_SUBTITLE
		override fun supportsFormat(format: Format) = RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
		override fun supportsMixedMimeTypeAdaptation() = RendererCapabilities.ADAPTIVE_NOT_SUPPORTED
	}

	override fun getName(): String = capabilities.name
	override fun getTrackType() = TRACK_TYPE_SECOND_SUBTITLE
	override fun getCapabilities(): RendererCapabilities = capabilities
}

/** Adds the renderer for the second subtitle, which sends its cues to [secondOutput]. */
@OptIn(UnstableApi::class)
class SecondSubtitleRenderersFactory(
	private val delegate: RenderersFactory,
	private val secondOutput: TextOutput,
) : RenderersFactory {
	override fun createRenderers(
		eventHandler: Handler,
		videoRendererEventListener: VideoRendererEventListener,
		audioRendererEventListener: AudioRendererEventListener,
		textRendererOutput: TextOutput,
		metadataRendererOutput: MetadataOutput,
	): Array<Renderer> = delegate.createRenderers(
		eventHandler,
		videoRendererEventListener,
		audioRendererEventListener,
		WithoutPlainAssOutput(textRendererOutput),
		metadataRendererOutput,
	) + SecondSubtitleRenderer(secondOutput, eventHandler.looper)

	override fun createSecondaryRenderer(
		renderer: Renderer,
		eventHandler: Handler,
		videoRendererEventListener: VideoRendererEventListener,
		audioRendererEventListener: AudioRendererEventListener,
		textRendererOutput: TextOutput,
		metadataRendererOutput: MetadataOutput,
	): Renderer? = delegate.createSecondaryRenderer(
		renderer,
		eventHandler,
		videoRendererEventListener,
		audioRendererEventListener,
		textRendererOutput,
		metadataRendererOutput,
	)

	/** libass draws the regular subtitle when it's ASS, so its plain text copy must not show too. */
	private class WithoutPlainAssOutput(private val output: TextOutput) : TextOutput {
		@Deprecated("Deprecated in Java")
		@Suppress("DEPRECATION")
		override fun onCues(cues: List<Cue>) = output.onCues(cues.filterNot { it.isPlainAss })

		override fun onCues(cueGroup: CueGroup) =
			output.onCues(CueGroup(cueGroup.cues.filterNot { it.isPlainAss }, cueGroup.presentationTimeUs))
	}
}

/** Selects [secondSubtitle] for the second subtitle renderer, next to the usual selections. */
@OptIn(UnstableApi::class)
class SecondSubtitleTrackSelector(context: Context) : DefaultTrackSelector(context) {
	/** The track to show as the second subtitle, null for none. */
	@Volatile
	var secondSubtitle: TrackGroup? = null
		set(value) {
			if (field == value) return
			field = value
			invalidate(null)
		}

	override fun selectAllTracks(
		definitions: Array<ExoTrackSelection.Definition?>,
		mappedTrackInfo: MappingTrackSelector.MappedTrackInfo,
		rendererFormatSupports: Array<Array<IntArray>>,
		rendererMixedMimeTypeAdaptationSupports: IntArray,
		params: Parameters,
	) {
		super.selectAllTracks(definitions, mappedTrackInfo, rendererFormatSupports, rendererMixedMimeTypeAdaptationSupports, params)

		val group = secondSubtitle ?: return
		val renderers = 0 until mappedTrackInfo.rendererCount
		val second = renderers.firstOrNull { mappedTrackInfo.getRendererType(it) == TRACK_TYPE_SECOND_SUBTITLE } ?: return
		// The group belongs to the previous media while a new one is starting
		val available = renderers.any { mappedTrackInfo.getTrackGroups(it).indexOf(group) != C.INDEX_UNSET }
		// A media source can't feed the same track to two renderers. The regular subtitle doesn't
		// count while subtitles are off, its selection is dropped after this.
		val inUse = C.TRACK_TYPE_TEXT !in params.disabledTrackTypes && definitions.any { it?.group == group }
		if (available && !inUse) definitions[second] = ExoTrackSelection.Definition(group, 0)
	}
}

/**
 * Passes player events to the libass handler without the second subtitle marked as selected.
 * The handler draws the first selected ASS track it finds, which has to be the regular subtitle.
 */
@OptIn(UnstableApi::class)
class RegularSubtitleListener(
	private val delegate: Player.Listener,
	private val trackSelector: SecondSubtitleTrackSelector,
) : Player.Listener {
	override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = delegate.onMediaItemTransition(mediaItem, reason)
	override fun onSurfaceSizeChanged(width: Int, height: Int) = delegate.onSurfaceSizeChanged(width, height)
	override fun onVideoSizeChanged(videoSize: VideoSize) = delegate.onVideoSizeChanged(videoSize)

	override fun onTracksChanged(tracks: Tracks) {
		val second = trackSelector.secondSubtitle
		delegate.onTracksChanged(Tracks(tracks.groups.map { if (it.mediaTrackGroup == second) it.unselected() else it }))
	}

	private fun Tracks.Group.unselected() = Tracks.Group(
		mediaTrackGroup,
		isAdaptiveSupported,
		IntArray(length) { getTrackSupport(it) },
		BooleanArray(length),
	)
}
