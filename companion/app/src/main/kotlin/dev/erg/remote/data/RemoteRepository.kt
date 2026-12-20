package dev.erg.remote.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.GeneralCommand
import org.jellyfin.sdk.model.api.GeneralCommandType
import org.jellyfin.sdk.model.api.PlayCommand
import org.jellyfin.sdk.model.api.PlaystateCommand
import org.jellyfin.sdk.model.api.SessionInfoDto
import java.util.UUID

/** Jellyfin positions are in ticks of 100 ns. */
const val TICKS_PER_MS = 10_000L

/**
 * Remote control through Jellyfin's session endpoints. The server relays each call to the target
 * client over its websocket, which is how Erg receives them (SocketHandler and
 * PlaySessionSocketService in the TV app).
 */
class RemoteRepository(private val jellyfin: JellyfinRepository, private val store: AccountStore) {
	private val api get() = jellyfin.api
	private val userId get() = jellyfin.account.value?.userId

	private val _targetDeviceId = MutableStateFlow(store.lastTargetDeviceId)
	/** Device id of the chosen TV. Device ids survive app restarts; session ids don't. */
	val targetDeviceId: StateFlow<String?> = _targetDeviceId.asStateFlow()

	fun selectTarget(session: SessionInfoDto) {
		store.lastTargetDeviceId = session.deviceId
		_targetDeviceId.value = session.deviceId
	}

	/**
	 * Sessions this user may control that accept remote commands, excluding this phone.
	 * Erg reports `supportsMediaControl` with its capabilities when it starts.
	 */
	suspend fun sessions(): List<SessionInfoDto> = withContext(Dispatchers.IO) {
		val ownDeviceId = jellyfin.jellyfin.deviceInfo?.id
		api.sessionApi.getSessions(controllableByUserId = userId, activeWithinSeconds = ACTIVE_WITHIN_SECONDS).content
			.filter { it.supportsRemoteControl && it.deviceId != ownDeviceId }
			.sortedWith(compareByDescending<SessionInfoDto> { it.nowPlayingItem != null }.thenByDescending { it.lastActivityDate })
	}

	/** The chosen TV's current session, if it is online. */
	suspend fun targetSession(): SessionInfoDto? {
		val deviceId = _targetDeviceId.value ?: return null
		return sessions().firstOrNull { it.deviceId == deviceId }
	}

	suspend fun play(sessionId: String, itemIds: List<UUID>, command: PlayCommand = PlayCommand.PLAY_NOW, startPositionTicks: Long? = null, startIndex: Int? = null) =
		withContext(Dispatchers.IO) {
			api.sessionApi.play(
				sessionId = sessionId,
				playCommand = command,
				itemIds = itemIds,
				startPositionTicks = startPositionTicks,
				startIndex = startIndex,
			)
		}

	suspend fun playstate(sessionId: String, command: PlaystateCommand, seekPositionTicks: Long? = null) = withContext(Dispatchers.IO) {
		api.sessionApi.sendPlaystateCommand(
			sessionId = sessionId,
			command = command,
			seekPositionTicks = seekPositionTicks,
			controllingUserId = userId?.toString(),
		)
	}

	suspend fun seek(sessionId: String, positionMs: Long) = playstate(sessionId, PlaystateCommand.SEEK, positionMs * TICKS_PER_MS)

	suspend fun command(sessionId: String, type: GeneralCommandType, arguments: Map<String, String> = emptyMap()) = withContext(Dispatchers.IO) {
		if (arguments.isEmpty()) api.sessionApi.sendGeneralCommand(sessionId = sessionId, command = type)
		else api.sessionApi.sendFullGeneralCommand(sessionId = sessionId, data = GeneralCommand(type, checkNotNull(userId) { "Not signed in" }, arguments))
	}

	suspend fun setVolume(sessionId: String, percent: Int) =
		command(sessionId, GeneralCommandType.SET_VOLUME, mapOf("Volume" to percent.coerceIn(0, 100).toString()))

	/** Opens an item's details page on the TV (Erg ignores this while something is playing). */
	suspend fun showOnTv(sessionId: String, itemId: UUID, kind: BaseItemKind, name: String?) =
		command(
			sessionId,
			GeneralCommandType.DISPLAY_CONTENT,
			mapOf("ItemId" to itemId.toString(), "ItemType" to kind.serialName, "ItemName" to name.orEmpty()),
		)

	suspend fun sendMessage(sessionId: String, text: String) =
		command(sessionId, GeneralCommandType.DISPLAY_MESSAGE, mapOf("Header" to "Erg Remote", "Text" to text, "TimeoutMs" to "5000"))

	private companion object {
		const val ACTIVE_WITHIN_SECONDS = 960
	}
}

fun SessionInfoDto.supports(command: GeneralCommandType) = supportedCommands.contains(command)

val SessionInfoDto.displayName: String
	get() = buildString {
		append(deviceName ?: client ?: "Unknown device")
		if (!client.isNullOrBlank() && client != deviceName) append(" · ", client)
	}

/** Erg identifies itself as "Jellyfin for Android TV" (it keeps the upstream client name). */
val SessionInfoDto.isLikelyErg: Boolean
	get() = client?.contains("Android TV", ignoreCase = true) == true
