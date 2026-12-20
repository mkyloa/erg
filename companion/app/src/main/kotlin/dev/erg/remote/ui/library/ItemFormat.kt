package dev.erg.remote.ui.library

import dev.erg.remote.data.TICKS_PER_MS
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

val BaseItemDto.title: String
	get() = when (type) {
		BaseItemKind.EPISODE -> seriesName ?: name.orEmpty()
		else -> name.orEmpty()
	}

val BaseItemDto.subtitle: String?
	get() = when (type) {
		BaseItemKind.EPISODE -> listOfNotNull(episodeCode, name).joinToString(" · ")
		BaseItemKind.SEASON -> seriesName
		BaseItemKind.AUDIO, BaseItemKind.MUSIC_ALBUM -> albumArtist ?: artists?.firstOrNull()
		else -> productionYear?.toString()
	}

val BaseItemDto.episodeCode: String?
	get() {
		val season = parentIndexNumber ?: return null
		val episode = indexNumber ?: return null
		return "S${season}E$episode"
	}

/** 0..1 for partially watched items, null otherwise. */
val BaseItemDto.watchProgress: Float?
	get() {
		val position = userData?.playbackPositionTicks ?: return null
		val total = runTimeTicks ?: return null
		if (position <= 0 || total <= 0) return null
		return (position.toDouble() / total).toFloat()
	}

/** Items that open as a list of children instead of a details page. */
val BaseItemDto.isBrowsable: Boolean
	get() = type in setOf(
		BaseItemKind.COLLECTION_FOLDER, BaseItemKind.USER_VIEW, BaseItemKind.FOLDER,
		BaseItemKind.BOX_SET, BaseItemKind.PLAYLIST, BaseItemKind.MUSIC_ARTIST,
	)

val BaseItemDto.isPlayable: Boolean
	get() = type !in setOf(BaseItemKind.COLLECTION_FOLDER, BaseItemKind.USER_VIEW, BaseItemKind.PERSON, BaseItemKind.GENRE)

fun formatDuration(ms: Long): String {
	val totalSeconds = (ms / 1000).coerceAtLeast(0)
	val h = totalSeconds / 3600
	val m = (totalSeconds % 3600) / 60
	val s = totalSeconds % 60
	return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun ticksToMs(ticks: Long?): Long = (ticks ?: 0) / TICKS_PER_MS

val BaseItemDto.runtimeText: String?
	get() {
		val minutes = ticksToMs(runTimeTicks) / 60_000
		if (minutes <= 0) return null
		return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
	}
