package org.jellyfin.androidtv.ui.search

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.data.service.BackgroundService
import org.jellyfin.androidtv.ui.itemhandling.ItemLauncher
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.parameter.parametersOf
import timber.log.Timber

class SearchFragment : Fragment() {
	companion object {
		const val EXTRA_QUERY = "query"
	}

	private val viewModel: SearchViewModel by viewModel()
	private val backgroundService: BackgroundService by inject()
	private val searchFragmentDelegate: SearchFragmentDelegate by inject {
		parametersOf(requireContext())
	}

	private val voiceSearchLauncher = registerForActivityResult(
		ActivityResultContracts.StartActivityForResult()
	) { result ->
		if (result.resultCode == Activity.RESULT_OK) {
			val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
			if (!matches.isNullOrEmpty()) {
				// Erg: goes through the screen so the search box shows it and the results appear;
				// searching in the view model alone left the screen on its empty-query view
				pendingQuery.value = matches[0]
			}
		} else if (result.resultCode != Activity.RESULT_CANCELED) {
			Toast.makeText(requireContext(), R.string.erg_voice_not_recognized, Toast.LENGTH_SHORT).show()
		}
	}

	private fun launchVoiceSearch() {
		try {
			val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
				putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
				putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.lbl_voice_search))
			}
			voiceSearchLauncher.launch(intent)
		} catch (e: Exception) {
			Toast.makeText(requireContext(), R.string.erg_voice_unsupported, Toast.LENGTH_SHORT).show()
		}
	}

	// A query from outside the search box (voice, or a system search intent), applied once
	private val pendingQuery = androidx.compose.runtime.mutableStateOf<String?>(null)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		if (savedInstanceState == null) pendingQuery.value = arguments?.getString(EXTRA_QUERY)?.takeIf { it.isNotBlank() }
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?
	): View {
		return ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)

			setContent {
				SearchScreen(
					viewModel = viewModel,
					onNavigateToItem = { baseRowItem ->
						val itemLauncher: ItemLauncher by inject()
						itemLauncher.launch(baseRowItem, null, requireContext())
					},
					onVoiceSearch = {
						launchVoiceSearch()
					},
					externalQuery = pendingQuery.value,
					onExternalQueryApplied = { pendingQuery.value = null },
				)
			}
		}
	}

	override fun onResume() {
		super.onResume()
		org.jellyfin.androidtv.ui.itemdetail.ThemeSongs.setAnyFragmentActive(true)
	}

	override fun onPause() {
		super.onPause()
		// Erg: without this, one visit to search blocked theme songs until the app restarted
		org.jellyfin.androidtv.ui.itemdetail.ThemeSongs.setAnyFragmentActive(false)
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		try {
			backgroundService.clearBackgrounds()
		} catch (e: Exception) {
			Timber.e(e, "Error clearing backdrops in SearchFragment")
		}
	}

	override fun onDestroyView() {
		super.onDestroyView()
	}

}
