rootProject.name = "erg-remote"

include(":app")

pluginManagement {
	repositories {
		google()
		gradlePluginPortal()
		mavenCentral()
	}
}

dependencyResolutionManagement {
	repositories {
		// Google first: androidx comes from there, and asking Maven Central first hits its rate limit on CI
		google()
		mavenCentral()
	}
}
