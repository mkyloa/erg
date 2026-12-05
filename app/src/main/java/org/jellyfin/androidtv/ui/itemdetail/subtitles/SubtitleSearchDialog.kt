package org.jellyfin.androidtv.ui.itemdetail.subtitles

import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button
import org.jellyfin.androidtv.ui.base.dialog.DialogBase
import org.jellyfin.androidtv.ui.base.form.Checkbox
import org.jellyfin.androidtv.ui.base.list.ListButton
import org.jellyfin.androidtv.ui.itemdetail.FullDetailsFragment
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.localizationApi
import org.jellyfin.sdk.api.client.extensions.subtitleApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.RemoteSubtitleInfo
import org.koin.compose.koinInject
import timber.log.Timber
import java.util.Locale

/**
 * Erg: searches the server's subtitle providers (e.g. the OpenSubtitles plugin) for an item and
 * downloads the chosen subtitle next to it, like "Edit subtitles" in the web client.
 */
fun FullDetailsFragment.showSubtitleSearchDialog(item: BaseItemDto, onDownloaded: () -> Unit = {}) {
	val root = requireActivity().findViewById<ViewGroup>(android.R.id.content) ?: return
	val context = requireContext().applicationContext

	val view = ComposeView(requireContext())
	fun close() = view.post { root.removeView(view) }
	view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
	view.setContent {
		JellyfinTheme {
			SubtitleSearchDialog(
				item = item,
				onDismiss = ::close,
				onDownloaded = { name ->
					Toast.makeText(context, context.getString(R.string.erg_subtitles_downloaded, name), Toast.LENGTH_LONG).show()
					if (isAdded) onDownloaded()
				},
			)
		}
	}
	root.addView(view)
}

/** A language the server knows, keyed by the three-letter code its subtitle search expects. */
private data class Language(val code: String, val name: String, val aliases: Set<String>)

private sealed interface Phase {
	data object Form : Phase
	data object PickLanguage : Phase
	data object Searching : Phase
	data class Results(val results: List<RemoteSubtitleInfo>) : Phase
	/** [status] is the HTTP status when the server answered with an error. */
	data class Failed(val status: Int?, val detail: String) : Phase
	data class Downloading(val subtitle: RemoteSubtitleInfo) : Phase
}

/** Used when the server's culture list can't be loaded. */
private fun fallbackLanguages(): List<Language> = Locale.getISOLanguages()
	.mapNotNull { two ->
		val locale = Locale(two)
		val three = runCatching { locale.isO3Language }.getOrNull()?.takeIf { it.length == 3 } ?: return@mapNotNull null
		val name = locale.getDisplayLanguage(Locale.ENGLISH).takeIf { it.isNotBlank() && it != two } ?: return@mapNotNull null
		Language(three, name, setOf(three, two))
	}
	.distinctBy { it.code }
	.sortedBy { it.name }

private fun List<Language>.find(code: String?): Language? {
	if (code.isNullOrBlank()) return null
	val c = code.lowercase()
	return firstOrNull { it.code.equals(c, true) } ?: firstOrNull { c in it.aliases }
}

private fun List<MediaStream>?.subtitles() = orEmpty().filter { it.type == MediaStreamType.SUBTITLE }

/** Best matches first: the server marks hash matches, then the most downloaded. */
private fun List<RemoteSubtitleInfo>.ranked() = sortedWith(
	compareByDescending<RemoteSubtitleInfo> { it.isHashMatch == true }
		.thenBy { it.machineTranslated == true || it.aiTranslated == true }
		.thenByDescending { it.downloadCount ?: 0 }
		.thenByDescending { it.communityRating ?: 0f }
)

@Composable
private fun SubtitleSearchDialog(
	item: BaseItemDto,
	onDismiss: () -> Unit,
	onDownloaded: (name: String) -> Unit,
) {
	val api = koinInject<ApiClient>()
	val userRepository = koinInject<UserRepository>()
	val scope = rememberCoroutineScope()
	val user by userRepository.currentUser.collectAsState()

	var languages by remember { mutableStateOf(fallbackLanguages()) }
	var language by remember { mutableStateOf<Language?>(null) }
	var perfectOnly by remember { mutableStateOf(false) }
	var existing by remember { mutableStateOf(item.mediaStreams.subtitles()) }
	var phase by remember { mutableStateOf<Phase>(Phase.Form) }
	var job by remember { mutableStateOf<Job?>(null) }

	fun defaultLanguage(list: List<Language>) =
		list.find(user?.configuration?.subtitleLanguagePreference)
			?: list.find(runCatching { Locale.getDefault().isO3Language }.getOrNull())
			?: list.find("eng")
			?: list.firstOrNull()

	// Use the server's own language list so every code is one its subtitle search understands
	LaunchedEffect(Unit) {
		if (language == null) language = defaultLanguage(languages)
		runCatching { withContext(Dispatchers.IO) { api.localizationApi.getCultures().content } }
			.onSuccess { cultures ->
				val list = cultures
					.mapNotNull { c ->
						val code = c.threeLetterIsoLanguageName?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
						val aliases = (c.threeLetterIsoLanguageNames.orEmpty() + listOfNotNull(c.twoLetterIsoLanguageName, code))
							.map { it.lowercase() }.toSet()
						Language(code, c.displayName ?: c.name ?: code, aliases)
					}
					.distinctBy { it.code }
					.sortedBy { it.name }
				if (list.isNotEmpty()) {
					val previous = language
					languages = list
					language = list.find(previous?.code) ?: defaultLanguage(list)
				}
			}
			.onFailure { Timber.w(it, "Could not load server cultures, using the device's language list") }
	}

	fun failure(e: Exception) = Phase.Failed((e as? InvalidStatusException)?.status, e.message ?: e.javaClass.simpleName)

	fun search() {
		val lang = language ?: return
		job?.cancel()
		phase = Phase.Searching
		job = scope.launch {
			phase = try {
				val results = withContext(Dispatchers.IO) {
					api.subtitleApi.searchRemoteSubtitles(
						itemId = item.id,
						language = lang.code,
						isPerfectMatch = perfectOnly.takeIf { it },
					).content
				}
				Phase.Results(results.filter { !it.id.isNullOrBlank() }.ranked())
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Timber.w(e, "Subtitle search failed for ${item.id} (${lang.code})")
				failure(e)
			}
		}
	}

	fun download(subtitle: RemoteSubtitleInfo) {
		val id = subtitle.id ?: return
		job?.cancel()
		phase = Phase.Downloading(subtitle)
		job = scope.launch {
			try {
				withContext(Dispatchers.IO) { api.subtitleApi.downloadRemoteSubtitles(itemId = item.id, subtitleId = id) }
				onDownloaded(subtitle.name.orEmpty())
				// The server saves the file and refreshes the item; show the new track list
				runCatching { withContext(Dispatchers.IO) { api.userLibraryApi.getItem(itemId = item.id).content } }
					.onSuccess { existing = it.mediaStreams.subtitles() }
				phase = Phase.Form
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Timber.w(e, "Subtitle download failed for ${item.id} ($id)")
				phase = failure(e)
			}
		}
	}

	DialogBase(
		visible = true,
		onDismissRequest = {
			when (phase) {
				Phase.Searching -> { job?.cancel(); phase = Phase.Form }
				is Phase.Results, is Phase.Failed, Phase.PickLanguage -> phase = Phase.Form
				is Phase.Downloading -> Unit
				Phase.Form -> onDismiss()
			}
		},
	) {
		Column(
			modifier = Modifier
				.width(640.dp)
				.heightIn(max = 620.dp)
				.background(JellyfinTheme.colorScheme.surface, JellyfinTheme.shapes.large)
				.padding(28.dp),
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			Text(
				stringResource(R.string.erg_subtitles_title, item.name.orEmpty()),
				fontSize = 22.sp,
				fontWeight = FontWeight.Bold,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)

			when (val p = phase) {
				Phase.Form -> SearchForm(
					existing = existing,
					language = language,
					perfectOnly = perfectOnly,
					onPerfectOnly = { perfectOnly = it },
					onPickLanguage = { phase = Phase.PickLanguage },
					onSearch = ::search,
					onCancel = onDismiss,
				)

				Phase.PickLanguage -> LanguageList(languages, language) {
					language = it
					phase = Phase.Form
				}

				Phase.Searching -> {
					StatusMessage(stringResource(R.string.erg_subtitles_searching, language?.name.orEmpty()), holdFocus = true)
					BackButton(stringResource(R.string.lbl_cancel)) { job?.cancel(); phase = Phase.Form }
				}

				is Phase.Downloading -> StatusMessage(
					stringResource(R.string.erg_subtitles_downloading, p.subtitle.name.orEmpty()),
					holdFocus = true,
				)

				is Phase.Failed -> {
					StatusMessage(
						when (p.status) {
							401, 403 -> stringResource(R.string.erg_subtitles_forbidden)
							404 -> stringResource(R.string.erg_subtitles_not_found)
							else -> stringResource(R.string.erg_subtitles_failed, p.detail)
						}
					)
					BackButton { phase = Phase.Form }
				}

				is Phase.Results -> {
					if (p.results.isEmpty()) {
						StatusMessage(stringResource(R.string.erg_subtitles_no_results, language?.name.orEmpty()))
						BackButton { phase = Phase.Form }
					} else {
						ResultList(p.results, onPick = ::download)
					}
				}
			}
		}
	}
}

@Composable
private fun SearchForm(
	existing: List<MediaStream>,
	language: Language?,
	perfectOnly: Boolean,
	onPerfectOnly: (Boolean) -> Unit,
	onPickLanguage: () -> Unit,
	onSearch: () -> Unit,
	onCancel: () -> Unit,
) {
	val searchFocus = rememberSettledFocus()

	Text(stringResource(R.string.erg_subtitles_current), fontSize = 13.sp, color = JellyfinTheme.colorScheme.listCaption)
	Text(
		if (existing.isEmpty()) stringResource(R.string.erg_subtitles_none)
		else existing.joinToString(", ") { it.label() },
		fontSize = 15.sp,
		maxLines = 3,
		overflow = TextOverflow.Ellipsis,
	)

	ListButton(
		onClick = onPickLanguage,
		overlineContent = { Text(stringResource(R.string.erg_subtitles_language)) },
		headingContent = { Text(language?.name ?: "—") },
	)
	ListButton(
		onClick = { onPerfectOnly(!perfectOnly) },
		headingContent = { Text(stringResource(R.string.erg_subtitles_perfect_only)) },
		captionContent = { Text(stringResource(R.string.erg_subtitles_perfect_only_hint)) },
		trailingContent = { Checkbox(checked = perfectOnly) },
	)
	Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
		Button(onClick = { if (language != null) onSearch() }, modifier = Modifier.focusRequester(searchFocus)) {
			Text(stringResource(R.string.erg_subtitles_search))
		}
		Button(onClick = onCancel) { Text(stringResource(R.string.erg_subtitles_close)) }
	}
}

private fun MediaStream.label(): String {
	val base = displayTitle?.takeIf { it.isNotBlank() }
		?: title?.takeIf { it.isNotBlank() }
		?: language?.takeIf { it.isNotBlank() }
		?: "?"
	return if (isExternal && !base.contains("external", ignoreCase = true)) "$base (external)" else base
}

@Composable
private fun LanguageList(languages: List<Language>, selected: Language?, onPick: (Language) -> Unit) {
	val startIndex = languages.indexOfFirst { it.code == selected?.code }.coerceAtLeast(0)
	val state = rememberLazyListState(initialFirstVisibleItemIndex = (startIndex - 2).coerceAtLeast(0))
	val focus = rememberSettledFocus(languages)

	Text(stringResource(R.string.erg_subtitles_pick_language), color = JellyfinTheme.colorScheme.listCaption, fontSize = 14.sp)
	LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
		itemsIndexed(languages, key = { _, l -> l.code }) { index, lang ->
			ListButton(
				onClick = { onPick(lang) },
				modifier = if (index == startIndex) Modifier.focusRequester(focus) else Modifier,
				headingContent = { Text(lang.name) },
				trailingContent = { if (lang.code == selected?.code) Checkbox(checked = true) },
			)
		}
	}
}

@Composable
private fun ResultList(results: List<RemoteSubtitleInfo>, onPick: (RemoteSubtitleInfo) -> Unit) {
	val firstFocus = rememberSettledFocus(results)
	val hashMatch = stringResource(R.string.erg_subtitles_hash_match)
	val hearingImpaired = stringResource(R.string.erg_subtitles_hearing_impaired)
	val forced = stringResource(R.string.erg_subtitles_forced)
	val machine = stringResource(R.string.erg_subtitles_machine_translated)

	Text(stringResource(R.string.erg_subtitles_pick, results.size), color = JellyfinTheme.colorScheme.listCaption, fontSize = 14.sp)
	LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
		itemsIndexed(results) { index, result ->
			val details = listOfNotNull(
				result.providerName,
				result.format?.uppercase(),
				result.downloadCount?.takeIf { it > 0 }?.let { "↓ $it" },
				result.communityRating?.takeIf { it > 0f }?.let { "★ %.1f".format(it) },
				result.author?.takeIf { it.isNotBlank() },
			).joinToString(" · ")
			val flags = listOfNotNull(
				hashMatch.takeIf { result.isHashMatch == true },
				hearingImpaired.takeIf { result.hearingImpaired == true },
				forced.takeIf { result.forced == true },
				machine.takeIf { result.machineTranslated == true || result.aiTranslated == true },
			).joinToString(" · ")
			ListButton(
				onClick = { onPick(result) },
				modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
				headingContent = { Text(result.name.orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis) },
				captionContent = {
					Column {
						if (details.isNotEmpty()) Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis)
						if (flags.isNotEmpty()) Text(flags, maxLines = 1)
						result.comment?.takeIf { it.isNotBlank() }?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) }
					}
				},
			)
		}
	}
}

/**
 * Asks for focus once the dialog has settled. DialogBase focuses its first child when it opens,
 * so an immediate request loses to it.
 */
@Composable
private fun rememberSettledFocus(key: Any = Unit): FocusRequester {
	val focus = remember { FocusRequester() }
	LaunchedEffect(key) {
		delay(150)
		runCatching { focus.requestFocus() }
	}
	return focus
}

@Composable
private fun StatusMessage(text: String, holdFocus: Boolean = false) {
	val modifier = if (holdFocus) Modifier.focusRequester(rememberSettledFocus()).focusable() else Modifier
	Text(text, fontSize = 16.sp, color = JellyfinTheme.colorScheme.listCaption, modifier = modifier.padding(vertical = 8.dp))
}

@Composable
private fun BackButton(label: String? = null, onClick: () -> Unit) {
	Button(onClick = onClick, modifier = Modifier.focusRequester(rememberSettledFocus())) {
		Text(label ?: stringResource(R.string.erg_identify_back))
	}
}
