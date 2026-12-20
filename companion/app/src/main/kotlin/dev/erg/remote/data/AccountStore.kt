package dev.erg.remote.data

import android.content.Context
import androidx.core.content.edit
import java.util.UUID

/** The signed-in Jellyfin account. One account at a time; signing in again replaces it. */
data class Account(
	val serverUrl: String,
	val serverName: String,
	val userId: UUID,
	val userName: String,
	val accessToken: String,
)

/**
 * Persists the account in app-private shared preferences, the same way Erg keeps its tokens.
 * The access token is a revocable Jellyfin device token (Dashboard > Devices), not the password.
 */
class AccountStore(context: Context) {
	private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)

	fun load(): Account? {
		val url = prefs.getString(KEY_URL, null) ?: return null
		val userId = prefs.getString(KEY_USER_ID, null)?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return null
		val token = prefs.getString(KEY_TOKEN, null) ?: return null
		return Account(
			serverUrl = url,
			serverName = prefs.getString(KEY_SERVER_NAME, null) ?: url,
			userId = userId,
			userName = prefs.getString(KEY_USER_NAME, null).orEmpty(),
			accessToken = token,
		)
	}

	fun save(account: Account) = prefs.edit {
		putString(KEY_URL, account.serverUrl)
		putString(KEY_SERVER_NAME, account.serverName)
		putString(KEY_USER_ID, account.userId.toString())
		putString(KEY_USER_NAME, account.userName)
		putString(KEY_TOKEN, account.accessToken)
	}

	fun clear() = prefs.edit {
		remove(KEY_USER_ID)
		remove(KEY_USER_NAME)
		remove(KEY_TOKEN)
		// The server address is kept so signing back in starts from it
	}

	val lastServerUrl: String? get() = prefs.getString(KEY_URL, null)

	/** Last remote-control target, so "Play on TV" goes straight to the same TV next time. */
	var lastTargetDeviceId: String?
		get() = prefs.getString(KEY_TARGET, null)
		set(value) = prefs.edit { if (value == null) remove(KEY_TARGET) else putString(KEY_TARGET, value) }

	private companion object {
		const val KEY_URL = "server_url"
		const val KEY_SERVER_NAME = "server_name"
		const val KEY_USER_ID = "user_id"
		const val KEY_USER_NAME = "user_name"
		const val KEY_TOKEN = "access_token"
		const val KEY_TARGET = "remote_target_device"
	}
}
