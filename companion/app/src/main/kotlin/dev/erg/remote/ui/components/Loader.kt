package dev.erg.remote.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.erg.remote.ui.nav.retain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed interface Load<out T> {
	data object Loading : Load<Nothing>
	data class Ok<T>(val value: T) : Load<T>
	data class Failed(val message: String) : Load<Nothing>
}

/** Loads a value once per screen and keeps it; [reload] refreshes it (keeping the old value on screen). */
class Loader<T>(private val scope: CoroutineScope, private val block: suspend () -> T) {
	var state by mutableStateOf<Load<T>>(Load.Loading)
		private set
	private var job: Job? = null

	init {
		reload()
	}

	val value: T? get() = (state as? Load.Ok)?.value

	fun reload() {
		job?.cancel()
		job = scope.launch {
			state = try {
				Load.Ok(block())
			} catch (err: CancellationException) {
				throw err
			} catch (err: Exception) {
				if (state is Load.Ok) state else Load.Failed(err.friendlyMessage())
			}
		}
	}
}

@Composable
fun <T> rememberLoader(key: String = "default", block: suspend () -> T): Loader<T> = retain("loader:$key") { Loader(scope, block) }

fun Throwable.friendlyMessage(): String {
	val text = message?.takeIf { it.isNotBlank() }
	return when {
		this is java.net.UnknownHostException -> "Can't reach the server. Check the address and your network."
		this is java.net.ConnectException -> "Can't connect to the server."
		this is java.net.SocketTimeoutException -> "The server took too long to answer."
		text != null -> text
		else -> javaClass.simpleName
	}
}
