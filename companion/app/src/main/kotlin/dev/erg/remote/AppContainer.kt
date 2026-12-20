package dev.erg.remote

import android.content.Context
import dev.erg.remote.data.AccountStore
import dev.erg.remote.data.JellyfinRepository
import dev.erg.remote.data.LibraryRepository
import dev.erg.remote.data.RemoteRepository
import dev.erg.remote.seerr.SeerrClient

/** Hand-rolled dependency container; the app is small enough not to need a DI framework. */
class AppContainer(context: Context) {
	val accountStore = AccountStore(context)
	val jellyfin = JellyfinRepository(context, accountStore)
	val library = LibraryRepository(jellyfin)
	val remote = RemoteRepository(jellyfin, accountStore)
	val seerr = SeerrClient(context, jellyfin)
}
