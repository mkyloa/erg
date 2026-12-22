package org.jellyfin.androidtv.ui.playback.subtitle

import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi

/**
 * Moves the cues of the second subtitle to the top of the screen, starting at [top] (a fraction of
 * the height), where they stay clear of the regular subtitle.
 *
 * Text loses its own position and styling, and lines shown together become a single block so they
 * can't overlap. Signs from ASS tracks are left out. Image subtitles (PGS, VobSub) are moved up as they are.
 */
@OptIn(UnstableApi::class)
fun secondSubtitleCues(cues: List<Cue>, top: Float): List<Cue> {
	val (images, texts) = cues.filterNot { it.isAssSign }.partition { it.bitmap != null }

	val text = secondSubtitleText(texts.map { it.text })
	val textCue = if (text.isEmpty()) null else Cue.Builder()
		.setText(text)
		.setLine(top, Cue.LINE_TYPE_FRACTION)
		.setLineAnchor(Cue.ANCHOR_TYPE_START)
		.build()

	val firstLine = images.minOfOrNull { it.line } ?: 0f
	return listOfNotNull(textCue) + images.map {
		it.buildUpon()
			.setLine(it.line - firstLine + top, Cue.LINE_TYPE_FRACTION)
			.setLineAnchor(Cue.ANCHOR_TYPE_START)
			.build()
	}
}

/** Joins lines shown together. ASS repeats a line on several layers for effects, so repeats go. */
internal fun secondSubtitleText(texts: List<CharSequence?>): String = texts
	.mapNotNull { it?.toString()?.trim() }
	.filter { it.isNotEmpty() }
	.distinct()
	.joinToString("\n")
