@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.view.ViewGroup
import java.util.Locale
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.Crossfade
import kotlin.math.abs
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.compositeOver
import coil3.request.crossfade
import coil3.request.allowHardware
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.booru.app.GalleryViewModel
import com.booru.app.RemoteMedia
import com.booru.app.data.AppLanguage
import androidx.compose.ui.text.style.TextAlign
import com.booru.app.data.Strings
import com.booru.app.data.TagClassifier
import com.booru.app.data.TagCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal data class VideoPlaybackHandoff(
    val positionMs: Long,
    val isMuted: Boolean,
    val playbackSpeed: Float,
    val userPaused: Boolean
)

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MediaDetailSheet(
    initialIndex: Int = 0,
    mediaList: List<RemoteMedia>,
    vm: GalleryViewModel,
    onDismiss: () -> Unit,
    onLoadMore: (() -> Unit)? = null,
    onNavigateToExplore: (() -> Unit)? = null
) {
    val viewerList = rememberViewerList(mediaList)
    if (viewerList.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val mappedInitial = remember(viewerList) {
        val targetKey = mediaList.getOrNull(initialIndex)?.mediaKey
        if (targetKey != null) {
            viewerList.indexOfFirst { it.mediaKey == targetKey }.takeIf { it >= 0 } ?: 0
        } else {
            initialIndex.coerceIn(0, viewerList.lastIndex)
        }
    }
    MediaDetailSheetContent(
        initialIndex = mappedInitial,
        mediaList = viewerList,
        vm = vm,
        onDismiss = onDismiss,
        onLoadMore = onLoadMore,
        onNavigateToExplore = onNavigateToExplore,
        onRemoveItem = { key -> viewerList.removeAll { it.mediaKey == key } }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun MediaDetailSheetContent(
    initialIndex: Int,
    mediaList: List<RemoteMedia>,
    vm: GalleryViewModel,
    onDismiss: () -> Unit,
    onLoadMore: (() -> Unit)?,
    onNavigateToExplore: (() -> Unit)?,
    onRemoveItem: (String) -> Unit
) {
    if (mediaList.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val context = LocalContext.current
    val showMessage = LocalShowMessage.current
    val lang = vm.language
    val coroutineScope = rememberCoroutineScope()

    val safeInitial = initialIndex.coerceIn(0, mediaList.size - 1)
    val pagerState = rememberPagerState(
        initialPage = safeInitial,
        pageCount = { mediaList.size }
    )

    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var resetZoomKey by remember { mutableIntStateOf(0) }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var selectedTagForAction by remember { mutableStateOf<String?>(null) }
    var isTagsExpanded by remember { mutableStateOf(false) }
    var showTrueFullscreen by remember { mutableStateOf(false) }
    val playbackHandoff = remember { HashMap<String, VideoPlaybackHandoff>() }

    val sheetState = rememberExpandedSheetState()

    val restingPage = rememberRestingPage(pagerState)
    val currentMedia = mediaList[restingPage.coerceIn(0, mediaList.lastIndex)]
    val pageMedia = mediaList[pagerState.currentPage.coerceIn(0, mediaList.lastIndex)]
    var tagCategoryVersion by remember { mutableIntStateOf(com.booru.app.data.TagCategoryCache.version) }
    LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow { com.booru.app.data.TagCategoryCache.version to pagerState.isScrollInProgress }
            .collect { (version, scrolling) -> if (!scrolling) tagCategoryVersion = version }
    }
    val isDownloading = currentMedia.mediaKey in vm.activeDownloads

    LaunchedEffect(currentMedia.mediaKey) {
        vm.updateFullscreenMedia(currentMedia)
        vm.recordViewed(currentMedia)
    }

    LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow { pagerState.currentPage }.collect { isCurrentPageZoomed = false }
    }

    val latestLoadMore by rememberUpdatedState(onLoadMore)
    val latestMediaListSize by rememberUpdatedState(mediaList.size)
    LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow { pagerState.currentPage to latestMediaListSize }
            .collect { (page, size) -> if (page >= size - 4) latestLoadMore?.invoke() }
    }

    fun downloadCurrentMedia(media: RemoteMedia) {
        vm.downloadMedia(media)
    }

    fun applyWallpaper(target: Int, media: RemoteMedia) {
        vm.applyWallpaper(target, media)
    }

    SheetMotion {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            modifier = Modifier.statusBarsPadding(),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = null,
            sheetState = sheetState,
            shape = ShapeTokens.ExtraLargeIncreasedTop
        ) {
            BackHandler(enabled = isCurrentPageZoomed) {
                resetZoomKey++
                isCurrentPageZoomed = false
            }
            Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 36.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier.size(width = 32.dp, height = 4.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    ) {}
                }
    
                val windowHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
                    androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp()
                }
                val frameHeight = (windowHeight * 0.62f).coerceIn(360.dp, 640.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(frameHeight)
                        .clip(ShapeTokens.ExtraLarge),
                    contentAlignment = Alignment.Center
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxSize()
                            .viewerSwipe(pagerState, enabled = !isCurrentPageZoomed),
                        beyondViewportPageCount = 1,
                        pageSpacing = 12.dp,
                        userScrollEnabled = false,
                        key = { page -> mediaList.getOrNull(page)?.mediaKey ?: page }
                    ) { page ->
                        if (!rememberPageReady(pagerState, page)) return@HorizontalPager
                        val item = mediaList.getOrNull(page) ?: return@HorizontalPager
                        if (item.isVideo && showTrueFullscreen) {
                            coil3.compose.AsyncImage(
                                model = item.gridImageUrl(vm.effectiveImageQuality != com.booru.app.data.ImageQuality.SAVER),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (item.isVideo) {
                            BooruVideoPlayer(
                                videoUrl = vm.resolveVideoUrl(item),
                                lang = lang,
                                previewUrl = item.gridImageUrl(vm.effectiveImageQuality != com.booru.app.data.ImageQuality.SAVER),
                                modifier = Modifier.fillMaxSize(),
                                isActive = restingPage == page && !showTrueFullscreen,
                                onFullscreen = { showTrueFullscreen = true },
                                allowPrefetch = !vm.isMeteredNetwork,
                                playbackHandoff = playbackHandoff
                            )
                        } else {
                            DetailZoomableImage(
                                media = item,
                                vm = vm,
                                isActive = restingPage == page,
                                resetZoomKey = if (restingPage == page) resetZoomKey else 0,
                                onZoomChanged = { zoomed ->
                                    if (pagerState.currentPage == page) {
                                        isCurrentPageZoomed = zoomed
                                    }
                                }
                            )
                        }
                    }

                    LaunchedEffect(restingPage, mediaList.size, vm.isMeteredNetwork) {
                        if (vm.isMeteredNetwork) return@LaunchedEffect
                        val nextItem = mediaList.getOrNull(restingPage + 1)
                        if (nextItem != null && nextItem.isVideo) {
                            com.booru.app.BooruVideoCache.prefetchHead(
                                context.applicationContext,
                                vm.resolveVideoUrl(nextItem)
                            )
                        }
                    }
    
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f),
                        ) {
                            Text(
                                text = pageMedia.source.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
    
                        RatingBadge(pageMedia.rating, lang)
    
                        if (pageMedia.isGif) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.95f)
                            ) {
                                Text(
                                    text = "GIF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        } else if (pageMedia.isVideo) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.95f)
                            ) {
                                Text(
                                    text = Strings.favFilterVideos(lang).uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
    
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (mediaList.size > 1) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f)
                            ) {
                                Text(
                                    text = "${pagerState.currentPage + 1} / ${mediaList.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
    
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isCurrentPageZoomed && !pageMedia.isVideo,
                        enter = fadeIn(Motion.effectsDefault()) + scaleIn(Motion.spatialFast(), initialScale = 0.8f),
                        exit = fadeOut(Motion.effectsFast()) + scaleOut(Motion.effectsFast(), targetScale = 0.8f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                    ) {
                        val pressSource1 = remember { MutableInteractionSource() }
                        Surface(
                            onClick = { showTrueFullscreen = true },
                            shape = pressMorphShape(pressSource1),
                            interactionSource = pressSource1,
                            color = Color.Black.copy(alpha = 0.55f),
                            contentColor = Color.White,
                            modifier = Modifier
                                .size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Fullscreen,
                                    contentDescription = Strings.fullscreen(lang),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
    
                Spacer(Modifier.height(14.dp))
    
                var showMoreSheet by remember { mutableStateOf(false) }
                val isFav = vm.isFavorite(currentMedia)
                val inFolder = vm.getMediaFolder(currentMedia) != null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(56.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DetailAction(
                        position = GroupPosition.Leading,
                        onClick = { if (!isDownloading) downloadCurrentMedia(currentMedia) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isDownloading) {
                            LoadingIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = Strings.loadingOriginal(lang),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = Strings.downloadBtn(lang),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(2.dp))
                    val favContainer by animateColorAsState(
                        targetValue = if (isFav) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                        animationSpec = Motion.effectsDefault(),
                        label = "favContainer"
                    )
                    DetailAction(
                        position = GroupPosition.Middle,
                        onClick = { vm.toggleFavorite(currentMedia) },
                        containerColor = favContainer,
                        contentColor = if (isFav) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.width(56.dp)
                    ) {
                        val heartScale = remember { androidx.compose.animation.core.Animatable(1f) }
                        var lastFav by remember(currentMedia.mediaKey) { mutableStateOf(isFav) }
                        LaunchedEffect(currentMedia.mediaKey) {
                            heartScale.snapTo(1f)
                        }
                        LaunchedEffect(currentMedia.mediaKey, isFav) {
                            if (isFav != lastFav) {
                                lastFav = isFav
                                try {
                                    heartScale.animateTo(if (isFav) 1.3f else 0.75f, Motion.spatialFast())
                                    heartScale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 600f))
                                } finally {
                                    withContext(kotlinx.coroutines.NonCancellable) {
                                        heartScale.snapTo(1f)
                                    }
                                }
                            }
                        }
                        Crossfade(
                            targetState = isFav,
                            animationSpec = Motion.effectsDefault(),
                            label = "favIcon",
                            modifier = Modifier.graphicsLayer {
                                scaleX = heartScale.value
                                scaleY = heartScale.value
                            }
                        ) { fav ->
                            Icon(
                                imageVector = if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = Strings.tr(lang, "Favorite", "В избранное", "お気に入り", "收藏", "즐겨찾기", "المفضلة"),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    val folderSlot by animateFloatAsState(
                        targetValue = if (isFav) 1f else 0f,
                        animationSpec = spring(dampingRatio = 1f, stiffness = 520f),
                        label = "folderSlot"
                    )
                    if (folderSlot > 0.01f) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(58.dp * folderSlot.coerceAtLeast(0f))
                                .clipToBounds()
                        ) {
                            val p = folderSlot.coerceIn(0f, 1f)
                            DetailAction(
                                position = GroupPosition.Middle,
                                onClick = { showFolderDialog = true },
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .wrapContentWidth(Alignment.Start, unbounded = true)
                                    .padding(start = 2.dp)
                                    .width(56.dp)
                                    .graphicsLayer {
                                        alpha = p
                                        scaleX = 0.5f + 0.5f * p
                                        scaleY = 0.5f + 0.5f * p
                                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                                    }
                            ) {
                                Icon(
                                    imageVector = if (inFolder) Icons.Rounded.Folder else Icons.Rounded.CreateNewFolder,
                                    contentDescription = Strings.addToFolder(lang),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(2.dp))
                    DetailAction(
                        position = GroupPosition.Trailing,
                        onClick = { showMoreSheet = true },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.width(56.dp)
                    ) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = Strings.tr(lang, "More", "Ещё", "その他", "更多", "더보기", "المزيد"), modifier = Modifier.size(22.dp))
                    }
                }

                if (showMoreSheet) {
                    val moreSheetState = rememberExpandedSheetState()
                    var closingMore by remember { mutableStateOf(false) }
                    SheetMotion {
                        ModalBottomSheet(
                            onDismissRequest = { showMoreSheet = false },
                            sheetState = moreSheetState,
                            shape = ShapeTokens.ExtraLargeTop,
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 24.dp)
                            ) {
                                ExpressiveSheetHeader(
                                    icon = Icons.Rounded.MoreHoriz,
                                    title = Strings.tr(lang, "More", "Ещё", "その他", "更多", "더보기", "المزيد"),
                                    polygon = MaterialShapes.SoftBurst,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                val allowNotInterested = vm.fullscreenState?.isFromResults == true && !vm.isFavorite(currentMedia)
                                val actions = (if (currentMedia.isVideo) listOf(2, 1, 3) else listOf(2, 0, 1, 3))
                                    .filter { it != 3 || allowNotInterested }
                                actions.forEachIndexed { index, action ->
                                    TagActionItem(
                                        icon = when (action) {
                                            0 -> Icons.Rounded.Wallpaper
                                            2 -> Icons.Rounded.Share
                                            3 -> Icons.Rounded.ThumbDownOffAlt
                                            else -> Icons.AutoMirrored.Rounded.OpenInNew
                                        },
                                        title = when (action) {
                                            0 -> Strings.setWallpaperTitle(lang)
                                            2 -> Strings.share(lang)
                                            3 -> Strings.tr(lang, "Not interested", "Не интересно", "興味なし", "不感兴趣", "관심 없음", "غير مهتم")
                                            else -> Strings.tr(lang, "Open in browser", "Открыть в браузере", "ブラウザで開く", "在浏览器中打开", "브라우저에서 열기", "فتح في المتصفح")
                                        },
                                        shape = segmentedListShape(index, actions.size),
                                        onClick = {
                                            if (!closingMore) {
                                                closingMore = true
                                                coroutineScope.launch {
                                                    try {
                                                        moreSheetState.hide()
                                                    } finally {
                                                        showMoreSheet = false
                                                    }
                                                    if (action == 3) {
                                                        val page = pagerState.currentPage
                                                        vm.markNotInterested(currentMedia)
                                                        showMessage(
                                                            Strings.tr(
                                                                lang,
                                                                "Got it, you'll see less like this",
                                                                "Понятно, такого будет меньше",
                                                                "了解、似た投稿を減らします",
                                                                "明白了，会减少类似内容",
                                                                "알겠어요, 비슷한 게시물을 줄일게요",
                                                                "حسناً، سنعرض محتوى أقل مثل هذا"
                                                            )
                                                        )
                                                        onRemoveItem(currentMedia.mediaKey)
                                                        if (mediaList.isNotEmpty()) {
                                                            val clamped = page.coerceAtMost(mediaList.lastIndex)
                                                            if (clamped != pagerState.currentPage) {
                                                                pagerState.scrollToPage(clamped)
                                                            }
                                                        }
                                                    } else if (action == 0) {
                                                        showWallpaperDialog = true
                                                    } else if (action == 2) {
                                                        val shareUrl = currentMedia.postWebUrl.ifBlank { currentMedia.url.ifBlank { currentMedia.sample } }
                                                        if (shareUrl.isNotBlank()) {
                                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                                type = "text/plain"
                                                                putExtra(Intent.EXTRA_TEXT, shareUrl)
                                                            }
                                                            try {
                                                                context.startActivity(Intent.createChooser(shareIntent, Strings.share(lang)))
                                                            } catch (_: Exception) {
                                                            }
                                                        }
                                                    } else {
                                                        val browserUrl = currentMedia.postWebUrl.ifBlank { currentMedia.url.ifBlank { currentMedia.sample } }
                                                        val parsedUri = runCatching { browserUrl.toUri() }.getOrNull()
                                                        val scheme = parsedUri?.scheme?.lowercase()
                                                        if (parsedUri != null && (scheme == "https" || scheme == "http")) {
                                                            runCatching {
                                                                context.startActivity(
                                                                    Intent(Intent.ACTION_VIEW, parsedUri)
                                                                        .addCategory(Intent.CATEGORY_BROWSABLE)
                                                                )
                                                            }.onFailure {
                                                                showMessage(Strings.noBrowserFound(lang))
                                                            }
                                                        } else {
                                                            showMessage(Strings.noBrowserFound(lang))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
    
                val isRealbooru = currentMedia.source.equals("realbooru", ignoreCase = true) || currentMedia.url.contains("realbooru.com")
                var resolvedRealbooruScore by remember(currentMedia.mediaKey) { mutableStateOf<Int?>(null) }
                LaunchedEffect(currentMedia.mediaKey) {
                    if (isRealbooru && currentMedia.score == 0 && currentMedia.id.isNotBlank()) {
                        resolvedRealbooruScore = vm.resolveRealbooruScore(currentMedia)
                    }
                }
                val displayScore = if (isRealbooru && currentMedia.score == 0) resolvedRealbooruScore else currentMedia.score
                val showScore = displayScore != null
                val showResolution = currentMedia.width > 0 && currentMedia.height > 0
    
                if (showScore || showResolution) {
                    Spacer(Modifier.height(12.dp))
                    val stats = buildList {
                        if (displayScore != null) add(Triple(Icons.Rounded.Star, displayScore.toString(), Strings.tr(lang, "Score", "Рейтинг", "スコア", "评分", "점수", "النقاط")))
                        if (showResolution) add(Triple(Icons.Rounded.AspectRatio, "${currentMedia.width}×${currentMedia.height}", Strings.tr(lang, "Resolution", "Разрешение", "解像度", "分辨率", "해상도", "الدقة")))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        stats.forEachIndexed { index, (icon, value, label) ->
                            val outer = 20.dp
                            val inner = 4.dp
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = if (index == 0) outer else inner,
                                    bottomStart = if (index == 0) outer else inner,
                                    topEnd = if (index == stats.lastIndex) outer else inner,
                                    bottomEnd = if (index == stats.lastIndex) outer else inner
                                ),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = ShapeTokens.Medium,
                                        color = if (index == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = if (index == 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(icon, null, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = value,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
    
                Spacer(Modifier.height(14.dp))
    
                val cardBg by animateColorAsState(
                    targetValue = MaterialTheme.colorScheme.surfaceContainerHigh,
                    animationSpec = Motion.effectsDefault(),
                    label = "tagsCardBg"
                )
                val chevronBg by animateColorAsState(
                    targetValue = if (isTagsExpanded)
                        MaterialTheme.colorScheme.primaryContainer
                    else
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                    animationSpec = Motion.effectsDefault(),
                    label = "chevronBg"
                )
                val chevronTint by animateColorAsState(
                    targetValue = if (isTagsExpanded)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = Motion.effectsDefault(),
                    label = "chevronTint"
                )
                val rotation by animateFloatAsState(
                    targetValue = if (isTagsExpanded) 180f else 0f,
                    animationSpec = Motion.spatialDefault(),
                    label = "tagsChevron"
                )
    
                Surface(
                    shape = ShapeTokens.LargeIncreased,
                    color = cardBg,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isTagsExpanded = !isTagsExpanded }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = ShapeTokens.Medium,
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.Sell,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = Strings.tr(lang, "Tags", "Теги", "タグ", "标签", "태그", "الوسوم"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ) {
                                    Text(
                                        text = currentMedia.tagList.size.toString(),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
    
                            Surface(
                                shape = CircleShape,
                                color = chevronBg,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = chevronTint,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .graphicsLayer { rotationZ = rotation }
                                    )
                                }
                            }
                        }
    
                        AnimatedVisibility(
                            visible = isTagsExpanded,
                            enter = expandVertically(
                                animationSpec = spring(dampingRatio = 1f, stiffness = 520f, visibilityThreshold = androidx.compose.ui.unit.IntSize(1, 1)),
                                expandFrom = Alignment.Top
                            ) + fadeIn(tween(220, delayMillis = 60)) + androidx.compose.animation.slideInVertically(
                                animationSpec = spring(dampingRatio = 1f, stiffness = 520f, visibilityThreshold = androidx.compose.ui.unit.IntOffset(1, 1)),
                                initialOffsetY = { -it / 12 }
                            ),
                            exit = shrinkVertically(
                                animationSpec = spring(dampingRatio = 1f, stiffness = 700f, visibilityThreshold = androidx.compose.ui.unit.IntSize(1, 1)),
                                shrinkTowards = Alignment.Top
                            ) + fadeOut(tween(120))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp, top = 2.dp)
                            ) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.20f),
                                    modifier = Modifier.padding(bottom = 12.dp)
                                )
                                OptInFlowDetailTags(
                                    tags = currentMedia.tagList,
                                    categoryVersion = tagCategoryVersion,
                                    blacklistedTags = vm.tagBlacklist,
                                    lang = lang,
                                    onTagClick = { tag ->
                                        vm.searchTag(tag)
                                        onDismiss()
                                        onNavigateToExplore?.invoke()
                                    },
                                    onTagLongClick = { tag ->
                                        selectedTagForAction = tag
                                    }
                                )
                            }
                        }
                    }
                }
            }
            SheetSnackbarHost(Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
        }
    }

    if (showWallpaperDialog) {
        val wallpaperSheetState = rememberExpandedSheetState()
        var closingWallpaper by remember { mutableStateOf(false) }
        fun selectWallpaper(target: Int) {
            if (closingWallpaper) return
            closingWallpaper = true
            coroutineScope.launch {
                try {
                    wallpaperSheetState.hide()
                } finally {
                    showWallpaperDialog = false
                }
            }
            applyWallpaper(target, currentMedia)
        }
        SheetMotion {
            ModalBottomSheet(
                onDismissRequest = { showWallpaperDialog = false },
                sheetState = wallpaperSheetState,
                shape = ShapeTokens.ExtraLargeTop,
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ExpressiveSheetHeader(
                        icon = Icons.Rounded.Wallpaper,
                        title = Strings.setWallpaperTitle(lang),
                        polygon = MaterialShapes.Flower,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
    
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TagActionItem(
                            icon = Icons.Rounded.Smartphone,
                            title = Strings.wallpaperHomeScreen(lang),
                            shape = segmentedListShape(0, 3),
                            onClick = { selectWallpaper(1) }
                        )
                        TagActionItem(
                            icon = Icons.Rounded.Lock,
                            title = Strings.wallpaperLockScreen(lang),
                            shape = segmentedListShape(1, 3),
                            onClick = { selectWallpaper(2) }
                        )
                        TagActionItem(
                            icon = Icons.Rounded.Wallpaper,
                            title = Strings.wallpaperBoth(lang),
                            shape = segmentedListShape(2, 3),
                            onClick = { selectWallpaper(3) }
                        )
                    }
                }
            }
        }
    }

    if (showFolderDialog) {
        val folderKeyboardSheet = rememberKeyboardSheetState()
        val folderSheetState = folderKeyboardSheet.state
        var closingFolder by remember { mutableStateOf(false) }
        val currentFolder = vm.getMediaFolder(currentMedia)
        SheetMotion {
            ModalBottomSheet(
                onDismissRequest = { showFolderDialog = false },
                sheetState = folderSheetState,
                shape = ShapeTokens.ExtraLargeTop,
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            ) {
                KeyboardSheetEffects(folderKeyboardSheet, onDismiss = { showFolderDialog = false })
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp)
                ) {
                    ExpressiveSheetHeader(
                        icon = Icons.Rounded.CreateNewFolder,
                        title = Strings.addToFolder(lang),
                        subtitle = currentFolder ?: Strings.allFavoritesFolder(lang),
                        polygon = MaterialShapes.Clover4Leaf,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )

                    val folderOptions = listOf<String?>(null) + vm.customFolders.toList()
                    val folderCounts = remember(vm.favoritesList, vm.favoriteFolders) {
                        vm.favoritesList.groupingBy { vm.getMediaFolder(it) }.eachCount()
                    }
                    fun pick(folder: String?) {
                        if (closingFolder) return
                        closingFolder = true
                        vm.setMediaFolder(currentMedia, folder)
                        coroutineScope.launch {
                            try {
                                folderKeyboardSheet.hide()
                            } finally {
                                showFolderDialog = false
                            }
                        }
                    }
                    val folderRows = folderOptions.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        folderRows.forEachIndexed { rowIndex, rowItems ->
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                rowItems.forEachIndexed { colIndex, folder ->
                                    val firstRow = rowIndex == 0
                                    val lastRow = rowIndex == folderRows.lastIndex
                                    val firstCol = colIndex == 0
                                    val lastCol = colIndex == rowItems.lastIndex
                                    FolderPickTile(
                                        title = folder ?: Strings.allFavoritesFolder(lang),
                                        count = folderCounts[folder] ?: 0,
                                        icon = if (folder == null) Icons.Rounded.FolderSpecial else Icons.Rounded.Folder,
                                        selected = currentFolder == folder,
                                        onClick = { pick(folder) },
                                        outerTopStart = firstRow && firstCol,
                                        outerTopEnd = firstRow && lastCol,
                                        outerBottomStart = lastRow && firstCol,
                                        outerBottomEnd = lastRow && lastCol,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    val newFolderNameState = androidx.compose.foundation.text.input.rememberTextFieldState()
                    val newFolderName = newFolderNameState.text.toString()
                    val reservedNames = remember(lang) { setOf("all", "все", Strings.allFavoritesFolder(lang).lowercase()) }
                    val canCreate = newFolderName.isNotBlank() &&
                        newFolderName.trim().lowercase() !in reservedNames &&
                        vm.customFolders.none { it.equals(newFolderName.trim(), ignoreCase = true) }
                    fun create() {
                        if (!canCreate) return
                        val name = newFolderName.trim()
                        vm.addCustomFolder(name)
                        pick(name)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Surface(
                            shape = ShapeTokens.ConnectedStart,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 18.dp, end = 12.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.CreateNewFolder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (newFolderNameState.text.isEmpty()) {
                                        Text(
                                            text = Strings.newFolder(lang),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    androidx.compose.foundation.text.BasicTextField(
                                        state = newFolderNameState,
                                        inputTransformation = androidx.compose.foundation.text.input.InputTransformation.maxLengthTrim(32),
                                        lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                                        onKeyboardAction = { create() },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                        val createCorner by animateDpAsState(
                            targetValue = if (canCreate) 28.dp else 8.dp,
                            animationSpec = Motion.spatialDefault(),
                            label = "createFolderCorner"
                        )
                        FilledIconButton(
                            onClick = { create() },
                            enabled = canCreate,
                            shape = RoundedCornerShape(topStart = createCorner, bottomStart = createCorner, topEnd = 28.dp, bottomEnd = 28.dp),
                            modifier = Modifier.size(56.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = Strings.create(lang), modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }

    selectedTagForAction?.let { currentActionTag ->
        val isBlacklisted = vm.tagBlacklist.any { it.equals(currentActionTag, ignoreCase = true) }
        val tagSheetState = rememberExpandedSheetState()
        var closingTagSheet by remember { mutableStateOf(false) }
        SheetMotion {
            ModalBottomSheet(
                onDismissRequest = { selectedTagForAction = null },
                sheetState = tagSheetState,
                shape = ShapeTokens.ExtraLargeTop,
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp)
                ) {
                    val headerColor by animateColorAsState(
                        targetValue = if (isBlacklisted) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                        animationSpec = Motion.effectsDefault(),
                        label = "tagHeaderColor"
                    )
                    ExpressiveSheetHeader(
                        icon = if (isBlacklisted) Icons.Rounded.Block else Icons.Rounded.Tag,
                        title = currentActionTag.replace('_', ' '),
                        polygon = MaterialShapes.Gem,
                        containerColor = headerColor,
                        contentColor = if (isBlacklisted) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isBlacklisted,
                        enter = fadeIn(Motion.effectsDefault()) + expandVertically(Motion.spatialDefault()),
                        exit = fadeOut(Motion.effectsFast()) + shrinkVertically(Motion.spatialDefault()),
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(bottom = 16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = Strings.tagBlacklistedStatus(lang),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    TagActionItem(
                        icon = Icons.Rounded.Search,
                        title = Strings.searchPostsWithTag(lang),
                        shape = segmentedListShape(0, 3),
                        onClick = {
                            if (!closingTagSheet) {
                                closingTagSheet = true
                                coroutineScope.launch {
                                    try {
                                        tagSheetState.hide()
                                    } finally {
                                        selectedTagForAction = null
                                    }
                                    vm.searchTag(currentActionTag)
                                    onDismiss()
                                    onNavigateToExplore?.invoke()
                                }
                            }
                        }
                    )
                    TagActionItem(
                        icon = Icons.Rounded.ContentCopy,
                        title = Strings.copyTag(lang),
                        shape = segmentedListShape(1, 3),
                        onClick = {
                            if (!closingTagSheet) {
                                closingTagSheet = true
                                try {
                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                    cm?.setPrimaryClip(ClipData.newPlainText("Tag", currentActionTag))
                                } catch (_: Exception) {
                                }
                                coroutineScope.launch {
                                    try {
                                        tagSheetState.hide()
                                    } finally {
                                        selectedTagForAction = null
                                    }
                                }
                            }
                        }
                    )
                    TagActionItem(
                        icon = if (isBlacklisted) Icons.Rounded.RemoveCircleOutline else Icons.Rounded.Block,
                        title = if (isBlacklisted) Strings.removeFromBlacklist(lang) else Strings.addToBlacklist(lang),
                        shape = segmentedListShape(2, 3),
                        destructive = !isBlacklisted,
                        onClick = {
                            if (isBlacklisted) {
                                vm.removeBlacklistedTag(currentActionTag)
                            } else {
                                vm.addBlacklistedTag(currentActionTag)
                            }
                        }
                    )
                }
            }
        }
    }

    if (showTrueFullscreen) {
        ImmersiveMediaViewer(
            initialIndex = pagerState.currentPage,
            mediaList = mediaList,
            vm = vm,
            onDismiss = { newIndex ->
                if (newIndex in mediaList.indices && newIndex != pagerState.currentPage) {
                    coroutineScope.launch {
                        try {
                            pagerState.scrollToPage(newIndex)
                        } finally {
                            showTrueFullscreen = false
                        }
                    }
                } else {
                    showTrueFullscreen = false
                }
            },
            onDownload = { downloadCurrentMedia(it) },
            onLoadMore = onLoadMore,
            playbackHandoff = playbackHandoff
        )
    }
}

@Composable
private fun TagActionItem(
    icon: ImageVector,
    title: String,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
    destructive: Boolean = false
) {
    val badgeColor by animateColorAsState(
        targetValue = if (destructive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        animationSpec = Motion.effectsDefault(),
        label = "tagActionBadge"
    )
    val badgeContent by animateColorAsState(
        targetValue = if (destructive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        animationSpec = Motion.effectsDefault(),
        label = "tagActionBadgeContent"
    )
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = badgeColor,
                contentColor = badgeContent,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        targetState = icon,
                        transitionSpec = { (fadeIn(Motion.effectsDefault()) + scaleIn(Motion.spatialFast(), initialScale = 0.7f)) togetherWith fadeOut(Motion.effectsFast()) },
                        label = "tagActionIcon"
                    ) { target ->
                        Icon(target, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.width(16.dp))
            AnimatedContent(
                targetState = title,
                transitionSpec = { fadeIn(Motion.effectsDefault()) togetherWith fadeOut(Motion.effectsFast()) },
                label = "tagActionTitle",
                modifier = Modifier.weight(1f)
            ) { target ->
                Text(
                    text = target,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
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
        media.gridImageUrl(vm.effectiveImageQuality != com.booru.app.data.ImageQuality.SAVER)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptInFlowDetailTags(
    tags: List<String>,
    onTagClick: (String) -> Unit,
    onTagLongClick: (String) -> Unit,
    categoryVersion: Int = 0,
    blacklistedTags: Collection<String> = emptyList(),
    lang: AppLanguage = AppLanguage.ENGLISH
) {
    if (tags.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = Strings.noTags(lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    val groups = remember(tags, categoryVersion) {
        val order = listOf(TagCategory.ARTIST, TagCategory.CHARACTER, TagCategory.COPYRIGHT, TagCategory.GENERAL, TagCategory.META)
        val byCategory = tags.map { TagClassifier.classify(it) }.groupBy { it.category }
        order.mapNotNull { cat -> byCategory[cat]?.let { cat to it } }
    }
    val blacklist = remember(blacklistedTags) {
        buildSet {
            for (tag in blacklistedTags) {
                val lower = tag.lowercase()
                add(lower)
                val colon = lower.indexOf(':')
                if (colon >= 0 && colon + 1 < lower.length) add(lower.substring(colon + 1))
            }
        }
    }
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        groups.forEach { (cat, items) ->
            val roles = cat.roles()
            val isGeneral = cat == TagCategory.GENERAL
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 2.dp)
                ) {
                    Icon(
                        imageVector = cat.icon,
                        contentDescription = null,
                        tint = roles.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = cat.localizedName(lang),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = roles.accent
                    )
                    Text(
                        text = "${items.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items.forEach { item ->
                        val raw = item.rawTag.lowercase()
                        val isBlacklisted = raw in blacklist
                        val bg = when {
                            isBlacklisted -> scheme.error.copy(alpha = 0.14f).compositeOver(scheme.surfaceContainerHighest)
                            isGeneral -> scheme.surfaceContainerHighest
                            else -> roles.accent.copy(alpha = 0.14f).compositeOver(scheme.surfaceContainerHighest)
                        }
                        val fg = when {
                            isBlacklisted -> scheme.error
                            else -> scheme.onSurface
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(CircleShape)
                                .background(bg)
                                .combinedClickable(
                                    onClick = { onTagClick(item.rawTag) },
                                    onLongClick = { onTagLongClick(item.rawTag) }
                                )
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = item.displayTag,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = fg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textDecoration = if (isBlacklisted) TextDecoration.LineThrough else null
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RatingBadge(rating: String, lang: AppLanguage) {
    val (label, bg, fg) = when (rating.lowercase()) {
        "e", "explicit" -> Triple(
            Strings.ratingExplicit(lang),
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.95f),
            MaterialTheme.colorScheme.onErrorContainer
        )
        "q", "questionable" -> Triple(
            Strings.ratingQuestionable(lang),
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.95f),
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        else -> Triple(
            Strings.ratingSafe(lang),
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f),
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Surface(
        shape = CircleShape,
        color = bg
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BooruVideoPlayer(
    videoUrl: String,
    modifier: Modifier = Modifier,
    previewUrl: String = "",
    lang: AppLanguage = AppLanguage.ENGLISH,
    isActive: Boolean = true,
    isExternalControls: Boolean = false,
    externalShowControls: Boolean = true,
    onToggleControls: (() -> Unit)? = null,
    onFullscreen: (() -> Unit)? = null,
    allowPrefetch: Boolean = true,
    onUserInteraction: (() -> Unit)? = null,
    onSeekingChanged: ((Boolean) -> Unit)? = null,
    onPausedChanged: ((Boolean) -> Unit)? = null,
    playbackHandoff: MutableMap<String, VideoPlaybackHandoff>? = null
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val activeState = rememberUpdatedState(isActive)
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val lifecycleOwnerState = rememberUpdatedState(lifecycleOwner)
    val initialHandoff = remember(videoUrl) { playbackHandoff?.get(videoUrl) }
    var playbackError by remember(videoUrl) { mutableStateOf(false) }
    var isPlaying by remember(videoUrl) { mutableStateOf(false) }
    var userPaused by remember(videoUrl) { mutableStateOf(initialHandoff?.userPaused ?: false) }
    var isMuted by remember(videoUrl) { mutableStateOf(initialHandoff?.isMuted ?: false) }
    var isReady by remember(videoUrl) { mutableStateOf(false) }
    var internalShowControls by remember(videoUrl) { mutableStateOf(true) }
    val effectiveShowControls = if (isExternalControls) externalShowControls else internalShowControls
    var currentPosMs by remember(videoUrl) { mutableLongStateOf(initialHandoff?.positionMs ?: 0L) }
    var durationMs by remember(videoUrl) { mutableLongStateOf(0L) }
    var isSeeking by remember(videoUrl) { mutableStateOf(false) }
    var seekRatio by remember(videoUrl) { mutableFloatStateOf(0f) }
    var playbackSpeed by remember(videoUrl) { mutableFloatStateOf(initialHandoff?.playbackSpeed ?: 1f) }
    var interactionTick by remember(videoUrl) { mutableIntStateOf(0) }

    val latestOnToggleControls by rememberUpdatedState(onToggleControls)
    val latestIsExternalControls by rememberUpdatedState(isExternalControls)
    val latestOnPausedChanged by rememberUpdatedState(onPausedChanged)

    fun toggleControls() {
        if (latestIsExternalControls) {
            latestOnToggleControls?.invoke()
        } else {
            internalShowControls = !internalShowControls
        }
    }
    val latestToggleControls by rememberUpdatedState(::toggleControls)

    fun saveHandoff(player: ExoPlayer?) {
        val pos = player?.currentPosition?.coerceAtLeast(0L) ?: currentPosMs
        playbackHandoff?.set(
            videoUrl,
            VideoPlaybackHandoff(
                positionMs = pos,
                isMuted = isMuted,
                playbackSpeed = playbackSpeed,
                userPaused = userPaused
            )
        )
    }

    fun noteInteraction() {
        interactionTick++
        onUserInteraction?.invoke()
    }

    fun canPlay(): Boolean = activeState.value &&
        lifecycleOwnerState.value.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)

    val playerHolder = remember(videoUrl) { java.util.concurrent.atomic.AtomicReference<ExoPlayer?>(null) }
    val playerDisposed = remember(videoUrl) { java.util.concurrent.atomic.AtomicBoolean(false) }
    val playerViewHolder = remember(videoUrl) { java.util.concurrent.atomic.AtomicReference<PlayerView?>(null) }
    var playerState by remember(videoUrl) { mutableStateOf<ExoPlayer?>(null) }
    val exoPlayer = playerState

    LaunchedEffect(isPlaying, userPaused, isReady) {
        latestOnPausedChanged?.invoke(userPaused || (isReady && !isPlaying))
    }

    LaunchedEffect(videoUrl, isActive) {
        if (!isActive) {
            val existing = playerHolder.getAndSet(null)
            playerState = null
            playerViewHolder.get()?.player = null
            playbackError = false
            if (existing != null) {
                saveHandoff(existing)
                existing.release()
                isReady = false
                isPlaying = false
            }
            return@LaunchedEffect
        }
        if (playerHolder.get() != null || playerDisposed.get()) return@LaunchedEffect
        withFrameNanos { }
        val (offlineFile, mediaSourceFactory) = withContext(Dispatchers.IO) {
            val file = com.booru.app.data.OfflineStore.fileForUrl(videoUrl)
            val factory = if (file != null) {
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(appContext)
            } else {
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(appContext)
                    .setDataSourceFactory(
                        com.booru.app.BooruVideoCache.playerDataSourceFactory(
                            appContext,
                            videoUrl,
                            allowCacheWrite = !allowPrefetch
                        )
                    )
            }
            file to factory
        }
        if (playerDisposed.get() || !activeState.value || playerHolder.get() != null) return@LaunchedEffect

        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                 3_000,
                 20_000,
                 250,
                 750
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val handoff = playbackHandoff?.remove(videoUrl)
        if (handoff != null) {
            isMuted = handoff.isMuted
            playbackSpeed = handoff.playbackSpeed
            userPaused = handoff.userPaused
        }
        val created = ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                val mediaItem = if (offlineFile != null) MediaItem.fromUri(android.net.Uri.fromFile(offlineFile)) else MediaItem.fromUri(videoUrl)
                setMediaItem(mediaItem)
                repeatMode = Player.REPEAT_MODE_ALL
                volume = if (isMuted) 0f else 1f
                setPlaybackSpeed(playbackSpeed)
                playWhenReady = canPlay() && !userPaused
                setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
                val resumeAt = handoff?.positionMs ?: 0L
                if (resumeAt > 0L) {
                    seekTo(resumeAt)
                    currentPosMs = resumeAt
                }
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY) {
                            isReady = true
                            playbackError = false
                            if (duration > 0L) durationMs = duration
                            if (canPlay() && !userPaused && !this@apply.isPlaying) {
                                play()
                            } else if (!canPlay() && this@apply.isPlaying) {
                                pause()
                            }
                        }
                    }
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (!playWhenReady && (
                            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY ||
                            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                        )) {
                            userPaused = true
                        }
                    }
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        playbackError = true
                        isPlaying = false
                    }
                    override fun onRenderedFirstFrame() {
                        isReady = true
                    }
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }
                })
            }
        if (playerDisposed.get() || !activeState.value || !playerHolder.compareAndSet(null, created)) {
            created.release()
            return@LaunchedEffect
        }
        playerState = created
        created.prepare()
    }

    DisposableEffect(playerHolder) {
        onDispose {
            playerDisposed.set(true)
            val player = playerHolder.getAndSet(null)
            playerState = null
            playerViewHolder.getAndSet(null)?.apply {
                this.player = null
                setOnClickListener(null)
            }
            if (player != null) {
                saveHandoff(player)
                player.release()
            }
        }
    }

    LaunchedEffect(videoUrl, isActive, allowPrefetch) {
        if (isActive && allowPrefetch &&
            withContext(Dispatchers.IO) { com.booru.app.data.OfflineStore.fileForUrl(videoUrl) } == null
        ) com.booru.app.BooruVideoCache.prefetchParallel(appContext, videoUrl)
    }

    LaunchedEffect(playbackSpeed, exoPlayer) {
        val active = exoPlayer?.takeIf { playerHolder.get() === it } ?: return@LaunchedEffect
        active.setPlaybackSpeed(playbackSpeed)
    }

    LaunchedEffect(exoPlayer, isPlaying, isActive) {
        if (exoPlayer == null) return@LaunchedEffect
        while (isActive && isPlaying && playerHolder.get() === exoPlayer) {
            if (!isSeeking) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration
                if (dur > 0L) durationMs = dur
            }
            delay(200)
        }
        if (isActive && !isSeeking && playerHolder.get() === exoPlayer) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        }
    }

    LaunchedEffect(internalShowControls, isPlaying, isSeeking, isExternalControls, interactionTick) {
        if (!isExternalControls && internalShowControls && isPlaying && !isSeeking) {
            delay(4000)
            internalShowControls = false
        }
    }

    val latestOnSeekingChanged by rememberUpdatedState(onSeekingChanged)
    DisposableEffect(isSeeking) {
        val seeking = isSeeking
        if (seeking) latestOnSeekingChanged?.invoke(true)
        onDispose { if (seeking) latestOnSeekingChanged?.invoke(false) }
    }

    LaunchedEffect(isActive, exoPlayer, userPaused) {
        if (!isActive) return@LaunchedEffect
        val active = exoPlayer?.takeIf { playerHolder.get() === it } ?: return@LaunchedEffect
        playbackHandoff?.remove(videoUrl)?.let { handoff ->
            isMuted = handoff.isMuted
            active.volume = if (handoff.isMuted) 0f else 1f
            playbackSpeed = handoff.playbackSpeed
            active.setPlaybackSpeed(handoff.playbackSpeed)
            userPaused = handoff.userPaused
            if (abs(handoff.positionMs - active.currentPosition) > 500L) {
                active.seekTo(handoff.positionMs)
                currentPosMs = handoff.positionMs
            }
        }
        if (!userPaused && canPlay()) {
            active.playWhenReady = true
            if (active.playbackState == Player.STATE_ENDED) {
                active.seekTo(0L)
            }
            active.play()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        if (exoPlayer == null) return@DisposableEffect onDispose { }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (playerHolder.get() !== exoPlayer) return@LifecycleEventObserver
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE,
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> exoPlayer.pause()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    if (activeState.value && !userPaused) {
                        if (exoPlayer.playbackState == Player.STATE_ENDED) {
                            exoPlayer.seekTo(0L)
                        }
                        exoPlayer.play()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (previewUrl.isNotBlank() && !isReady) {
            AsyncImage(
                model = remember(previewUrl) {
                    ImageRequest.Builder(context)
                        .data(previewUrl)
                        .crossfade(200)
                        .build()
                },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }

        if (exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    val parent = android.widget.FrameLayout(ctx)
                    (android.view.LayoutInflater.from(ctx).inflate(com.booru.app.R.layout.booru_player_view, parent, false) as PlayerView).apply {
                        playerViewHolder.set(this)
                        player = playerHolder.get()
                        useController = false
                        setOnClickListener { latestToggleControls() }
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    playerViewHolder.set(view)
                    val active = playerHolder.get()
                    if (view.player !== active) view.player = active
                },
                onRelease = { view ->
                    playerViewHolder.compareAndSet(view, null)
                    view.player = null
                    view.setOnClickListener(null)
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { latestToggleControls() }
                    )
                }
        )

        if (playbackError) {
            Surface(
                shape = ShapeTokens.ExtraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                modifier = Modifier.padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = Strings.playbackError(lang),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    FilledTonalIconButton(
                        onClick = {
                            playerHolder.get()?.let { active ->
                                playbackError = false
                                active.prepare()
                                active.playWhenReady = canPlay() && !userPaused
                            }
                        },
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = Strings.tr(lang, "Retry", "Повторить", "再試行", "重试", "다시 시도", "إعادة المحاولة"))
                    }
                }
            }
        } else if (!isReady) {
            LoadingIndicator(modifier = Modifier.size(44.dp), color = MaterialTheme.colorScheme.primary)
        }

        AnimatedVisibility(
            visible = !playbackError && isReady && (effectiveShowControls || !isPlaying),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                FilledTonalIconButton(
                    onClick = {
                        noteInteraction()
                        playerHolder.get()?.let { active ->
                            val target = (active.currentPosition - 10000L).coerceAtLeast(0L)
                            active.seekTo(target)
                            currentPosMs = target
                        }
                    },
                    modifier = Modifier
                        .size(48.dp),
                    shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.6f)
                    )
                ) {
                    Icon(
                        Icons.Rounded.Replay10,
                        contentDescription = Strings.tr(lang, "Rewind 10 seconds", "Назад на 10 секунд", "10秒戻る", "后退 10 秒", "10초 뒤로", "رجوع 10 ثوانٍ"),
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }

                FilledTonalIconButton(
                    onClick = {
                        noteInteraction()
                        playerHolder.get()?.let { active ->
                            if (active.isPlaying || active.playWhenReady) {
                                userPaused = true
                                active.pause()
                                isPlaying = false
                            } else {
                                userPaused = false
                                active.playWhenReady = true
                                if (active.playbackState == Player.STATE_ENDED) {
                                    active.seekTo(0L)
                                }
                                active.play()
                                isPlaying = true
                            }
                        }
                    },
                    modifier = Modifier
                        .size(64.dp),
                    shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) Strings.tr(lang, "Pause", "Пауза", "一時停止", "暂停", "일시정지", "إيقاف مؤقت") else Strings.tr(lang, "Play", "Воспроизвести", "再生", "播放", "재생", "تشغيل"),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(36.dp)
                    )
                }

                FilledTonalIconButton(
                    onClick = {
                        noteInteraction()
                        playerHolder.get()?.let { active ->
                            val dur = if (durationMs > 0) durationMs else Long.MAX_VALUE
                            val target = (active.currentPosition + 10000L).coerceAtMost(dur)
                            active.seekTo(target)
                            currentPosMs = target
                        }
                    },
                    modifier = Modifier
                        .size(48.dp),
                    shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.6f)
                    )
                ) {
                    Icon(
                        Icons.Rounded.Forward10,
                        contentDescription = Strings.tr(lang, "Forward 10 seconds", "Вперёд на 10 секунд", "10秒進む", "前进 10 秒", "10초 앞으로", "تقديم 10 ثوانٍ"),
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = effectiveShowControls || !isPlaying,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
                    .then(
                        if (isExternalControls) {
                            Modifier.windowInsetsPadding(
                                WindowInsets.navigationBarsIgnoringVisibility
                                    .union(WindowInsets.displayCutout)
                                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                            )
                        } else {
                            Modifier
                        }
                    )
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = if (isExternalControls) 16.dp else 8.dp
                    )
            ) {
                val sliderPosition = when {
                    isSeeking -> seekRatio
                    durationMs > 0L -> (currentPosMs.toFloat() / durationMs).coerceIn(0f, 1f)
                    else -> 0f
                }

                DisposableEffect(Unit) {
                    onDispose {
                        if (isSeeking) isSeeking = false
                    }
                }

                ExpressiveSlider(
                    value = sliderPosition,
                    onValueChange = {
                        if (!isSeeking) noteInteraction()
                        isSeeking = true
                        seekRatio = it
                    },
                    onValueChangeFinished = {
                        isSeeking = false
                        noteInteraction()
                        val active = playerHolder.get()
                        if (durationMs > 0L && active != null) {
                            val target = (seekRatio * durationMs).toLong()
                            active.seekTo(target)
                            currentPosMs = target
                        }
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val displayPos = if (isSeeking && durationMs > 0L) (seekRatio * durationMs).toLong() else currentPosMs
                    val timeText = "${formatVideoTime(displayPos)} / ${formatVideoTime(durationMs)}"

                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val speedOptions = listOf(1f, 1.25f, 1.5f, 2f, 0.5f)
                        FilledTonalIconButton(
                            onClick = {
                                noteInteraction()
                                val idx = speedOptions.indexOf(playbackSpeed)
                                val nextIdx = if (idx in 0 until speedOptions.size - 1) idx + 1 else 0
                                playbackSpeed = speedOptions[nextIdx]
                            },
                            shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .size(40.dp)
                                .semantics { contentDescription = Strings.tr(lang, "Playback speed", "Скорость воспроизведения", "再生速度", "播放速度", "재생 속도", "سرعة التشغيل") }
                        ) {
                            val text = if (playbackSpeed == 1f) "1x" else if (playbackSpeed == 2f) "2x" else "${playbackSpeed}x"
                            Text(
                                text = text,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        FilledTonalIconButton(
                            onClick = {
                                noteInteraction()
                                isMuted = !isMuted
                                playerHolder.get()?.volume = if (isMuted) 0f else 1f
                            },
                            shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isMuted) Strings.tr(lang, "Unmute", "Включить звук", "ミュート解除", "取消静音", "음소거 해제", "إلغاء الكتم") else Strings.tr(lang, "Mute", "Выключить звук", "ミュート", "静音", "음소거", "كتم"),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (onFullscreen != null) {
                            FilledTonalIconButton(
                                onClick = {
                                    saveHandoff(playerHolder.get())
                                    onFullscreen()
                                },
                                shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Fullscreen,
                                    contentDescription = Strings.fullscreen(lang),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatVideoTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

@Composable
private fun FolderPickTile(
    title: String,
    count: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    outerTopStart: Boolean,
    outerTopEnd: Boolean,
    outerBottomStart: Boolean,
    outerBottomEnd: Boolean,
    modifier: Modifier = Modifier
) {
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = Motion.effectsDefault(),
        label = "folderTileColor"
    )
    val badge by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        animationSpec = Motion.effectsDefault(),
        label = "folderTileBadge"
    )
    val badgeContent by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = Motion.effectsDefault(),
        label = "folderTileBadgeContent"
    )
    @Composable
    fun corner(outer: Boolean, label: String): androidx.compose.ui.unit.Dp {
        val value by animateDpAsState(
            targetValue = if (selected) 32.dp else if (outer) 24.dp else 6.dp,
            animationSpec = Motion.spatialDefault(),
            label = label
        )
        return value
    }
    val shape = RoundedCornerShape(
        topStart = corner(outerTopStart, "tileTS"),
        topEnd = corner(outerTopEnd, "tileTE"),
        bottomStart = corner(outerBottomStart, "tileBS"),
        bottomEnd = corner(outerBottomEnd, "tileBE")
    )
    Surface(
        onClick = onClick,
        shape = shape,
        color = container,
        modifier = modifier.height(64.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 14.dp)
        ) {
            Surface(shape = CircleShape, color = badge, contentColor = badgeContent, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (selected) Icons.Rounded.Check else icon, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DetailAction(
    position: GroupPosition,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val outer by animateDpAsState(if (pressed) 16.dp else 28.dp, Motion.spatialFast(), label = "detailOuter")
    val inner by animateDpAsState(if (pressed) 4.dp else 8.dp, Motion.spatialFast(), label = "detailInner")
    val shape = when (position) {
        GroupPosition.Leading -> RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
        GroupPosition.Trailing -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
        GroupPosition.Middle -> RoundedCornerShape(inner)
    }
    Surface(
        onClick = onClick,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        interactionSource = interactionSource,
        modifier = modifier.fillMaxHeight()
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp),
            content = content
        )
    }
}

@Composable
internal fun rememberViewerList(source: List<RemoteMedia>): androidx.compose.runtime.snapshots.SnapshotStateList<RemoteMedia> {
    val list = remember { mutableStateListOf<RemoteMedia>().apply { addAll(source.distinctBy { it.mediaKey }) } }
    LaunchedEffect(source) {
        val known = list.mapTo(HashSet()) { it.mediaKey }
        val sameFeed = source.any { it.mediaKey in known }
        if (sameFeed) {
            val added = source.filter { known.add(it.mediaKey) }
            if (added.isNotEmpty()) list.addAll(added)
        }
    }
    return list
}

@Composable
internal fun rememberRestingPage(state: androidx.compose.foundation.pager.PagerState): Int {
    var resting by remember(state) { mutableIntStateOf(state.currentPage) }
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow {
            if (!state.isScrollInProgress && abs(state.currentPageOffsetFraction) < 0.001f) state.currentPage else null
        }.collect { page -> if (page != null) resting = page }
    }
    return resting
}

@Composable
internal fun rememberPageReady(state: androidx.compose.foundation.pager.PagerState, page: Int): Boolean {
    var ready by remember(state, page) {
        mutableStateOf(androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { !state.isScrollInProgress })
    }
    if (!ready) {
        LaunchedEffect(state, page) {
            androidx.compose.runtime.snapshotFlow {
                !state.isScrollInProgress || abs(state.currentPage + state.currentPageOffsetFraction - page) < 1f
            }.first { it }
            ready = true
        }
    }
    return ready
}

@Composable
internal fun Modifier.viewerSwipe(state: androidx.compose.foundation.pager.PagerState, enabled: Boolean): Modifier {
    val scope = rememberCoroutineScope()
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val flingThreshold = with(androidx.compose.ui.platform.LocalDensity.current) { 400.dp.toPx() }
    val view = androidx.compose.ui.platform.LocalView.current
    val frameNanos = remember(view) { (1_000_000_000f / (view.display?.refreshRate?.takeIf { it > 0f } ?: 60f)).toLong() }
    val latestEnabled by rememberUpdatedState(enabled)
    return pointerInput(state, rtl, flingThreshold, frameNanos) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!latestEnabled) return@awaitEachGesture
            var overSlop = 0f
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                if (latestEnabled) {
                    change.consume()
                    overSlop = over
                }
            } ?: return@awaitEachGesture
            if (!latestEnabled) return@awaitEachGesture
            val direction = if (rtl) 1f else -1f
            val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            tracker.addPosition(start.uptimeMillis, start.position)
            val deltas = kotlinx.coroutines.channels.Channel<Float>(kotlinx.coroutines.channels.Channel.UNLIMITED)
            val release = kotlinx.coroutines.CompletableDeferred<Float>()
            val startPage = state.currentPage
            scope.launch(Dispatchers.Main.immediate) {
                state.scroll(androidx.compose.foundation.MutatePriority.UserInput) {
                    for (delta in deltas) scrollBy(delta)
                    val velocity = release.await()
                    val position = state.currentPage + state.currentPageOffsetFraction
                    val target = when {
                        velocity > flingThreshold -> kotlin.math.floor(position).toInt() + 1
                        velocity < -flingThreshold -> kotlin.math.ceil(position).toInt() - 1
                        position - startPage > 0.2f -> startPage + 1
                        position - startPage < -0.2f -> startPage - 1
                        else -> startPage
                    }.coerceIn(startPage - 1, startPage + 1).coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
                    val pageExtent = (state.layoutInfo.pageSize + state.layoutInfo.pageSpacing).toFloat()
                    val distance = (target - position) * pageExtent
                    if (abs(distance) < 0.5f) {
                        scrollBy(distance)
                        return@scroll
                    }
                    var travelled = 0f
                    androidx.compose.animation.core.AnimationState(
                        initialValue = 0f,
                        initialVelocity = velocity,
                        lastFrameTimeNanos = System.nanoTime() - frameNanos
                    ).animateTo(
                        targetValue = distance,
                        animationSpec = spring(
                            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium,
                            visibilityThreshold = 1f
                        ),
                        sequentialAnimation = true
                    ) {
                        val next = if (distance > 0f) value.coerceAtMost(distance) else value.coerceAtLeast(distance)
                        this@scroll.scrollBy(next - travelled)
                        travelled = next
                        if (next == distance) cancelAnimation()
                    }
                    if (travelled != distance) scrollBy(distance - travelled)
                }
            }
            var finalVelocity = 0f
            try {
                if (overSlop != 0f) deltas.trySend(direction * overSlop)
                val completed = horizontalDrag(start.id) { change ->
                    if (!latestEnabled) return@horizontalDrag
                    tracker.addPosition(change.uptimeMillis, change.position)
                    val dx = change.position.x - change.previousPosition.x
                    if (dx != 0f) deltas.trySend(direction * dx)
                    change.consume()
                }
                finalVelocity = if (completed && latestEnabled) direction * tracker.calculateVelocity().x else 0f
            } finally {
                release.complete(finalVelocity)
                deltas.close()
            }
        }
    }
}
