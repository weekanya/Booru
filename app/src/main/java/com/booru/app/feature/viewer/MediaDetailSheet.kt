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
import com.booru.app.core.cache.BooruVideoCache
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.preferences.ImageQuality
import com.booru.app.core.tags.TagCategory
import com.booru.app.core.tags.TagCategoryCache
import com.booru.app.core.tags.TagClassifier
import com.booru.app.core.ui.components.ExpressiveSheetHeader
import com.booru.app.core.ui.components.GroupPosition
import com.booru.app.core.ui.components.KeyboardSheetEffects
import com.booru.app.core.ui.components.LocalShowMessage
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.SheetMotion
import com.booru.app.core.ui.components.SheetSnackbarHost
import com.booru.app.core.ui.components.pressMorphShape
import com.booru.app.core.ui.components.rememberKeyboardSheetState
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.core.ui.theme.rememberExpandedSheetState
import com.booru.app.core.ui.theme.roles
import com.booru.app.core.ui.theme.segmentedListShape
import com.booru.app.feature.shell.GalleryViewModel
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var tagCategoryVersion by remember { mutableIntStateOf(com.booru.app.core.tags.TagCategoryCache.version) }
    LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow { com.booru.app.core.tags.TagCategoryCache.version to pagerState.isScrollInProgress }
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
                                model = item.gridImageUrl(vm.effectiveImageQuality != com.booru.app.core.preferences.ImageQuality.SAVER),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (item.isVideo) {
                            BooruVideoPlayer(
                                videoUrl = vm.resolveVideoUrl(item),
                                lang = lang,
                                previewUrl = item.gridImageUrl(vm.effectiveImageQuality != com.booru.app.core.preferences.ImageQuality.SAVER),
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
                            com.booru.app.core.cache.BooruVideoCache.prefetchHead(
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
