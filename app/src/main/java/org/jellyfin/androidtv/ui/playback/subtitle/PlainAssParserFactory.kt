package org.jellyfin.androidtv.ui.playback.subtitle

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import timber.log.Timber

/**
 * libass draws a single ASS track and outputs no text. This also reads ASS tracks as plain text, so
 * one can be the second subtitle. The extra cues are marked (see [isPlainAss]) to keep them out of
 * the regular subtitle.
 */
@OptIn(UnstableApi::class)
class PlainAssParserFactory(private val libass: SubtitleParser.Factory) : SubtitleParser.Factory by libass {
	private val plain = DefaultSubtitleParserFactory()

	override fun create(format: Format): SubtitleParser {
		val styled = libass.create(format)
		if (format.sampleMimeType != MimeTypes.TEXT_SSA) return styled

		val text = runCatching { plain.create(format) }
			.onFailure { Timber.w(it, "Can't read this ASS track as plain text") }
			.getOrNull() ?: return styled
		return PlainAssParser(styled, text)
	}
}

@OptIn(UnstableApi::class)
private class PlainAssParser(private val styled: SubtitleParser, private val plain: SubtitleParser) : SubtitleParser {
	override fun parse(
		data: ByteArray,
		offset: Int,
		length: Int,
		outputOptions: SubtitleParser.OutputOptions,
		output: Consumer<CuesWithTiming>,
	) {
		styled.parse(data, offset, length, outputOptions, output)

		// Scripts that libass copes with must keep playing, whatever the simpler parser makes of them
		runCatching {
			val lines = withoutTypesetting(data.copyOfRange(offset, offset + length))
			plain.parse(lines, 0, lines.size, outputOptions) { cues ->
				output.accept(CuesWithTiming(cues.cues.map { it.markPlainAss() }, cues.startTimeUs, cues.durationUs))
			}
		}.onFailure { Timber.w(it, "Skipping ASS lines that can't be read as plain text") }
	}

	override fun getCueReplacementBehavior() = plain.cueReplacementBehavior

	override fun reset() {
		styled.reset()
		plain.reset()
	}
}

/**
 * Without libass, ExoPlayer's own parser reads ASS tracks. This marks the cues that are signs (see
 * [isAssSign]), so the second subtitle can leave them out.
 */
@OptIn(UnstableApi::class)
class AssSignParserFactory : SubtitleParser.Factory by DefaultSubtitleParserFactory() {
	private val default = DefaultSubtitleParserFactory()

	override fun create(format: Format): SubtitleParser {
		val parser = default.create(format)
		return if (format.sampleMimeType == MimeTypes.TEXT_SSA) AssSignParser(parser) else parser
	}
}

@OptIn(UnstableApi::class)
private class AssSignParser(private val parser: SubtitleParser) : SubtitleParser by parser {
	override fun parse(
		data: ByteArray,
		offset: Int,
		length: Int,
		outputOptions: SubtitleParser.OutputOptions,
		output: Consumer<CuesWithTiming>,
	) {
		val script = data.copyOfRange(offset, offset + length)
		val dialogue = withoutTypesetting(script)
		parser.parse(dialogue, 0, dialogue.size, outputOptions, output)
		if (dialogue === script) return

		val signs = onlyTypesetting(script)
		parser.parse(signs, 0, signs.size, outputOptions) { cues ->
			output.accept(CuesWithTiming(cues.cues.map { it.markAssSign() }, cues.startTimeUs, cues.durationUs))
		}
	}
}

/** Cues carry no metadata of their own, but keep their z-index on the way to the renderer. */
private const val PLAIN_ASS_Z_INDEX = 0x415353
private const val ASS_SIGN_Z_INDEX = PLAIN_ASS_Z_INDEX + 1

@get:OptIn(UnstableApi::class)
internal val Cue.isPlainAss get() = zIndex == PLAIN_ASS_Z_INDEX

@OptIn(UnstableApi::class)
private fun Cue.markPlainAss() = buildUpon().setZIndex(PLAIN_ASS_Z_INDEX).build()

@get:OptIn(UnstableApi::class)
internal val Cue.isAssSign get() = zIndex == ASS_SIGN_Z_INDEX

@OptIn(UnstableApi::class)
private fun Cue.markAssSign() = buildUpon().setZIndex(ASS_SIGN_Z_INDEX).build()

/** Signs placed over the picture (\pos, \move) and vector drawings (\p1) make no sense as plain text. */
private val TYPESETTING = Regex("""\{[^}]*\\(pos|move|p[1-9])[^}]*\}""")

internal fun withoutTypesetting(script: ByteArray): ByteArray {
	val text = script.toString(Charsets.UTF_8)
	if (!TYPESETTING.containsMatchIn(text)) return script
	return text.filterDialogue { !TYPESETTING.containsMatchIn(it) }
}

internal fun onlyTypesetting(script: ByteArray): ByteArray =
	script.toString(Charsets.UTF_8).filterDialogue { TYPESETTING.containsMatchIn(it) }

private fun String.filterDialogue(keep: (String) -> Boolean) = lineSequence()
	.filter { !it.startsWith("Dialogue:") || keep(it) }
	.joinToString("\n")
	.toByteArray(Charsets.UTF_8)
