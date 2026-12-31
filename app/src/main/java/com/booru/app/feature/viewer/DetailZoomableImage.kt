@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.feature.viewer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.preferences.ImageQuality
import com.booru.app.core.tags.TagCategory
import com.booru.app.core.tags.TagClassifier
import com.booru.app.core.ui.components.HeartBurstOverlay
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.feature.shell.GalleryViewModel
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun computeZoomPanBounds(containerSize: IntSize, scale: Float, imageAspect: Float?): Pair<Float, Float> {
    val cw = containerSize.width.toFloat()
    val ch = containerSize.height.toFloat()
    if (cw <= 0f || ch <= 0f || scale <= 1f) return 0f to 0f
    val fittedW: Float
    val fittedH: Float
    if (imageAspect != null && imageAspect > 0f) {
        val containerAspect = cw / ch
        if (imageAspect > containerAspect) {
            fittedW = cw
            fittedH = cw / imageAspect
        } else {
            fittedH = ch
            fittedW = ch * imageAspect
        }
    } else {
        fittedW = cw
        fittedH = ch
    }
    val maxX = ((fittedW * scale - cw) / 2f).coerceAtLeast(0f)
    val maxY = ((fittedH * scale - ch) / 2f).coerceAtLeast(0f)
    return maxX to maxY
}

@Composable
fun DetailZoomableImage(
    media: RemoteMedia,
    vm: GalleryViewModel,
    isActive: Boolean,
    resetZoomKey: Int = 0,
    onZoomChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val onZoomChangedLatest by rememberUpdatedState(onZoomChanged)
    var rawScale by remember(media.mediaKey) { mutableFloatStateOf(1f) }
    var rawOffset by remember(media.mediaKey) { mutableStateOf(Offset.Zero) }
    val preferredUrl = vm.resolveMediaUrl(media)
    val detailUrls = remember(preferredUrl, media.sample, media.url, media.preview) {
        listOf(preferredUrl, media.sample, media.url, media.preview)
            .filter { it.isNotBlank() }
            .distinct()
    }
    var detailUrlIndex by remember(media.mediaKey, detailUrls) { mutableIntStateOf(0) }
    var retryKey by remember(media.mediaKey, detailUrls) { mutableIntStateOf(0) }
    val thumbnailKey = remember(media.mediaKey, vm.effectiveImageQuality) {
        media.gridImageUrl(vm.effectiveImageQuality != com.booru.app.core.preferences.ImageQuality.SAVER)
    }
    val isComic = remember(media.mediaKey) {
        !media.isGif && media.width > 0 && media.height > 0 && media.height.toFloat() / media.width.toFloat() >= 3.0f
    }
    val knownAspect = remember(media.mediaKey) {
        if (media.width > 0 && media.height > 0) media.width.toFloat() / media.height else null
    }
    var loadedAspect by remember(media.mediaKey) { mutableStateOf<Float?>(null) }
    val imageAspect = knownAspect ?: loadedAspect

    LaunchedEffect(isActive) {
        if (!isComic && !isActive) {
            rawScale = 1f
            rawOffset = Offset.Zero
            onZoomChangedLatest(false)
        }
    }

    LaunchedEffect(resetZoomKey) {
        if (!isComic && resetZoomKey > 0) {
            rawScale = 1f
            rawOffset = Offset.Zero
            onZoomChangedLatest(false)
        }
    }

    val detailTargetUrl = detailUrls.getOrElse(detailUrlIndex) { preferredUrl }
    val requestIndex = detailUrlIndex
    val requestRetryKey = retryKey

    if (isComic) {
        var comicZoomed by remember(media.mediaKey) { mutableStateOf(false) }
        var localResetKey by remember(media.mediaKey) { mutableIntStateOf(0) }
        Box(modifier = Modifier.fillMaxSize()) {
            LongImageReader(
                isActive = isActive,
                resetZoomKey = resetZoomKey + localResetKey,
                onZoomChanged = { zoomed ->
                    comicZoomed = zoomed
                    onZoomChangedLatest(zoomed)
                },
                model = remember(media.mediaKey, detailUrls, detailTargetUrl, thumbnailKey, retryKey) {
                    ImageRequest.Builder(context)
                        .data(detailTargetUrl)
                        .placeholderMemoryCacheKey(thumbnailKey)
                        .memoryCacheKeyExtra("retry", retryKey.toString())
                        .crossfade(260)
                        .listener(onError = { _, _ ->
                            if (detailUrlIndex == requestIndex && retryKey == requestRetryKey && requestIndex < detailUrls.lastIndex) {
                                detailUrlIndex = requestIndex + 1
                            }
                        })
                        .build()
                },
                contentDescription = media.tagList.take(6).joinToString(", "),
                modifier = Modifier.fillMaxSize(),
                onRetry = {
                    detailUrlIndex = 0
                    retryKey++
                },
                retryLabel = Strings.imageLoadFailed(vm.language)
            )
            if (comicZoomed) {
                FilledTonalIconButton(
                    onClick = { localResetKey++ },
                    shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .size(40.dp)
                ) {
                    Icon(
                        Icons.Rounded.ZoomOutMap,
                        contentDescription = Strings.tr(vm.language, "Reset zoom", "Сбросить зум", "ズームをリセット", "重置缩放", "확대 초기화", "إعادة التكبير"),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    } else {
        val animatedScale by animateFloatAsState(
            targetValue = rawScale,
            animationSpec = Motion.softSpring(),
            label = "zoomScale"
        )
        val animatedOffset by animateOffsetAsState(
            targetValue = rawOffset,
            animationSpec = Motion.softSpring(),
            label = "zoomOffset"
        )

        val haptic = LocalHapticFeedback.current
        var showHeartBurst by remember(media.mediaKey) { mutableStateOf(false) }
        val currentImageAspect by rememberUpdatedState(imageAspect)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(media.mediaKey) {
                    detectTapGestures(
                        onLongPress = {
                            if (rawScale <= 1.05f) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (!vm.isFavorite(media)) {
                                    vm.toggleFavorite(media)
                                }
                                showHeartBurst = true
                            }
                        },
                        onDoubleTap = { tapOffset ->
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            if (rawScale > 1.05f) {
                                rawScale = 1f
                                rawOffset = Offset.Zero
                                onZoomChangedLatest(false)
                            } else {
                                val newScale = 2.5f
                                rawScale = newScale
                                val (maxOffsetX, maxOffsetY) = computeZoomPanBounds(size, newScale, currentImageAspect)
                                val targetX = (size.width.toFloat() / 2f - tapOffset.x) * (newScale - 1f)
                                val targetY = (size.height.toFloat() / 2f - tapOffset.y) * (newScale - 1f)
                                rawOffset = Offset(
                                    x = targetX.coerceIn(-maxOffsetX, maxOffsetX),
                                    y = targetY.coerceIn(-maxOffsetY, maxOffsetY)
                                )
                                onZoomChangedLatest(true)
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        var zoom = 1f
                        var pan = Offset.Zero
                        var pastTouchSlop = false
                        val touchSlop = viewConfiguration.touchSlop

                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val canceled = event.changes.any { it.isConsumed }
                            if (canceled) break

                            val pointerCount = event.changes.size
                            if (pointerCount >= 2 || rawScale > 1.05f) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()

                                if (!pastTouchSlop) {
                                    zoom *= zoomChange
                                    pan += panChange
                                    val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                    val zoomMotion = abs(1 - zoom) * centroidSize
                                    val panMotion = pan.getDistance()

                                    if (pointerCount >= 2 || zoomMotion > touchSlop || panMotion > touchSlop) {
                                        pastTouchSlop = true
                                    }
                                }

                                if (pastTouchSlop) {
                                    val newScale = (rawScale * zoomChange).coerceIn(1f, 4.5f)
                                    rawScale = newScale
                                    val isZoomNow = newScale > 1.05f
                                    onZoomChangedLatest(isZoomNow)

                                    if (isZoomNow) {
                                        val (maxOffsetX, maxOffsetY) = computeZoomPanBounds(size, newScale, currentImageAspect)
                                        val candidateOffset = rawOffset + panChange
                                        rawOffset = Offset(
                                            x = candidateOffset.x.coerceIn(-maxOffsetX, maxOffsetX),
                                            y = candidateOffset.y.coerceIn(-maxOffsetY, maxOffsetY)
                                        )
                                    } else {
                                        rawOffset = Offset.Zero
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            var imageState by remember(media.mediaKey, detailTargetUrl, retryKey) {
                mutableStateOf<coil3.compose.AsyncImagePainter.State>(coil3.compose.AsyncImagePainter.State.Empty)
            }
            Box(
                modifier = Modifier
                    .then(if (imageAspect != null) Modifier.aspectRatio(imageAspect) else Modifier.fillMaxSize())
                    .graphicsLayer {
                        scaleX = animatedScale
                        scaleY = animatedScale
                        translationX = animatedOffset.x
                        translationY = animatedOffset.y
                        shape = ShapeTokens.ExtraLarge
                        clip = true
                    },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = remember(media.mediaKey, detailUrls, detailTargetUrl, thumbnailKey, retryKey) {
                        ImageRequest.Builder(context)
                            .data(detailTargetUrl)
                            .placeholderMemoryCacheKey(thumbnailKey)
                            .crossfade(260)
                            .apply { if (retryKey > 0) memoryCacheKeyExtra("retry", retryKey.toString()) }
                            .allowHardware(!media.isGif)
                            .listener(
                                onSuccess = { _, result ->
                                    if (knownAspect == null && result.image.width > 0 && result.image.height > 0) {
                                        loadedAspect = result.image.width.toFloat() / result.image.height
                                    }
                                },
                                onError = { _, _ ->
                                    if (detailUrlIndex == requestIndex && retryKey == requestRetryKey && requestIndex < detailUrls.lastIndex) {
                                        detailUrlIndex = requestIndex + 1
                                    }
                                }
                            )
                            .build()
                    },
                    contentDescription = media.tagList.take(6).joinToString(", "),
                    contentScale = ContentScale.Fit,
                    onState = { imageState = it },
                    modifier = Modifier.fillMaxSize()
                )
                val state = imageState
                if (state is coil3.compose.AsyncImagePainter.State.Loading) {
                    LoadingIndicator(modifier = Modifier.size(40.dp), color = MaterialTheme.colorScheme.primary)
                } else if (state is coil3.compose.AsyncImagePainter.State.Error) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable {
                                detailUrlIndex = 0
                                retryKey++
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Rounded.BrokenImage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = Strings.imageLoadFailed(vm.language),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    }
                }
            }

            if (rawScale > 1.05f) {
                FilledTonalIconButton(
                    onClick = {
                        rawScale = 1f
                        rawOffset = Offset.Zero
                        onZoomChangedLatest(false)
                    },
                    shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .size(40.dp)
                ) {
                    Icon(
                        Icons.Rounded.ZoomOutMap,
                        contentDescription = Strings.tr(vm.language, "Reset zoom", "Сбросить зум", "ズームをリセット", "重置缩放", "확대 초기화", "إعادة التكبير"),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            HeartBurstOverlay(
                visible = showHeartBurst,
                onAnimationEnd = { showHeartBurst = false }
            )
        }
    }
}
