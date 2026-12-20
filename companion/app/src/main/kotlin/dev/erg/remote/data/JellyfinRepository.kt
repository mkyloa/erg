package dev.erg.remote.data

import android.content.Context
import dev.erg.remote.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.android.androidDevice
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.authenticateUserByName
import org.jellyfin.sdk.api.client.extensions.authenticateWithQuickConnect
import org.jellyfin.sdk.api.client.extensions.quickConnectApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.createJellyfin
import org.jellyfin.sdk.discovery.RecommendedServerInfoScore
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.api.AuthenticationResult
import org.jellyfin.sdk.model.api.QuickConnectResult

/** A server that answered at [address]. */
data class FoundServer(val address: String, val name: String, val version: String?)

class SignInException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Owns the Jellyfin SDK instance and the signed-in [ApiClient]. Mirrors Erg's
 * ServerRepository/AuthenticationRepository, trimmed to a single account.
 */
class JellyfinRepository(context: Context, private val store: AccountStore) {
	val jellyfin = createJellyfin {
		this.context = context
		clientInfo = ClientInfo(if (BuildConfig.DEBUG) "Erg Remote (debug)" else "Erg Remote", BuildConfig.VERSION_NAME)
		deviceInfo = androidDevice(context)
	}

	/** Signed-in client. Its base URL and token are swapped in place on sign-in/out. */
	val api: ApiClient = jellyfin.createApi()

	private val _account = MutableStateFlow<Account?>(null)
	val account: StateFlow<Account?> = _account.asStateFlow()

	init {
		store.load()?.let(::activate)
	}

	val lastServerUrl get() = store.lastServerUrl

	private fun activate(account: Account) {
		api.update(baseUrl = account.serverUrl, accessToken = account.accessToken)
		_account.value = account
	}

	/**
	 * Resolves what the user typed ("jellyfin.local", "192.168.1.5:8096", a full URL) to a working
	 * address using the SDK's candidate scoring, like Erg's server add screen.
	 */
	suspend fun findServer(input: String): FoundServer = withContext(Dispatchers.IO) {
		val candidates = jellyfin.discovery.getAddressCandidates(input.trim())
		if (candidates.isEmpty()) throw SignInException("That doesn't look like a server address")
		val recommended = jellyfin.discovery.getRecommendedServers(candidates).toList()
		val best = recommended
			.filter { it.systemInfo.isSuccess }
			.sortedBy { it.score.ordinal }
			.firstOrNull { it.score == RecommendedServerInfoScore.GREAT || it.score == RecommendedServerInfoScore.GOOD }
			?: recommended.firstOrNull { it.systemInfo.isSuccess }
			?: throw SignInException(
				"No Jellyfin server answered at ${candidates.first()}",
				recommended.firstNotNullOfOrNull { it.systemInfo.exceptionOrNull() },
			)
		val info = best.systemInfo.getOrThrow()
		FoundServer(best.address, info.serverName ?: best.address, info.version)
	}

	private fun anonymousApi(address: String) = jellyfin.createApi(baseUrl = address)

	suspend fun quickConnectInitiate(address: String): QuickConnectResult = withContext(Dispatchers.IO) {
		try {
			anonymousApi(address).quickConnectApi.initiateQuickConnect().content
		} catch (err: Exception) {
			throw SignInException("Quick Connect is turned off on this server. Use your password instead.", err)
		}
	}

	suspend fun quickConnectState(address: String, secret: String): QuickConnectResult = withContext(Dispatchers.IO) {
		anonymousApi(address).quickConnectApi.getQuickConnectState(secret).content
	}

	suspend fun signInQuickConnect(server: FoundServer, secret: String): Account = withContext(Dispatchers.IO) {
		val result = anonymousApi(server.address).userApi.authenticateWithQuickConnect(secret).content
		finish(server, result)
	}

	suspend fun signInPassword(server: FoundServer, username: String, password: String): Account = withContext(Dispatchers.IO) {
		val result = try {
			anonymousApi(server.address).userApi.authenticateUserByName(username, password).content
		} catch (err: Exception) {
			throw SignInException("Wrong username or password", err)
		}
		finish(server, result)
	}

	private fun finish(server: FoundServer, result: AuthenticationResult): Account {
		val token = result.accessToken ?: throw SignInException("The server did not return a session")
		val user = result.user ?: throw SignInException("The server did not return a user")
		val account = Account(server.address, server.name, user.id, user.name.orEmpty(), token)
		store.save(account)
		activate(account)
		return account
	}

	/**
	 * Approves a Quick Connect code for the signed-in user. Used to sign in to Seerr in one tap:
	 * Seerr shows a Jellyfin Quick Connect code, and the phone approves it with its own session.
	 */
	suspend fun authorizeQuickConnect(code: String) = withContext(Dispatchers.IO) {
		api.quickConnectApi.authorizeQuickConnect(code = code, userId = _account.value?.userId)
	}

	suspend fun signOut() {
		withContext(Dispatchers.IO) { runCatching { api.sessionApi.reportSessionEnded() } }
		store.clear()
		api.update(accessToken = null)
		_account.value = null
	}
}
