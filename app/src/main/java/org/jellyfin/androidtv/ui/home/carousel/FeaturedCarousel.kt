package org.jellyfin.androidtv.ui.home.carousel

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.CarouselDefaults
import androidx.tv.material3.CarouselState
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.ShapeDefaults
import androidx.tv.material3.Text
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.composable.AsyncImage
import org.jellyfin.androidtv.ui.composable.modifier.getBackdropFadingColor
import org.jellyfin.sdk.api.client.ApiClient
import org.koin.compose.koinInject
import kotlin.random.Random

@Composable
private fun SnowfallEffect(
	modifier: Modifier = Modifier,
	snowflakeCount: Int = 30
) {
	val snowflakes = remember {
		List(snowflakeCount) {
			SnowflakeState(
				x = Random.nextFloat(),
				y = Random.nextFloat() * -0.3f,
				size = Random.nextFloat() * 5f + 3f,
				speed = Random.nextFloat() * 0.2f + 0.1f,
				drift = Random.nextFloat() * 0.2f - 0.1f
			)
		}
	}

	var timeNanos by remember { mutableLongStateOf(0L) }

	LaunchedEffect(Unit) {
		while (true) {
			withFrameNanos { timeNanos = it }
		}
	}

	Canvas(
		modifier = modifier
			.fillMaxSize()
			.drawWithCache {
				val snowColor = Color.White.copy(alpha = 0.8f)

				onDrawBehind {
					val timeSeconds = timeNanos / 1_000_000_000f

					snowflakes.forEach { snowflake ->
						val adjustedTime = timeSeconds * snowflake.speed

						val yPos =
							((snowflake.y + adjustedTime) % 1.3f) * size.height

						val xPos =
							(snowflake.x +
								kotlin.math.sin(adjustedTime * 2f) *
								snowflake.drift) * size.width

						drawCircle(
							color = snowColor,
							radius = snowflake.size,
							center = Offset(xPos, yPos)
						)
					}
				}
			}
	) {}
}

private data class SnowflakeState(
    val x: Float,
    val y: Float,
    val size: Float,
    val speed: Float,
    val drift: Float
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FeaturedCarousel(
	items: List<CarouselItem>,
	onItemSelected: (CarouselItem) -> Unit,
	modifier: Modifier = Modifier,
	/** Erg: OK on the banner ("Watch Now"); holding OK, Menu or Info opens [onItemSelected] instead. */
	onItemPlay: (CarouselItem) -> Unit = onItemSelected,
	isPaused: Boolean = false,
	activeIndex: Int = 0,
	onActiveIndexChanged: (Int) -> Unit = {}
) {
	// The home screen only shows the carousel when it has items
	if (items.isEmpty()) return

	var isCarouselFocused by remember { mutableStateOf(false) }
	val borderAlpha by androidx.compose.animation.core.animateFloatAsState(
		targetValue = if (isCarouselFocused) 1f else 0.1f,
		animationSpec = androidx.compose.animation.core.tween(200),
		label = "carousel-border",
	)
	var actualCarouselIndex by remember { mutableIntStateOf(activeIndex) }
	val carouselState = remember { CarouselState() }

	var currentIndex by remember { mutableIntStateOf(activeIndex) }
	val context = LocalContext.current
	// Each Left/Right press pauses auto-scroll for 5 s after the latest press
	var lastManualNavigationTime by remember { mutableLongStateOf(0L) }
	var autoScrollEnabled by remember { mutableStateOf(true) }
	LaunchedEffect(lastManualNavigationTime) {
		if (lastManualNavigationTime == 0L) return@LaunchedEffect
		autoScrollEnabled = false
		kotlinx.coroutines.delay(5000L)
		autoScrollEnabled = true
	}

	LaunchedEffect(activeIndex) {
		if (activeIndex != currentIndex) {
			currentIndex = activeIndex
			actualCarouselIndex = activeIndex
		}
	}

	LaunchedEffect(isPaused, autoScrollEnabled, isCarouselFocused) {
		if (items.size > 1 && autoScrollEnabled && !isCarouselFocused && !isPaused) {
			while (true) {
				kotlinx.coroutines.delay(8000L) // 8 seconds delay

				if (autoScrollEnabled && !isCarouselFocused && !isPaused) {
					val newIndex = (currentIndex + 1) % items.size
					currentIndex = newIndex
					actualCarouselIndex = newIndex
					onActiveIndexChanged(newIndex)
				} else {
					break
				}
			}
		}
	}

	// Don't steal focus pls
	Android12CompatibleCarousel(
		items = items,
		currentIndex = currentIndex,
		onItemSelected = onItemSelected,
		onItemPlay = onItemPlay,
		onNavigate = { newIndex ->
			currentIndex = newIndex
			actualCarouselIndex = newIndex
			onActiveIndexChanged(newIndex)
		},
		onManualNavigation = { isManual ->
			if (isManual) lastManualNavigationTime = System.currentTimeMillis()
		},
		isCarouselFocused = isCarouselFocused,
		borderAlpha = borderAlpha,
		modifier = modifier
			.onFocusChanged { focusState ->
				isCarouselFocused = focusState.isFocused
			}
	)
}

@Composable
private fun Android12CompatibleCarousel(
	items: List<CarouselItem>,
	currentIndex: Int,
	onItemSelected: (CarouselItem) -> Unit,
	onItemPlay: (CarouselItem) -> Unit,
	onNavigate: (Int) -> Unit,
	onManualNavigation: (Boolean) -> Unit,
	isCarouselFocused: Boolean,
	borderAlpha: Float,
	modifier: Modifier = Modifier
) {
	// Erg: the title is often shown as a logo image only, so say it (and where we are) for TalkBack
	val carouselDescription = items.getOrNull(currentIndex)?.let { item ->
		androidx.compose.ui.res.stringResource(org.jellyfin.androidtv.R.string.erg_featured_carousel_item, item.title, currentIndex + 1, items.size)
	} ?: androidx.compose.ui.res.stringResource(org.jellyfin.androidtv.R.string.erg_featured_carousel)
	val carouselFocusRequester = remember { FocusRequester() }
	var carouselHasFocus by remember { mutableStateOf(false) }
	// OK plays on release; held down long enough it opens the details instead
	var okLongPressed by remember { mutableStateOf(false) }
	var okDown by remember { mutableStateOf(false) }

	Box(
		modifier = modifier
			.fillMaxSize()
			.focusRequester(carouselFocusRequester)
			.focusable()
			.onFocusChanged { focusState ->
				carouselHasFocus = focusState.isFocused
				timber.log.Timber.d("Android12CompatibleCarousel focus changed: ${focusState.isFocused}")
			}
			.onKeyEvent { keyEvent ->
				val item = items.getOrNull(currentIndex) ?: return@onKeyEvent false
				if (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter) {
					when (keyEvent.type) {
						KeyEventType.KeyDown -> {
							if (keyEvent.nativeKeyEvent.repeatCount == 0) {
								okDown = true
								okLongPressed = false
							} else if (okDown && !okLongPressed) {
								okLongPressed = true
								onItemSelected(item)
							}
						}
						KeyEventType.KeyUp -> {
							if (okDown && !okLongPressed) onItemPlay(item)
							okDown = false
							okLongPressed = false
						}
					}
					return@onKeyEvent true
				}

				if (keyEvent.type != KeyEventType.KeyDown) {
					return@onKeyEvent false
				}

				when (keyEvent.key) {
					Key.MediaPlay, Key.MediaPlayPause -> {
						onItemPlay(item)
						true
					}
					Key.Menu, Key.Info -> {
						onItemSelected(item)
						true
					}
					Key.DirectionLeft -> {
						if (items.isNotEmpty()) {
							onManualNavigation(true)
							val newIndex = if (currentIndex == 0) items.size - 1 else currentIndex - 1
							timber.log.Timber.d("Manual navigation: previous item $newIndex")
							onNavigate(newIndex)
						}
						true
					}
					Key.DirectionRight -> {
						if (items.isNotEmpty()) {
							onManualNavigation(true)
							val newIndex = (currentIndex + 1) % items.size
							timber.log.Timber.d("Manual navigation: next item $newIndex")
							onNavigate(newIndex)
						}
						true
					}
					else -> false
				}
			}
			.border(
				width = 2.dp,
				color = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.onBackground.copy(alpha = borderAlpha),
				shape = org.jellyfin.androidtv.ui.composable.item.rememberBannerShape(),
			)
			.clip(org.jellyfin.androidtv.ui.composable.item.rememberBannerShape())
			.semantics {
				contentDescription = carouselDescription
			}
	) {
		if (items.isNotEmpty()) {

			// Crossfade between slides instead of swapping instantly
			androidx.compose.animation.AnimatedContent(
				targetState = currentIndex.coerceIn(items.indices),
				transitionSpec = {
					androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(450)) togetherWith
						androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(450))
				},
				label = "carousel-slide",
				modifier = Modifier.fillMaxSize(),
			) { index ->
				val item = items[index]
				Box(Modifier.fillMaxSize()) {
					CarouselItemBackground(item = item, modifier = Modifier.fillMaxSize())
					CarouselItemForeground(
						item = item,
						isCarouselFocused = carouselHasFocus,
						onItemSelected = { onItemSelected(item) },
						modifier = Modifier.fillMaxSize()
					)
				}
			}

			val userPreferences = koinInject<UserPreferences>()
			if (userPreferences[UserPreferences.snowfallEnabled]) {
				SnowfallEffect(modifier = Modifier.fillMaxSize())
			}

			// Indicator
			CarouselIndicator(
				itemCount = items.size,
				activeItemIndex = currentIndex,
				modifier = Modifier.align(Alignment.BottomEnd)
			)
		}
	}
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun BoxScope.CarouselIndicator(
	itemCount: Int,
	activeItemIndex: Int,
	modifier: Modifier = Modifier
) {
	Box(
		modifier = modifier
			.padding(16.dp)
			.background(org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text.copy(alpha = 0.1f))
			.graphicsLayer {
				clip = true
				shape = ShapeDefaults.ExtraSmall
			}
			.align(Alignment.BottomEnd)
	) {
		CarouselDefaults.IndicatorRow(
			modifier = Modifier
				.align(Alignment.BottomEnd)
				.padding(8.dp),
			itemCount = itemCount,
			activeItemIndex = activeItemIndex,
			indicator = { isActive ->
				val dot = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text
				Box(
					Modifier
						.size(8.dp)
						.background(if (isActive) dot else dot.copy(alpha = 0.35f), androidx.compose.foundation.shape.CircleShape)
				)
			},
		)
	}
}

@Composable
private fun CarouselItemForeground(
	item: CarouselItem,
	isCarouselFocused: Boolean = false,
	onItemSelected: () -> Unit,
	modifier: Modifier = Modifier
) {
	val api = koinInject<ApiClient>()

	Box(
		modifier = modifier,
		contentAlignment = Alignment.BottomStart
	) {
		item.logoUrl?.let { logoUrl ->
			Box(
				modifier = Modifier
					.align(Alignment.TopStart)
					.padding(start = 24.dp, top = 16.dp)
			) {
				AsyncImage(
					modifier = Modifier
						.height(98.dp)
						.width(214.dp),
					url = logoUrl
				)
			}
		} ?: run {
			Box(
				modifier = Modifier
					.align(Alignment.TopStart)
					.padding(start = 24.dp, top = 48.dp)
			) {
				Text(
					text = item.title,
					style = MaterialTheme.typography.labelLarge.copy(
						fontSize = 28.sp,
						fontWeight = FontWeight.Bold,
						lineHeight = 32.sp,
						shadow = Shadow(
							color = Color.Black.copy(alpha = 0.7f),
							offset = Offset(x = 2f, y = 4f),
							blurRadius = 4f
						)
					),
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
					color = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text,
					modifier = Modifier.fillMaxWidth(0.465f)

				)
			}
		}

		Column(
			modifier = Modifier
				.fillMaxSize()
				.padding(start = 28.dp, top = 110.dp, bottom = 50.dp, end = 0.dp),
			verticalArrangement = Arrangement.Top,
			horizontalAlignment = Alignment.Start
		) {

			val yearAndRuntime = listOfNotNull(
				item.getYear().takeIf { it.isNotEmpty() },
				item.getRuntime().takeIf { it.isNotEmpty() }
			).joinToString("  •  ")

			Row(
				modifier = Modifier.padding(top = 8.dp),
				horizontalArrangement = Arrangement.spacedBy(1.dp),
				verticalAlignment = Alignment.CenterVertically
			) {
				if (yearAndRuntime.isNotEmpty()) {
					Text(
						text = yearAndRuntime,
						style = MaterialTheme.typography.titleMedium.copy(
							fontSize = 16.sp,
							color = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text.copy(alpha = 0.8f)
						)
					)
				}

				// Always show ratings by default, regardless of user preference
				item.communityRating?.let { communityRating ->
					if (communityRating > 0) {
						if (yearAndRuntime.isNotEmpty()) {
							Text(
								text = " • ",
								style = MaterialTheme.typography.titleMedium.copy(
									fontSize = 16.sp,
									color = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text.copy(alpha = 0.8f)
								)
							)
						}
						Row(
							horizontalArrangement = Arrangement.spacedBy(4.dp),
							verticalAlignment = Alignment.CenterVertically
						) {
							Icon(
								painter = painterResource(id = org.jellyfin.androidtv.R.drawable.ic_star),
								contentDescription = null,
								tint = Color.Unspecified,
								modifier = Modifier.size(18.dp)
							)
							Spacer(Modifier.size(0.dp))
							Text(
								text = String.format("%.1f", communityRating),
								style = MaterialTheme.typography.titleMedium.copy(
									fontSize = 16.sp,
									color = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text.copy(alpha = 0.8f)
								)
							)
						}
					}
				}

				item.criticRating?.let { criticRating ->
					if (criticRating > 0) {
						if (yearAndRuntime.isNotEmpty() || (item.communityRating ?: 0f) > 0) {
							Text(
								text = " • ",
								style = MaterialTheme.typography.titleMedium.copy(
									fontSize = 16.sp,
									color = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text.copy(alpha = 0.8f)
								)
							)
						}
						Row(
							horizontalArrangement = Arrangement.spacedBy(4.dp),
							verticalAlignment = Alignment.CenterVertically
						) {
							val tomatoDrawable = if (criticRating >= 60f) {
								org.jellyfin.androidtv.R.drawable.ic_rt_fresh
							} else {
								org.jellyfin.androidtv.R.drawable.ic_rt_rotten
							}
							Icon(
								painter = painterResource(id = tomatoDrawable),
								contentDescription = null,
								tint = Color.Unspecified,
								modifier = Modifier.size(16.dp)
							)
							Spacer(Modifier.size(0.dp))
							Text(
								text = "${String.format("%.0f", criticRating)}%",
								style = MaterialTheme.typography.titleMedium.copy(
									fontSize = 16.sp,
									color = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text.copy(alpha = 0.8f)
								)
							)
						}
					}
				}

				item.parentalRating?.let { parentalRating ->
					if (parentalRating.isNotBlank()) {
						if (yearAndRuntime.isNotEmpty() || (item.communityRating ?: 0f) > 0 || (item.criticRating ?: 0f) > 0) {
							Text(
								text = " • ",
								style = MaterialTheme.typography.titleMedium.copy(
									fontSize = 16.sp,
									color = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text.copy(alpha = 0.8f)
								)
							)
						}
						Text(
							text = parentalRating,
							style = MaterialTheme.typography.titleMedium.copy(
								fontSize = 16.sp,
								color = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text.copy(alpha = 0.8f),
								fontWeight = FontWeight.Normal
							)
						)
					}
				}
			}

			if (item.description.isNotBlank()) {
				Text(
					text = item.description,
					style = MaterialTheme.typography.titleMedium.copy(
						fontSize = 14.sp,
						color = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.text.copy(alpha = 0.9f),
						shadow = Shadow(
							color = Color.Black.copy(alpha = 0.7f),
							offset = Offset(x = 2f, y = 4f),
							blurRadius = 4f
						)
					),
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier
						.padding(top = 8.dp)
						.fillMaxWidth(0.465f)
				)
			} else {
				// Debug logging for missing description
				timber.log.Timber.w("No description available for item: ${item.title}")
			}
		}

		Box(
			modifier = Modifier
				.align(Alignment.BottomStart)
				.padding(start = 19.dp, bottom = 12.dp)
		) {
			WatchNowButton(onItemSelected = onItemSelected)
		}
	}
}

@Composable
private fun CarouselItemBackground(item: CarouselItem, modifier: Modifier = Modifier) {
	val imageUrl = item.backdropUrl ?: item.imageUrl

	val backgroundService: org.jellyfin.androidtv.data.service.BackgroundService = koinInject()
	val backdropFadingIntensity by backgroundService.backdropFadingIntensity.collectAsState()
	val localContext = androidx.compose.ui.platform.LocalContext.current

	val typedArray = localContext.theme.obtainStyledAttributes(
		intArrayOf(org.jellyfin.androidtv.R.attr.backdrop_fading_color)
	)
	typedArray.recycle()

	val fadingColor = getBackdropFadingColor()

	Box(modifier = modifier.fillMaxSize()) {
		AsyncImage(
			modifier = androidx.compose.ui.Modifier
				.width(600.dp)
				.aspectRatio(16f / 10f)
				.align(androidx.compose.ui.Alignment.TopEnd),
			url = imageUrl,
			scaleType = android.widget.ImageView.ScaleType.FIT_END
		)

		//  This fading effect shit breaks if you change even a bit, keep the sweet spot as is
		Box(
			modifier = androidx.compose.ui.Modifier
				.fillMaxSize()
				.background(
					brush = Brush.horizontalGradient(
						0f to fadingColor,
						0.42f to fadingColor,
						0.49f to Color.Transparent,
						1f to Color.Transparent
					)
				)
		)
	}
}

@Composable
private fun WatchNowButton(onItemSelected: () -> Unit) {
	val buttonFocusRequester = remember { FocusRequester() }

	Button(
		onClick = onItemSelected,
		modifier = Modifier
			.padding(top = 15.dp)
			.focusRequester(buttonFocusRequester),
		contentPadding = androidx.compose.foundation.layout.PaddingValues(
			start = 0.9.dp,
			end = 15.3.dp,
			bottom = 0.dp
		),
		shape = ButtonDefaults.shape(shape = org.jellyfin.androidtv.ui.composable.item.rememberButtonShape()),
		colors = ButtonDefaults.colors(
			containerColor = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.highlight.copy(alpha = 0.8f),
			contentColor = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.onHighlight,
			focusedContainerColor = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.highlight,
			focusedContentColor = org.jellyfin.androidtv.ui.base.JellyfinTheme.colorScheme.onHighlight,
		),
		scale = ButtonDefaults.scale(scale = 0.85f),
		glow = ButtonDefaults.glow()
	) {
		Icon(
			imageVector = Icons.Outlined.PlayArrow,
			contentDescription = null,
			modifier = Modifier.size(22.5.dp)

		)
		Spacer(Modifier.size(3.6.dp))
		Text(
			text = androidx.compose.ui.res.stringResource(org.jellyfin.androidtv.R.string.erg_watch_now),
			style = MaterialTheme.typography.titleMedium.copy(
				fontSize = 13.8.sp,
				fontWeight = FontWeight.Medium
			)
		)
	}
}
