package dev.erg.remote

import android.app.Application

class ErgRemoteApp : Application() {
	lateinit var container: AppContainer
		private set

	override fun onCreate() {
		super.onCreate()
		container = AppContainer(this)
	}
}
