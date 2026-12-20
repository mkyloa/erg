package dev.erg.remote.ui.seerr

import androidx.compose.runtime.Composable
import dev.erg.remote.AppContainer
import dev.erg.remote.ui.components.EmptyBox

@Composable
fun DiscoverScreen(app: AppContainer) = EmptyBox("Seerr is coming next")

@Composable
fun SeerrDetailScreen(app: AppContainer, tmdbId: Int, isMovie: Boolean) = EmptyBox("Seerr is coming next")

@Composable
fun SeerrAccountSection(app: AppContainer) = Unit
