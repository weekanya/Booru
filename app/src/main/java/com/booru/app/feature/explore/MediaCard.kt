@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.feature.explore

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.then
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import com.booru.app.core.booru.BooruRepository
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.model.ContentType
import com.booru.app.core.model.CustomBooruSource
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.model.SortOrder
import com.booru.app.core.preferences.ImageQuality
import com.booru.app.core.tags.TagCategory
import com.booru.app.core.tags.TagClassifier
import com.booru.app.core.ui.components.GridThumbnail
import com.booru.app.core.ui.components.GroupPosition
import com.booru.app.core.ui.components.HeartBurstOverlay
import com.booru.app.core.ui.components.LocalAppLanguage
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.adaptiveColumns
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.feature.shell.GalleryViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaCard(
    media: RemoteMedia,
    aspectRatio: Float,
    isFavorite: Boolean,
    quality: ImageQuality,
    onFavoriteClick: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    scoreOverride: Int = media.score
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showHeartBurst by remember { mutableStateOf(false) }
    var burstLiked by remember { mutableStateOf(true) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val animatedScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = Motion.spatialFast(),
        label = "mediaCardScale"
    )

    var useFallback by remember(media.mediaKey, quality) { mutableStateOf(false) }
    var isError by remember(media.mediaKey, quality) { mutableStateOf(false) }
    var retryKey by remember(media.mediaKey, quality) { mutableIntStateOf(0) }
    val isVideo = remember(media.mediaKey) { media.isVideo }
    val isGif = remember(media.mediaKey) { media.isGif }

    val useTiledThumbnail = !isVideo && !isGif && media.width > 0 &&
        media.height.toFloat() / media.width >= 3f && quality != ImageQuality.SAVER && !useFallback

    val imageModel = remember(media.mediaKey, useFallback, quality, retryKey) {
        val targetUrl = if (useFallback) {
            media.preview.ifBlank { media.gridImageUrl(false) }
        } else {
            media.gridImageUrl(quality != ImageQuality.SAVER)
        }
        ImageRequest.Builder(context)
            .data(targetUrl)
            .crossfade(180)
            .allowHardware(true)
            .apply { if (retryKey > 0) memoryCacheKeyExtra("retry", retryKey.toString()) }
            .build()
    }
    val description = remember(media.mediaKey) {
        "${media.source}: ${media.tagList.take(4).joinToString(", ")}"
    }

    Card(
        shape = ShapeTokens.LargeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = animatedScale
                scaleY = animatedScale
            }
            .clip(ShapeTokens.LargeIncreased)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClickLabel = null,
                onClick = {
                    if (isError) {
                        useFallback = false
                        isError = false
                        retryKey++
                    } else {
                        onClick()
                    }
                },
                onDoubleClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    burstLiked = !isFavorite
                    onFavoriteClick()
                    showHeartBurst = true
                }
            )
            .semantics { contentDescription = description }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
        ) {
            GridThumbnail(
                model = imageModel,
                tiled = useTiledThumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Error -> {
                            if (!useFallback && media.preview.isNotBlank() && media.preview != imageModel.data) {
                                useFallback = true
                            } else {
                                isError = true
                            }
                        }
                        is AsyncImagePainter.State.Loading -> isError = false
                        is AsyncImagePainter.State.Success -> isError = false
                        else -> Unit
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            if (isError) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Rounded.BrokenImage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                        )
                    )
            )

            if (isVideo || isGif) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.6f),
                    contentColor = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    if (isVideo) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Rounded.Gif,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                .size(24.dp)
                        )
                    }
                }
            }

            val favScale = remember { Animatable(1f) }
            var lastFavorite by remember(media.mediaKey) { mutableStateOf(isFavorite) }
            LaunchedEffect(isFavorite) {
                if (isFavorite != lastFavorite) {
                    lastFavorite = isFavorite
                    if (isFavorite) {
                        favScale.snapTo(0.7f)
                        favScale.animateTo(1f, Motion.spatialFast())
                    } else if (favScale.value != 1f) {
                        favScale.animateTo(1f, Motion.spatialFast())
                    }
                }
            }
            val favContainer by animateColorAsState(
                if (isFavorite) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                Motion.effectsDefault(),
                label = "favContainer"
            )
            val lang = LocalAppLanguage.current
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onFavoriteClick()
                },
                shape = CircleShape,
                color = favContainer,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(36.dp)
                    .graphicsLayer {
                        scaleX = favScale.value
                        scaleY = favScale.value
                    }
                    .semantics {
                        stateDescription = if (isFavorite) {
                            Strings.tr(lang, "Favorite", "В избранном", "お気に入り", "已收藏", "즐겨찾기", "مفضلة")
                        } else ""
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = null,
                        tint = if (isFavorite) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (scoreOverride > 0) {
                    Row(
                        modifier = Modifier.padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Star,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = formatCompactCount(scoreOverride),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
                    ) {
                        Text(
                            text = media.source,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            HeartBurstOverlay(
                visible = showHeartBurst,
                liked = burstLiked,
                onAnimationEnd = { showHeartBurst = false }
            )
        }
    }
}

@Composable
internal fun SkeletonGrid(columnsSetting: Int) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val pulse = transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = Motion.StandardEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeletonPulse"
    )
    val cells = when (columnsSetting) {
        in 1..3 -> StaggeredGridCells.Fixed(adaptiveColumns(columnsSetting))
        else -> StaggeredGridCells.Adaptive(minSize = 175.dp)
    }
    val ratios = remember { listOf(0.75f, 1f, 0.66f, 0.8f, 1.2f, 0.7f, 0.9f, 0.62f, 1f, 0.78f, 0.7f, 1.1f) }
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    val lang = LocalAppLanguage.current
    val loadingLabel = Strings.tr(lang, "Loading", "Загрузка", "読み込み中", "加载中", "로딩 중", "جارٍ التحميل")
    LazyVerticalStaggeredGrid(
        columns = cells,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 86.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalItemSpacing = 8.dp,
        userScrollEnabled = false,
        modifier = Modifier
            .fillMaxSize()
            .semantics { contentDescription = loadingLabel }
    ) {
        items(ratios.size) { index ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratios[index])
                    .graphicsLayer { alpha = pulse.value }
                    .clip(ShapeTokens.LargeIncreased)
                    .background(color)
            )
        }
    }
}

@Composable
internal fun FeedFooter(
    loadingMore: Boolean,
    loadMoreError: Boolean,
    reachedEnd: Boolean,
    lang: AppLanguage,
    onRetry: () -> Unit
) {
    AnimatedContent(
        targetState = when {
            loadMoreError -> 2
            loadingMore -> 1
            reachedEnd -> 3
            else -> 0
        },
        transitionSpec = { fadeIn(Motion.effectsDefault()) togetherWith fadeOut(Motion.effectsFast()) },
        contentAlignment = Alignment.Center,
        label = "feedFooter",
        modifier = Modifier.fillMaxWidth()
    ) { state ->
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            when (state) {
                1 -> LoadingIndicator(modifier = Modifier.size(36.dp))
                2 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = Strings.loadMoreFailed(lang),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(onClick = onRetry, shape = CircleShape) {
                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(Strings.retryBtn(lang))
                    }
                }
                3 -> Text(
                    text = Strings.endOfResults(lang),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> Spacer(Modifier.height(1.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmptyResultActions(vm: GalleryViewModel, lang: AppLanguage) {
    val query = vm.query.trim()
    val plainTokens = remember(query) {
        query.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
    }
    val canJoin = plainTokens.size in 2..4 && plainTokens.none { it.contains(':') || it.startsWith("-") || it.startsWith("~") || it.contains('*') }
    val hasFilters = (vm.ratingFilterApplies && (vm.safeMode || vm.excludeSafe)) || vm.noAi || vm.noFurry || vm.minScore > 0 || vm.selectedContentTypes.isNotEmpty()
    val canWiden = vm.source != BooruRepository.SOURCE_ALL && query.isNotEmpty()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.widthIn(max = 360.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(ButtonDefaults.MediumContainerHeight)
        ) {
            Button(
                onClick = { vm.refresh(isPull = false) },
                shapes = emptyActionShapes(if (hasFilters) GroupPosition.Leading else null),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
                Text(Strings.refreshBtn(lang), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (hasFilters) {
                FilledTonalButton(
                    onClick = {
                        vm.applyAllFilters(
                            contentTypes = emptySet(),
                            sortOrder = vm.sortOrder,
                            safeMode = if (vm.ratingFilterApplies) false else vm.safeMode,
                            excludeSafe = if (vm.ratingFilterApplies) false else vm.excludeSafe,
                            noAi = false,
                            noFurry = false,
                            minScore = 0
                        )
                    },
                    shapes = emptyActionShapes(GroupPosition.Trailing),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Icon(Icons.Rounded.FilterAltOff, null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                    Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
                    Text(Strings.resetFilters(lang), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (canJoin || canWiden) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (canJoin) {
                    val joined = plainTokens.joinToString("_")
                    SuggestionChip(
                        onClick = { vm.search(vm.source, joined, vm.safeMode) },
                        label = { Text(Strings.searchAsOneTag(lang).format(joined), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        icon = { Icon(Icons.Rounded.JoinInner, null, modifier = Modifier.size(SuggestionChipDefaults.IconSize)) },
                        shape = CircleShape
                    )
                }
                if (canWiden) {
                    SuggestionChip(
                        onClick = { vm.selectSource(BooruRepository.SOURCE_ALL) },
                        label = { Text(Strings.searchInAllSources(lang)) },
                        icon = { Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(SuggestionChipDefaults.IconSize)) },
                        shape = CircleShape
                    )
                }
            }
        }
    }
}

@Composable
private fun emptyActionShapes(position: GroupPosition?): ButtonShapes = when (position) {
    GroupPosition.Leading -> ButtonDefaults.shapes(
        shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 8.dp, bottomEnd = 8.dp),
        pressedShape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp, topEnd = 4.dp, bottomEnd = 4.dp)
    )
    GroupPosition.Trailing -> ButtonDefaults.shapes(
        shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp),
        pressedShape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp)
    )
    else -> ButtonDefaults.shapes()
}

@Composable
internal fun SleekTopProgressIndicator(
    isRefreshing: Boolean,
    pullFraction: () -> Float,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val currentPullFraction by rememberUpdatedState(pullFraction)
    val pull = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { currentPullFraction().coerceIn(0f, 1f) }.collectLatest { target ->
            if (target == 0f) {
                if (pull.value != 0f) pull.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
            } else {
                pull.snapTo(target)
            }
        }
    }
    val refresh = remember { Animatable(0f) }
    LaunchedEffect(isRefreshing) {
        refresh.animateTo(
            targetValue = if (isRefreshing) 1f else 0f,
            animationSpec = tween(if (isRefreshing) 220 else 360, easing = FastOutSlowInEasing)
        )
    }
    val showSweep by remember { derivedStateOf { refresh.value > 0f } }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 3.dp)
            .height(2.dp)
            .graphicsLayer {}
    ) {
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    val p = pull.value
                    val alpha = (1f - refresh.value) * (0.25f + 0.75f * p)
                    if (p <= 0f || alpha <= 0f) return@drawBehind
                    val activeWidth = (size.width * LinearOutSlowInEasing.transform(p)).coerceAtLeast(size.height)
                    drawRoundRect(
                        color = primary.copy(alpha = alpha),
                        topLeft = Offset((size.width - activeWidth) / 2f, 0f),
                        size = Size(activeWidth, size.height),
                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                    )
                }
        )
        if (showSweep) {
            RefreshSweep(
                color = primary,
                alpha = { refresh.value },
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@Composable
internal fun RefreshSweep(
    color: Color,
    alpha: () -> Float,
    modifier: Modifier = Modifier
) {
    val easing = remember { CubicBezierEasing(0.65f, 0f, 0.35f, 1f) }
    val phase = rememberInfiniteTransition(label = "refreshSweep").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepPhase"
    )
    Box(
        modifier.drawBehind {
            val a = alpha()
            if (a <= 0f) return@drawBehind
            val width = size.width
            val height = size.height
            val cornerRadius = CornerRadius(height / 2f, height / 2f)
            drawRoundRect(color = color.copy(alpha = 0.12f * a), cornerRadius = cornerRadius)
            val t = phase.value
            val segment = 0.18f + 0.22f * kotlin.math.sin(t * Math.PI.toFloat())
            val start = easing.transform(t) * (1f + segment) - segment
            val left = (start * width).coerceIn(0f, width)
            val right = ((start + segment) * width).coerceIn(0f, width)
            if (right - left > 0.5f) {
                drawRoundRect(
                    color = color.copy(alpha = a),
                    topLeft = Offset(left, 0f),
                    size = Size(right - left, height),
                    cornerRadius = cornerRadius
                )
            }
        }
    )
}
