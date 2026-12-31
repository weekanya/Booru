@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.booru.app.feature.viewer

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import com.booru.app.R
import com.booru.app.core.i18n.Strings
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.preferences.ImageQuality
import com.booru.app.core.ui.components.Motion
import com.booru.app.feature.shell.GalleryViewModel
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch




@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ImmersiveMediaViewer(
    initialIndex: Int,
    mediaList: List<RemoteMedia>,
    vm: GalleryViewModel,
    onDismiss: (Int) -> Unit,
    onDownload: (RemoteMedia) -> Unit,
    onLoadMore: (() -> Unit)? = null,
    playbackHandoff: MutableMap<String, VideoPlaybackHandoff>? = null
) {
    if (mediaList.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss(0) }
        return
    }

    val safeInitial = initialIndex.coerceIn(0, mediaList.size - 1)
    val pagerState = rememberPagerState(
        initialPage = safeInitial,
        pageCount = { mediaList.size }
    )

    var showControls by remember { mutableStateOf(true) }
    var controlsInteractionTick by remember { mutableIntStateOf(0) }
    var isVideoSeeking by remember { mutableStateOf(false) }
    var isVideoPaused by remember { mutableStateOf(false) }
    var isPageZoomed by remember { mutableStateOf(false) }
    var resetZoomKey by remember { mutableIntStateOf(0) }

    val coroutineScope = rememberCoroutineScope()
    var isContentVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isContentVisible = true
    }

    val context = LocalContext.current
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val activityWindow = remember(context) {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is android.app.Activity) break
            ctx = ctx.baseContext
        }
        (ctx as? android.app.Activity)?.window
    }

    var isClosing by remember { mutableStateOf(false) }
    val dismissWithAnimation: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            isContentVisible = false
            activityWindow?.let { win ->
                WindowCompat.getInsetsController(win, win.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
            coroutineScope.launch {
                delay(220)
                latestOnDismiss(pagerState.currentPage)
            }
        }
    }

    var backProgress by remember { mutableFloatStateOf(0f) }

    val restingPage = rememberRestingPage(pagerState)
    val restingMediaKey = mediaList.getOrNull(restingPage)?.mediaKey
    LaunchedEffect(restingPage, restingMediaKey) {
        mediaList.getOrNull(restingPage)?.let {
            vm.updateFullscreenMedia(it)
            vm.recordViewed(it)
        }
    }

    val latestLoadMore by rememberUpdatedState(onLoadMore)
    val latestMediaListSize by rememberUpdatedState(mediaList.size)
    LaunchedEffect(pagerState) {
        var lastPage = pagerState.currentPage
        androidx.compose.runtime.snapshotFlow { pagerState.currentPage to latestMediaListSize }
            .collect { (page, size) ->
                if (page != lastPage) {
                    lastPage = page
                    isPageZoomed = false
                    isVideoPaused = false
                }
                if (page >= size - 4) latestLoadMore?.invoke()
            }
    }

    LaunchedEffect(showControls, controlsInteractionTick, isVideoSeeking, isVideoPaused) {
        if (showControls && !isVideoSeeking && !isVideoPaused) {
            delay(4000)
            showControls = false
        }
    }

    Dialog(
        onDismissRequest = { dismissWithAnimation() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = LocalView.current
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, activityWindow) {
            var parent = dialogView.parent
            var targetWindow: android.view.Window? = null
            while (parent != null) {
                if (parent is DialogWindowProvider) {
                    targetWindow = parent.window
                    break
                }
                parent = parent.parent
            }
            val window = targetWindow
            fun hideBars() {
                window?.let { win ->
                    val insetsController = WindowCompat.getInsetsController(win, win.decorView)
                    insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            if (window != null) {
                window.setDimAmount(0f)
                window.setBackgroundDrawableResource(android.R.color.transparent)
                hideBars()
            }
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && !isClosing) {
                    hideBars()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                activityWindow?.let { win ->
                    WindowCompat.getInsetsController(win, win.decorView).show(WindowInsetsCompat.Type.systemBars())
                }
                if (window != null) {
                    try {
                        WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
                    } catch (_: Exception) {
                    }
                }
            }
        }

        PredictiveBackHandler(enabled = !isClosing) { events ->
            try {
                events.collect { backProgress = it.progress }
                dismissWithAnimation()
            } catch (e: kotlinx.coroutines.CancellationException) {
                backProgress = 0f
                throw e
            }
        }

        val density = androidx.compose.ui.platform.LocalDensity.current
        val dismissThresholdPx = with(density) { 100.dp.toPx() }
        val swipeLockThresholdPx = with(density) { 12.dp.toPx() }
        val controlsHideThresholdPx = with(density) { 18.dp.toPx() }
        var dragDismissOffsetY by remember { mutableFloatStateOf(0f) }
        val latestIsPageZoomed by rememberUpdatedState(isPageZoomed)
        val currentPageMedia = mediaList.getOrNull(pagerState.currentPage)
        val latestIsCurrentComic by rememberUpdatedState(
            currentPageMedia != null &&
                !currentPageMedia.isVideo &&
                !currentPageMedia.isGif &&
                currentPageMedia.width > 0 &&
                currentPageMedia.height > 0 &&
                currentPageMedia.height.toFloat() / currentPageMedia.width.toFloat() >= 3.0f
        )
        LaunchedEffect(isPageZoomed) {
            if (isPageZoomed && dragDismissOffsetY != 0f) dragDismissOffsetY = 0f
        }
        val animatedDragOffsetY by animateFloatAsState(
            targetValue = dragDismissOffsetY,
            animationSpec = Motion.spatialDefault(),
            label = "dragDismissOffset"
        )

        val backgroundAlpha by animateFloatAsState(
            targetValue = if (isContentVisible) {
                (1f - (abs(animatedDragOffsetY) / 500f)).coerceIn(0.15f, 1f)
            } else 0f,
            animationSpec = Motion.effectsDefault(),
            label = "bgAlpha"
        )

        val contentScale by animateFloatAsState(
            targetValue = if (isContentVisible) {
                (1f - (abs(animatedDragOffsetY) / 2500f)).coerceIn(0.85f, 1f)
            } else 0.92f,
            animationSpec = if (isClosing) tween(200, easing = FastOutSlowInEasing) else Motion.spatialDefault(),
            label = "contentScale"
        )

        val dragModifier = Modifier.pointerInput(dismissThresholdPx) {
            detectVerticalDragGestures(
                onVerticalDrag = { change, dragAmount ->
                    if (latestIsPageZoomed) {
                        if (dragDismissOffsetY != 0f) dragDismissOffsetY = 0f
                        return@detectVerticalDragGestures
                    }
                    if (latestIsCurrentComic && dragDismissOffsetY + dragAmount < 0f) {
                        dragDismissOffsetY = 0f
                        return@detectVerticalDragGestures
                    }
                    change.consume()
                    dragDismissOffsetY += dragAmount
                },
                onDragEnd = {
                    val shouldDismiss = if (latestIsCurrentComic) {
                        dragDismissOffsetY > dismissThresholdPx
                    } else {
                        abs(dragDismissOffsetY) > dismissThresholdPx
                    }
                    if (!latestIsPageZoomed && shouldDismiss) {
                        dismissWithAnimation()
                    } else {
                        dragDismissOffsetY = 0f
                    }
                },
                onDragCancel = {
                    dragDismissOffsetY = 0f
                }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backgroundAlpha * (1f - 0.5f * backProgress)))
                .then(dragModifier)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val backScale = 1f - 0.1f * backProgress
                        translationY = animatedDragOffsetY
                        scaleX = contentScale * backScale
                        scaleY = contentScale * backScale
                        alpha = if (isClosing) backgroundAlpha else 1f
                    }
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .viewerSwipe(pagerState, enabled = !isPageZoomed && abs(dragDismissOffsetY) < swipeLockThresholdPx),
                    userScrollEnabled = false,
                    beyondViewportPageCount = 1,
                    pageSpacing = 16.dp,
                    key = { page -> mediaList.getOrNull(page)?.mediaKey ?: page }
                ) { page ->
                    if (!rememberPageReady(pagerState, page)) return@HorizontalPager
                    val item = mediaList.getOrNull(page) ?: return@HorizontalPager
                    if (item.isVideo) {
                        BooruVideoPlayer(
                            videoUrl = vm.resolveVideoUrl(item),
                            previewUrl = item.gridImageUrl(vm.effectiveImageQuality != com.booru.app.core.preferences.ImageQuality.SAVER),
                            lang = vm.language,
                            modifier = Modifier.fillMaxSize(),
                            isActive = restingPage == page && !isClosing,
                            isExternalControls = true,
                            allowPrefetch = !vm.isMeteredNetwork,
                            externalShowControls = showControls,
                            onToggleControls = {
                                showControls = !showControls
                            },
                            onUserInteraction = {
                                controlsInteractionTick++
                                showControls = true
                            },
                            onSeekingChanged = { seeking -> isVideoSeeking = seeking },
                            onPausedChanged = { paused ->
                                if (pagerState.currentPage == page) isVideoPaused = paused
                            },
                            playbackHandoff = playbackHandoff
                        )
                    } else {
                        FullscreenZoomableImage(
                            media = item,
                            vm = vm,
                            isActive = restingPage == page,
                            resetZoomKey = if (restingPage == page) resetZoomKey else 0,
                            onZoomChanged = { zoomed ->
                                if (pagerState.currentPage == page) isPageZoomed = zoomed
                            },
                            onToggleControls = {
                                showControls = !showControls
                            }
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = (showControls || (currentPageMedia?.isVideo == true && isVideoPaused)) && isContentVisible && abs(dragDismissOffsetY) < controlsHideThresholdPx,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it },
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.80f), Color.Transparent)
                            )
                        )
                        .windowInsetsPadding(
                            WindowInsets.statusBarsIgnoringVisibility
                                .union(WindowInsets.displayCutout)
                                .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        )
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedIconButton(
                            onClick = { dismissWithAnimation() },
                            colors = IconButtonDefaults.outlinedIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.50f),
                                contentColor = Color.White
                            ),
                            shapes = IconButtonDefaults.shapes(),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = com.booru.app.core.i18n.Strings.tr(vm.language, "Back", "Назад", "戻る", "返回", "뒤로", "رجوع"))
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val current = (mediaList.getOrNull(pagerState.currentPage) ?: mediaList.last())
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.50f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                            ) {
                                Text(
                                    text = "${pagerState.currentPage + 1} / ${mediaList.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                            if (current.isVideo) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.50f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                                ) {
                                    Text(
                                        text = current.source.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val current = (mediaList.getOrNull(pagerState.currentPage) ?: mediaList.last())
                            val isFav = vm.isFavorite(current)
                            OutlinedIconButton(
                                onClick = {
                                    controlsInteractionTick++
                                    vm.toggleFavorite(current)
                                },
                                colors = IconButtonDefaults.outlinedIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.50f),
                                    contentColor = if (isFav) MaterialTheme.colorScheme.primary else Color.White
                                ),
                                shapes = IconButtonDefaults.shapes(),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                            ) {
                                Icon(
                                    if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = com.booru.app.core.i18n.Strings.tr(vm.language, "Favorite", "В избранное", "お気に入り", "收藏", "즐겨찾기", "المفضلة")
                                )
                            }

                            OutlinedIconButton(
                                onClick = {
                                    controlsInteractionTick++
                                    onDownload(current)
                                },
                                colors = IconButtonDefaults.outlinedIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.50f),
                                    contentColor = Color.White
                                ),
                                shapes = IconButtonDefaults.shapes(),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = com.booru.app.core.i18n.Strings.downloadBtn(vm.language))
                            }
                        }
                    }
                }
            }

            val currentMediaItem = mediaList.getOrNull(pagerState.currentPage)
            AnimatedVisibility(
                visible = showControls && isContentVisible && (currentMediaItem?.isVideo == false) && abs(dragDismissOffsetY) < controlsHideThresholdPx,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                        .windowInsetsPadding(
                            WindowInsets.navigationBarsIgnoringVisibility
                                .union(WindowInsets.displayCutout)
                                .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                        )
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val current = (mediaList.getOrNull(pagerState.currentPage) ?: mediaList.last())
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.50f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                            ) {
                                Text(
                                    text = current.source.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                            if (current.width > 0 && current.height > 0) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.50f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                                ) {
                                    Text(
                                        text = "${current.width} × ${current.height}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        if (isPageZoomed) {
                            OutlinedIconButton(
                                onClick = {
                                    controlsInteractionTick++
                                    resetZoomKey++
                                    isPageZoomed = false
                                },
                                colors = IconButtonDefaults.outlinedIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.50f),
                                    contentColor = Color.White
                                ),
                                shapes = IconButtonDefaults.shapes(),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                            ) {
                                Icon(Icons.Rounded.ZoomOutMap, contentDescription = com.booru.app.core.i18n.Strings.tr(vm.language, "Reset zoom", "Сбросить масштаб", "ズームをリセット", "重置缩放", "확대 초기화", "إعادة ضبط التكبير"))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FullscreenZoomableImage(
    media: RemoteMedia,
    vm: GalleryViewModel,
    isActive: Boolean,
    resetZoomKey: Int,
    onZoomChanged: (Boolean) -> Unit,
    onToggleControls: () -> Unit
) {
    val context = LocalContext.current
    val onZoomChangedLatest by rememberUpdatedState(onZoomChanged)
    val onToggleControlsLatest by rememberUpdatedState(onToggleControls)
    var rawScale by remember { mutableFloatStateOf(1f) }
    var rawOffset by remember { mutableStateOf(Offset.Zero) }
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
    val currentImageAspect by rememberUpdatedState(knownAspect ?: loadedAspect)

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

    val animatedScale by animateFloatAsState(
        targetValue = rawScale,
        animationSpec = Motion.softSpring(),
        label = "fsZoomScale"
    )
    val animatedOffset by animateOffsetAsState(
        targetValue = rawOffset,
        animationSpec = Motion.softSpring(),
        label = "fsZoomOffset"
    )

    if (isComic) {
        LongImageReader(
            isActive = isActive,
            resetZoomKey = resetZoomKey,
            onZoomChanged = onZoomChanged,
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
            onTap = { onToggleControlsLatest() },
            onRetry = {
                detailUrlIndex = 0
                retryKey++
            },
            retryLabel = com.booru.app.core.i18n.Strings.imageLoadFailed(vm.language)
        )
    } else {
        val baseViewConfiguration = androidx.compose.ui.platform.LocalViewConfiguration.current
        val snappyViewConfiguration = remember(baseViewConfiguration) {
            object : androidx.compose.ui.platform.ViewConfiguration by baseViewConfiguration {
                override val doubleTapTimeoutMillis: Long = 200L
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalViewConfiguration provides snappyViewConfiguration) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onToggleControlsLatest() },
                        onDoubleTap = { tapOffset ->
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
                        awaitFirstDown(requireUnconsumed = false)
                        var pastSlop = false
                        var accumulatedPan = Offset.Zero
                        do {
                            val event = awaitPointerEvent()
                            val canceled = event.changes.any { it.isConsumed }
                            if (canceled) break

                            val pointerCount = event.changes.size
                            if (pointerCount >= 2 || rawScale > 1.05f) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (!pastSlop) {
                                    accumulatedPan += panChange
                                    pastSlop = pointerCount >= 2 || zoomChange != 1f || accumulatedPan.getDistance() > viewConfiguration.touchSlop
                                }
                                if (!pastSlop) continue
                                val newScale = (rawScale * zoomChange).coerceIn(1f, 5f)
                                rawScale = newScale
                                val zoomed = newScale > 1.05f
                                onZoomChangedLatest(zoomed)

                                if (zoomed) {
                                    val (maxOffsetX, maxOffsetY) = computeZoomPanBounds(size, newScale, currentImageAspect)
                                    val candidate = rawOffset + panChange
                                    rawOffset = Offset(
                                        x = candidate.x.coerceIn(-maxOffsetX, maxOffsetX),
                                        y = candidate.y.coerceIn(-maxOffsetY, maxOffsetY)
                                    )
                                } else {
                                    rawOffset = Offset.Zero
                                }
                                event.changes.forEach { it.consume() }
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
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = animatedScale
                        scaleY = animatedScale
                        translationX = animatedOffset.x
                        translationY = animatedOffset.y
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
                    LoadingIndicator(modifier = Modifier.size(44.dp), color = MaterialTheme.colorScheme.primary)
                } else if (state is coil3.compose.AsyncImagePainter.State.Error) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable {
                                detailUrlIndex = 0
                                retryKey++
                            }
                    ) {
                        Icon(
                            Icons.Rounded.BrokenImage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }
            }
        }
        }
    }
}
