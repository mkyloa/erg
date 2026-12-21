package org.jellyfin.androidtv.ui.presentation

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.core.view.marginEnd
import androidx.leanback.widget.RowPresenter
import org.jellyfin.androidtv.data.model.InfoItem
import org.jellyfin.androidtv.ui.DetailRowView
import org.jellyfin.androidtv.ui.itemdetail.MyDetailsOverviewRow
import org.jellyfin.androidtv.util.InfoLayoutHelper
import org.jellyfin.androidtv.util.MarkdownRenderer
import org.jellyfin.sdk.model.api.*
import android.widget.TextView
import androidx.compose.ui.unit.dp
import androidx.core.view.children

class MyDetailsOverviewRowPresenter(
	private val markdownRenderer: MarkdownRenderer,
) : RowPresenter() {

	init {
		syncActivatePolicy = SYNC_ACTIVATED_CUSTOM
	}

	override fun createRowViewHolder(parent: ViewGroup): ViewHolder {
		return ViewHolder(DetailRowView(parent.context), markdownRenderer)
	}

	override fun onBindRowViewHolder(holder: RowPresenter.ViewHolder, item: Any) {
		super.onBindRowViewHolder(holder, item)
		if (holder is ViewHolder && item is MyDetailsOverviewRow) {
			boundHolder = holder
			holder.bind(item)
		}
	}

	override fun onUnbindRowViewHolder(holder: RowPresenter.ViewHolder) {
		if (holder == boundHolder) boundHolder = null
		super.onUnbindRowViewHolder(holder)
	}

	// Erg: the details page has one overview row; keep its holder so the page can redraw it
	private var boundHolder: ViewHolder? = null

	@Suppress("UNUSED_PARAMETER")
	override fun onSelectLevelChanged(holder: RowPresenter.ViewHolder) = Unit

	fun getViewHolder(): ViewHolder? = boundHolder

	class ViewHolder(
		private val detailRowView: DetailRowView,
		private val markdownRenderer: MarkdownRenderer,
	) : RowPresenter.ViewHolder(detailRowView) {

		private val binding get() = detailRowView.binding

		private var lastSummary: String? = null
		private var lastRenderedSummary: CharSequence? = null

		fun bind(row: MyDetailsOverviewRow) {
			bindTitle(row)
			bindInfo(row)
			bindSummary(row)
			bindImage(row)
			bindResolution(row)
			bindButtons(row)
		}

		fun setSummary(summary: String?) {
			lastSummary = summary
			lastRenderedSummary = summary?.let { markdownRenderer.toMarkdownSpanned(it) }
			binding.fdSummaryText.text = lastRenderedSummary
		}
		fun setTitle(title: String?) {
			binding.fdTitle.text = title
		}

		fun setItem(row: MyDetailsOverviewRow) {
			bind(row)
		}

		fun setInfoValue3(value: String?) {
			// This method is kept for compatibility but the individual info TextViews are now hidden
			// The info is displayed as a merged line in infoTitle1
			// If needed, this could be updated to modify the merged info line
		}

		private fun bindTitle(row: MyDetailsOverviewRow) {
			binding.fdTitle.text = row.item.name

			val logoUrl = row.logoUrl
			if (logoUrl != null) {
				binding.fdTitle.isVisible = false
				binding.fdLogo.contentDescription = row.item.name
				binding.fdLogo.isVisible = true
				binding.fdLogo.tag = logoUrl
				// Erg: if the logo can't be loaded, show the text title instead of nothing
				binding.fdLogo.load(logoUrl, null, null, 1.0, 32) {
					if (binding.fdLogo.tag == logoUrl) {
						binding.fdLogo.isVisible = false
						binding.fdTitle.isVisible = true
					}
				}
			} else {
				binding.fdLogo.tag = null
				binding.fdLogo.isVisible = false
				binding.fdLogo.setImageDrawable(null)
				binding.fdTitle.isVisible = true
			}
		}

		private fun bindInfo(row: MyDetailsOverviewRow) {
			binding.fdMainInfoRow.removeAllViews()
			// Erg: describe the version that's selected, not always the first one
			val resolutionText = MediaLabelFormatter.format(
				row.item.mediaSources?.let { it.getOrNull(row.selectedMediaSourceIndex) ?: it.firstOrNull() }
			)

			if (!resolutionText.isNullOrEmpty()) {
				val resolutionTextView = android.widget.TextView(view.context).apply {
					text = resolutionText
					setTextColor(org.jellyfin.androidtv.util.Utils.getThemeColor(view.context, org.jellyfin.androidtv.R.attr.textColorPrimary))
					textSize = 12f
					setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
					gravity = android.view.Gravity.CENTER_VERTICAL
				}
				val params = android.widget.LinearLayout.LayoutParams(
					android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
					android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
				)
				params.gravity = android.view.Gravity.CENTER_VERTICAL
				resolutionTextView.layoutParams = params
				binding.fdMainInfoRow.addView(resolutionTextView)
			}

			InfoLayoutHelper.addInfoRow(
				view.context,
				row.item,
				row.item.mediaSources?.getOrNull(row.selectedMediaSourceIndex),
				binding.fdMainInfoRow,
				false
			)

			if (!resolutionText.isNullOrEmpty()) {
				val bulletTextView = android.widget.TextView(view.context).apply {
					text = "  •  "
					setTextColor(org.jellyfin.androidtv.util.Utils.getThemeColor(view.context, org.jellyfin.androidtv.R.attr.textColorPrimary))
					textSize = 16f
					setTypeface(android.graphics.Typeface.SANS_SERIF)
					gravity = android.view.Gravity.CENTER_VERTICAL
				}
				val params = android.widget.LinearLayout.LayoutParams(
					android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
					android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
				)
				params.gravity = android.view.Gravity.CENTER_VERTICAL
				bulletTextView.layoutParams = params
				binding.fdMainInfoRow.addView(bulletTextView, 1)
			}

			binding.fdGenreRow.apply {
				text = row.item.genres?.joinToString("  •  ")
				isVisible = row.item.type != BaseItemKind.PERSON
			}

			val mergedInfo = buildMergedInfoLine(row.infoItem1, row.infoItem2, row.infoItem3)

			binding.infoTitle1.apply {
				text = mergedInfo
				isVisible = mergedInfo.isNotEmpty()
			}

			if (row.item.type == BaseItemKind.PERSON) {
				binding.fdSummaryText.maxLines = 12
			}
		}

		private fun buildMergedInfoLine(vararg infoItems: InfoItem?): String {
			return infoItems
				.filterNotNull()
				.filter { it.label?.isNotEmpty() == true && it.value?.isNotEmpty() == true }
				.map { "${it.label} • ${it.value}" }
				.joinToString("  |  ")
		}

		private fun bindSummary(row: MyDetailsOverviewRow) {
			val summary = row.summary
			if (summary == lastSummary) {
				binding.fdSummaryText.text = lastRenderedSummary
				return
			}

			lastSummary = summary
			lastRenderedSummary = summary?.let { markdownRenderer.toMarkdownSpanned(it) }
			binding.fdSummaryText.text = lastRenderedSummary
		}

		private fun bindImage(row: MyDetailsOverviewRow) {
			binding.mainImage.load(row.imageDrawable, null, null, 1.0, 0)
		}

		private fun bindResolution(row: MyDetailsOverviewRow) {
		}

		private var buttonsRow: MyDetailsOverviewRow? = null

		// Erg: the button row runs under the poster's column. When the last visible button reaches
		// the poster, ask for one more button to fold into More; repeats until they fit.
		private val overflowCheck = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
			val row = binding.fdButtonRow
			val lastButton = (row.childCount - 1 downTo 0).map(row::getChildAt).firstOrNull { it.isVisible }
				?: return@OnLayoutChangeListener
			val poster = binding.mainImage
			if (!poster.isVisible || poster.width == 0) return@OnLayoutChangeListener
			val gap = (12 * row.resources.displayMetrics.density).toInt()
			val limit = binding.frameLayout.left + poster.left - gap
			// Once per layout pass: both views report the same pass, and the next fold must be
			// judged on the layout that follows this one
			if (row.left + lastButton.right > limit && !overflowPending) {
				overflowPending = true
				row.post {
					overflowPending = false
					buttonsRow?.onButtonsOverflow?.run()
				}
			}
		}
		private var overflowPending = false

		init {
			binding.fdButtonRow.addOnLayoutChangeListener(overflowCheck)
			binding.mainImage.addOnLayoutChangeListener(overflowCheck)
		}

		private fun bindButtons(row: MyDetailsOverviewRow) {
			// Erg: keep the focused button on a rebind (Seerr lookup, subtitle download, versions);
			// always jumping to the first button pulled focus back up from the rows below
			val focusedButton = binding.fdButtonRow.findFocus()
				?.let { focused -> row.actions.firstOrNull { it === focused || it.findFocus() === focused } }
			val takeFocus = buttonsRow !== row || focusedButton != null
			buttonsRow = row

			binding.fdButtonRow.removeAllViews()
			// Erg: add every button, hidden ones too. Visibility changes later (Resume after playback,
			// More, series timer) then show up without another bind; gone buttons take no space or focus.
			val buttons = row.actions

			binding.fdButtonRow.apply {
				descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
				isFocusable = true
				isFocusableInTouchMode = true

				setOnFocusChangeListener { _, hasFocus ->
					if (hasFocus && findFocus() == null) {
						post {
							buttons.firstOrNull { it.isVisible }?.requestFocus()
						}
					}
				}
			}

			buttons.forEach { button ->
				(button.parent as? ViewGroup)?.removeView(button)

				if (button.id == View.NO_ID) {
					button.id = View.generateViewId()
				}

				button.isFocusable = true
				button.isFocusableInTouchMode = true
				// Left/right follow the row's order; fixed ids would point at buttons that are now gone
				button.nextFocusLeftId = View.NO_ID
				button.nextFocusRightId = View.NO_ID

				val layoutParams = LinearLayout.LayoutParams(
					LinearLayout.LayoutParams.WRAP_CONTENT,
					LinearLayout.LayoutParams.WRAP_CONTENT
				).apply {
					marginEnd = (12 * button.context.resources.displayMetrics.density).toInt()
					weight = 0.0f
				}
				button.layoutParams = layoutParams

				binding.fdButtonRow.addView(button)
			}

			if (takeFocus) {
				val target = focusedButton?.takeIf { it.isVisible } ?: buttons.firstOrNull { it.isVisible }
				target?.post { target.requestFocus() }
			}
		}
	}
}

/**
 * Extracted formatter to keep Presenter UI-only
 */
object MediaLabelFormatter {

	fun format(mediaSource: MediaSourceInfo?): String? {
		if (mediaSource == null) return null

		val video = mediaSource.mediaStreams?.firstOrNull {
			it.type == MediaStreamType.VIDEO
		} ?: return null

		val audio = mediaSource.mediaStreams?.firstOrNull {
			it.type == MediaStreamType.AUDIO
		}

		val resolution = formatResolution(video.width, video.height)
		val videoCodec = formatVideoCodec(video.codec)
		val range = formatVideoRange(video)

		val audioInfo = audio?.let {
			listOf(
				formatAudioCodec(it.codec),
				it.language?.take(2)?.uppercase(),
				formatAudioLayout(it)
			)
		}.orEmpty()

		return (listOf(resolution, videoCodec, range) + audioInfo)
			.filter { !it.isNullOrEmpty() }
			.joinToString("  |  ")
	}

	private fun formatResolution(width: Int?, height: Int?): String {
		if (width == null || height == null) return "SD"
		return when {
			width >= 7600 || height >= 4300 -> "8K"
			width >= 3800 || height >= 2000 -> "4K"
			width >= 2500 || height >= 1400 -> "QHD"
			width >= 1800 || height >= 1000 -> "FHD"
			width >= 1280 || height >= 720 -> "HD"
			else -> "SD"
		}
	}

	private fun formatVideoCodec(codec: String?): String =
		when (codec?.uppercase()) {
			"H264", "AVC" -> "H.264"
			"HEVC", "H265" -> "H.265"
			"VP9" -> "VP9"
			"AV1" -> "AV1"
			else -> codec?.uppercase().orEmpty()
		}

	private fun formatVideoRange(video: MediaStream): String? {
		if (!video.videoDoViTitle.isNullOrBlank()) {
			return when (video.videoRangeType) {
				VideoRangeType.DOVI_WITH_HDR10 -> "Dolby Vision Hdr10"
				VideoRangeType.HDR10_PLUS -> "Dolby Vision Hdr10+"
				VideoRangeType.DOVI_WITH_HLG -> "Dolby Vision Hlg"
				else -> "Dolby Vision"
			}
		}

		return when (video.videoRangeType) {
			VideoRangeType.DOVI -> "Dolby Vision"
			VideoRangeType.HDR10 -> "HDR10"
			VideoRangeType.HDR10_PLUS -> "HDR10+"
			VideoRangeType.HLG -> "HLG"
			VideoRangeType.SDR -> "SDR"
			else -> null
		}
	}

	private fun formatAudioCodec(codec: String?): String =
		when (codec?.uppercase()) {
			"AAC" -> "AAC"
			"AC3" -> "AC3"
			"EAC3" -> "E-AC3"
			"DTS" -> "DTS"
			"DTS-HD" -> "DTS-HD"
			"DTS-X" -> "DTS-X"
			"TRUEHD" -> "Dolby TrueHD"
			"OPUS" -> "Opus"
			"VORBIS" -> "Vorbis"
			"MP3" -> "MP3"
			else -> codec?.uppercase().orEmpty()
		}

	private fun formatAudioLayout(audio: MediaStream): String {
		audio.channelLayout?.uppercase()?.let {
			return it.replace("_", " ")
		}

		return when (audio.channels) {
			1 -> "Mono"
			2 -> "Stereo"
			6 -> "5.1"
			8 -> "7.1"
			else -> "${audio.channels ?: ""}ch"
		}
	}
}
