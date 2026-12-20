plugins {
	alias(libs.plugins.android.application)
	alias(libs.plugins.kotlin.compose)
	alias(libs.plugins.kotlin.serialization)
}

android {
	namespace = "dev.erg.remote"
	compileSdk = libs.versions.android.compileSdk.get().toInt()

	defaultConfig {
		applicationId = "dev.erg.remote"
		minSdk = libs.versions.android.minSdk.get().toInt()
		targetSdk = libs.versions.android.targetSdk.get().toInt()
		versionCode = 1
		versionName = "0.1.0"
	}

	buildFeatures {
		compose = true
		buildConfig = true
	}

	compileOptions {
		isCoreLibraryDesugaringEnabled = true
	}

	buildTypes {
		release {
			isMinifyEnabled = true
			isShrinkResources = true
			proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
			// No release keystore in the repo: sign release builds with the debug key so they install.
			// Replace with your own signing config before distributing.
			signingConfig = signingConfigs.getByName("debug")
		}
		debug {
			applicationIdSuffix = ".debug"
		}
	}
}

base.archivesName.set("erg-remote")

dependencies {
	implementation(libs.jellyfin.sdk)
	implementation(libs.kotlinx.coroutines)
	implementation(libs.kotlinx.serialization.json)
	implementation(libs.okhttp)

	implementation(libs.androidx.core)
	implementation(libs.androidx.activity.compose)
	implementation(libs.androidx.lifecycle.viewmodel.compose)
	implementation(libs.androidx.lifecycle.runtime.compose)
	implementation(libs.androidx.compose.ui)
	implementation(libs.androidx.compose.material3)
	implementation(libs.androidx.compose.material.icons)
	debugImplementation(libs.androidx.compose.ui.tooling)

	implementation(libs.coil.compose)
	implementation(libs.coil.network.okhttp)

	coreLibraryDesugaring(libs.android.desugar)

	testImplementation(libs.junit)
}
