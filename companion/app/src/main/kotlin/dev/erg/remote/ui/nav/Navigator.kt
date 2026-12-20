package dev.erg.remote.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.UUID

enum class Tab { Home, Search, Remote, Discover }

sealed interface Screen {
	data object Home : Screen
	data object Search : Screen
	data object Remote : Screen
	data object Discover : Screen
	data class Items(val parentId: UUID, val title: String) : Screen
	data class Item(val itemId: UUID) : Screen
	data class SeerrDetail(val tmdbId: Int, val isMovie: Boolean) : Screen
	data object Account : Screen
}

/**
 * One screen on a back stack. Holds what the screen loaded and a coroutine scope that lives
 * until the screen is popped, so going back to a screen shows it as it was without reloading.
 */
class Entry(val screen: Screen) {
	val key = UUID.randomUUID().toString()
	val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
	val cache = mutableMapOf<String, Any>()

	fun dispose() = scope.cancel()
}

/** A back stack per bottom-navigation tab, like most phone apps. */
class Navigator {
	private val stacks = Tab.entries.associateWith { tab -> mutableStateListOf(Entry(root(tab))) }
	var tab by mutableStateOf(Tab.Home)
		private set

	val current: Entry get() = stacks.getValue(tab).last()
	val canGoBack: Boolean get() = stacks.getValue(tab).size > 1 || tab != Tab.Home

	fun select(newTab: Tab) {
		if (newTab == tab) {
			// Re-selecting a tab goes back to its root
			val stack = stacks.getValue(tab)
			while (stack.size > 1) stack.removeAt(stack.lastIndex).dispose()
		}
		tab = newTab
	}

	fun push(screen: Screen) {
		stacks.getValue(tab).add(Entry(screen))
	}

	/** Pushes onto another tab, e.g. "Play on TV" jumps to the remote. */
	fun open(target: Tab, screen: Screen? = null) {
		tab = target
		if (screen != null) push(screen)
	}

	fun back(): Boolean {
		val stack = stacks.getValue(tab)
		return when {
			stack.size > 1 -> {
				stack.removeAt(stack.lastIndex).dispose()
				true
			}
			tab != Tab.Home -> {
				tab = Tab.Home
				true
			}
			else -> false
		}
	}

	fun reset() {
		stacks.values.forEach { stack ->
			stack.forEach(Entry::dispose)
			val root = Entry(stack.first().screen)
			stack.clear()
			stack.add(root)
		}
		tab = Tab.Home
	}

	private fun root(tab: Tab): Screen = when (tab) {
		Tab.Home -> Screen.Home
		Tab.Search -> Screen.Search
		Tab.Remote -> Screen.Remote
		Tab.Discover -> Screen.Discover
	}
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("No navigator") }
val LocalEntry = staticCompositionLocalOf<Entry> { error("No back stack entry") }

/** Like remember, but kept for as long as the current screen is on the back stack. */
@Suppress("UNCHECKED_CAST")
@Composable
fun <T : Any> retain(key: String, init: Entry.() -> T): T {
	val entry = LocalEntry.current
	return remember(entry, key) { entry.cache.getOrPut(key) { entry.init() } as T }
}
