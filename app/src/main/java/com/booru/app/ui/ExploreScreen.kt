@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import com.booru.app.data.TagCategory
import com.booru.app.data.TagClassifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.text.TextRange
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.crossfade
import coil3.request.allowHardware
import coil3.compose.AsyncImagePainter
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import com.booru.app.BooruRepository
import com.booru.app.ContentType
import kotlinx.coroutines.launch
import androidx.compose.foundation.border
import com.booru.app.GalleryViewModel
import com.booru.app.RemoteMedia
import com.booru.app.SortOrder
import com.booru.app.data.AppLanguage
import com.booru.app.data.CustomBooruSource
import com.booru.app.data.ImageQuality
import com.booru.app.data.Strings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    vm: GalleryViewModel,
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
    onNavigateToSettings: () -> Unit = {}
) {
    val lang = vm.language
    var searchExpanded by remember { mutableStateOf(false) }
    val localQueryState = rememberTextFieldState(vm.query)
    var showSourceSheet by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(vm.query) {
        if (localQueryState.text.toString() != vm.query) {
            localQueryState.setTextAndPlaceCursorAtEnd(vm.query)
        }
    }

    LaunchedEffect(localQueryState) {
        var previousText = localQueryState.text.toString()
        var previousSelection = localQueryState.selection
        snapshotFlow { localQueryState.text.toString() to localQueryState.selection }
            .collect { (text, selection) ->
                if (searchExpanded && (text != previousText || selection != previousSelection)) {
                    val range = tokenRangeAt(text, selection.start)
                    val token = text.substring(range.first, range.last)
                    val core = token.trimStart('-', '~', '+')
                    if (core.length >= 2 && !core.contains(':')) {
                        vm.fetchTagSuggestions(core)
                    } else {
                        vm.clearTagSuggestions()
                    }
                }
                previousText = text
                previousSelection = selection
            }
    }

    val focusRequester = remember { FocusRequester() }

    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val searchFocusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {
            }
        } else {
            searchFocusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    LaunchedEffect(isActive) {
        if (!isActive) {
            if (searchExpanded) {
                searchExpanded = false
                localQueryState.setTextAndPlaceCursorAtEnd(vm.query)
                vm.clearTagSuggestions()
            }
            searchFocusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    BackHandler(enabled = searchExpanded || vm.query.isNotBlank()) {
        if (searchExpanded) {
            searchExpanded = false
            localQueryState.setTextAndPlaceCursorAtEnd(vm.query)
            vm.clearTagSuggestions()
        } else if (vm.query.isNotBlank()) {
            localQueryState.clearText()
            vm.search(vm.source, "", vm.safeMode)
        }
    }

    val gridState = rememberLazyStaggeredGridState()
    var handledScrollTrigger by rememberSaveable { mutableLongStateOf(vm.scrollToTopTrigger) }
    var handledResultsEpoch by rememberSaveable { mutableIntStateOf(vm.resultsEpoch) }

    LaunchedEffect(vm.scrollToTopTrigger) {
        if (vm.scrollToTopTrigger == handledScrollTrigger) return@LaunchedEffect
        handledScrollTrigger = vm.scrollToTopTrigger
        if (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0) {
            if (gridState.firstVisibleItemIndex > 30) gridState.scrollToItem(12)
            gridState.animateScrollToItem(0)
        } else if (!vm.isRefreshing && !vm.loading) {
            vm.refresh(isPull = false)
        }
    }

    LaunchedEffect(vm.resultsEpoch) {
        if (vm.resultsEpoch == handledResultsEpoch) return@LaunchedEffect
        handledResultsEpoch = vm.resultsEpoch
        gridState.scrollToItem(0)
    }

    val shouldLoadMore by remember(gridState, vm) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val visible = info.visibleItemsInfo
            val lastVisible = visible.lastOrNull()?.index ?: 0
            val total = info.totalItemsCount
            var maxLane = 0
            for (item in visible) if (item.lane > maxLane) maxLane = item.lane
            val lanes = maxLane + 1
            val notEnoughItemsToScroll = visible.size == total
            vm.results.isNotEmpty() && visible.isNotEmpty() && total > 0 &&
                (lastVisible >= total - maxOf(12, lanes * 6) || notEnoughItemsToScroll) &&
                !vm.loading && !vm.isRefreshing && !vm.loadingMore && !vm.loadMoreError && vm.hasMore
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) vm.loadMore()
    }

    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    LaunchedEffect(gridState, vm.effectiveImageQuality, vm.resultsEpoch) {
        val preferLarge = vm.effectiveImageQuality != ImageQuality.SAVER
        val prefetched = HashSet<String>()
        snapshotFlow { (gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) to vm.results.size }
            .distinctUntilChanged()
            .collect { (last, _) ->
                if (last < 0) return@collect
                val items = vm.results
                val upcoming = items.subList(
                    (last + 1).coerceAtMost(items.size),
                    (last + 1 + PREFETCH_AHEAD).coerceAtMost(items.size)
                )
                val loader = appContext.imageLoader
                for (media in upcoming) {
                    val url = media.gridImageUrl(preferLarge)
                    if (url.isBlank() || !prefetched.add(url)) continue
                    loader.enqueue(
                        ImageRequest.Builder(appContext)
                            .data(url)
                            .size(PREFETCH_DECODE_PX)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .build()
                    )
                }
                if (prefetched.size > 600) prefetched.clear()
            }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 64.dp)
        ) {

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ConnectedBarButton(
                    position = GroupPosition.Leading,
                    onClick = { showSourceSheet = true },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                ) {
                    AnimatedContent(
                        targetState = vm.source,
                        transitionSpec = {
                            (fadeIn(Motion.effectsDefault()) + scaleIn(Motion.spatialFast(), initialScale = 0.92f))
                                .togetherWith(fadeOut(Motion.effectsFast()))
                        },
                        modifier = Modifier.weight(1f),
                        label = "sourceButtonLabel"
                    ) { src ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = sourceIcon(src),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = vm.getSourceDisplayName(src),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }

                val activeFilterCount = (if (vm.ratingFilterApplies && (vm.safeMode || vm.excludeSafe)) 1 else 0) +
                        (if (vm.noAi) 1 else 0) +
                        (if (vm.noFurry) 1 else 0) +
                        (if (vm.sortOrder != SortOrder.NEWEST) 1 else 0) +
                        (if (vm.minScore > 0) 1 else 0) +
                        (if (vm.selectedContentTypes.isNotEmpty()) 1 else 0)

                val filterBtnContainer by animateColorAsState(
                    targetValue = if (activeFilterCount > 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    animationSpec = Motion.effectsDefault(),
                    label = "filterBtnContainer"
                )
                val filterBtnContent by animateColorAsState(
                    targetValue = if (activeFilterCount > 0) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    animationSpec = Motion.effectsDefault(),
                    label = "filterBtnContent"
                )
                ConnectedBarButton(
                    position = GroupPosition.Trailing,
                    onClick = { showFilterSheet = true },
                    containerColor = filterBtnContainer,
                    contentColor = filterBtnContent
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = Strings.filtersButton(lang),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    AnimatedVisibility(
                        visible = activeFilterCount > 0,
                        enter = fadeIn(Motion.effectsDefault()) + expandHorizontally(Motion.spatialDefault()) + scaleIn(Motion.spatialFast(), initialScale = 0.4f),
                        exit = fadeOut(Motion.effectsFast()) + shrinkHorizontally(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)) + scaleOut(Motion.effectsFast(), targetScale = 0.4f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AnimatedContent(
                                    targetState = activeFilterCount,
                                    transitionSpec = {
                                        val up = targetState > initialState
                                        (slideInVertically(Motion.spatialFast()) { if (up) it else -it } + fadeIn(Motion.effectsDefault()))
                                            .togetherWith(slideOutVertically(Motion.effectsFast()) { if (up) -it else it } + fadeOut(Motion.effectsFast()))
                                    },
                                    label = "filterCount"
                                ) { count ->
                                    Text(
                                        text = "${count.coerceAtLeast(1)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = if (vm.query.isBlank()) Strings.allPosts(lang) else "«${vm.query}»",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (vm.query.isNotBlank() && vm.results.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            val countText = if (vm.activeTagCount > 0) {
                                "${vm.activeTagCount}"
                            } else if (vm.hasMore) {
                                "${vm.results.size}+"
                            } else {
                                "${vm.results.size}"
                            }
                            Text(
                                text = countText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

            }

            vm.error?.let { rawErr ->
                val displayMessage = remember(rawErr, vm.source, vm.customSources, vm.isAuthError, vm.authErrorSource, vm.authErrorCode, vm.isNetworkError, vm.isTimeoutError, vm.isBlockedError, vm.isUnreachableError, lang) {
                    val srcName = vm.authErrorSource?.let { vm.getSourceDisplayName(it) } ?: vm.getSourceDisplayName(vm.source)
                    when {
                        vm.isBlockedError -> Strings.sourceBlockedDesc(srcName, lang)
                        vm.isUnreachableError && vm.authErrorSource == null && vm.source == BooruRepository.SOURCE_ALL -> Strings.sourcesUnreachableDesc(lang)
                        vm.isUnreachableError -> Strings.sourceUnreachableDesc(srcName, lang)
                        vm.isTimeoutError -> Strings.timeoutErrorDesc(srcName, lang)
                        vm.isNetworkError -> Strings.offlineDesc(lang)
                        vm.isAuthError -> {
                            Strings.authErrorDesc(srcName, vm.authErrorCode, lang)
                        }
                        vm.authErrorCode == 429 -> {
                            Strings.rateLimitErrorDesc(srcName, null, lang)
                        }
                        vm.authErrorCode != null -> {
                            Strings.httpErrorDesc(srcName, vm.authErrorCode ?: 0, lang)
                        }
                        rawErr.contains("timeout", ignoreCase = true) || rawErr.contains("timed out", ignoreCase = true) -> {
                            Strings.timeoutErrorDesc(srcName, lang)
                        }
                        rawErr.contains("Insecure HTTP", ignoreCase = true) -> {
                            Strings.insecureHttpWarning(srcName, lang)
                        }
                        rawErr.isBlank() || rawErr == "Failed to load data" || rawErr == "Load failed" -> {
                            Strings.failedToLoad(lang)
                        }
                        else -> rawErr
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (vm.isAuthError)
                            MaterialTheme.colorScheme.tertiaryContainer
                        else
                            MaterialTheme.colorScheme.errorContainer
                    ),
                    shape = ShapeTokens.LargeIncreased,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = when {
                                    vm.isAuthError -> Icons.Rounded.Key
                                    vm.isNetworkError -> Icons.Rounded.WifiOff
                                    vm.isBlockedError -> Icons.Rounded.Block
                                    vm.isUnreachableError -> Icons.Rounded.CloudOff
                                    else -> Icons.Rounded.Warning
                                },
                                contentDescription = null,
                                tint = if (vm.isAuthError)
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                else
                                    MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = when {
                                    vm.isAuthError -> Strings.authErrorTitle(lang)
                                    vm.isNetworkError -> Strings.offlineTitle(lang)
                                    vm.isBlockedError -> Strings.tr(lang, "Access blocked", "Доступ заблокирован", "アクセスがブロックされました", "访问被阻止", "접근이 차단됨", "تم حظر الوصول")
                                    vm.isUnreachableError -> Strings.tr(lang, "Source unavailable", "Источник недоступен", "ソースに接続できません", "来源不可用", "소스를 사용할 수 없음", "المصدر غير متاح")
                                    else -> Strings.genericErrorTitle(lang)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (vm.isAuthError)
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                else
                                    MaterialTheme.colorScheme.onErrorContainer
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = displayMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (vm.isAuthError)
                                MaterialTheme.colorScheme.onTertiaryContainer
                            else
                                MaterialTheme.colorScheme.onErrorContainer
                        )

                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (vm.isAuthError) {
                                Button(
                                    onClick = onNavigateToSettings,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.tertiary
                                    )
                                ) {
                                    Text(Strings.enterApiKeyBtn(lang))
                                }
                                Spacer(Modifier.width(8.dp))
                            } else {
                                if (vm.isNetworkError && com.booru.app.data.OfflineStore.posts.isNotEmpty()) {
                                    Button(
                                        onClick = { vm.openOfflinePosts() },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        )
                                    ) {
                                        Icon(Icons.Rounded.DownloadForOffline, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(offlineTitle(lang))
                                    }
                                    Spacer(Modifier.width(8.dp))
                                }
                                TextButton(onClick = { vm.search(vm.source, vm.query, vm.safeMode) }) {
                                    Text(Strings.retryBtn(lang), color = MaterialTheme.colorScheme.onErrorContainer)
                                }
                                Spacer(Modifier.width(8.dp))
                            }

                            TextButton(onClick = { vm.clearError() }) {
                                Text(
                                    Strings.closeBtn(lang),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (vm.isAuthError)
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    else
                                        MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            val pullRefreshState = rememberPullToRefreshState()
            val pullOffset = remember { Animatable(0f) }
            LaunchedEffect(pullRefreshState) {
                snapshotFlow {
                    if (vm.isRefreshing || pullRefreshState.isAnimating) 0f
                    else (pullRefreshState.distanceFraction * 40f).coerceIn(0f, 60f)
                }.collectLatest { target ->
                    if (target == 0f) {
                        pullOffset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy))
                    } else {
                        pullOffset.snapTo(target)
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                PullToRefreshBox(
                    isRefreshing = vm.isRefreshing,
                    onRefresh = { vm.refresh(isPull = true) },
                    state = pullRefreshState,
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds(),
                    indicator = {}
                ) {
                    if (vm.loading && vm.results.isEmpty()) {
                        SkeletonGrid(columnsSetting = vm.gridColumnsCount)
                    } else if (!vm.loading && vm.results.isEmpty() && vm.error == null) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 32.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.size(80.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.ImageSearch,
                                            null,
                                            modifier = Modifier.size(40.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    Strings.nothingFound(lang),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(6.dp))
                                val isImageOnlyBoard = vm.source in IMAGE_ONLY_BOARDS
                                val isVideoOnlyFilter = vm.selectedContentTypes.contains(ContentType.VIDEOS) && !vm.selectedContentTypes.contains(ContentType.PHOTOS) && !vm.selectedContentTypes.contains(ContentType.GIFS)
                                Text(
                                    if (isImageOnlyBoard && isVideoOnlyFilter) Strings.sourceNoVideosNotice(vm.source, lang) else Strings.nothingFoundDesc(lang),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(20.dp))
                                EmptyResultActions(vm = vm, lang = lang)
                            }
                        }
                    } else {
                        val gridCells = when (vm.gridColumnsCount) {
                            1 -> StaggeredGridCells.Fixed(adaptiveColumns(1))
                            2 -> StaggeredGridCells.Fixed(adaptiveColumns(2))
                            3 -> StaggeredGridCells.Fixed(adaptiveColumns(3))
                            else -> StaggeredGridCells.Adaptive(minSize = 175.dp)
                        }

                        var pinchScale by remember { mutableFloatStateOf(1f) }
                        var pinchPivot by remember { mutableStateOf(TransformOrigin.Center) }

                        val baseViewConfiguration = androidx.compose.ui.platform.LocalViewConfiguration.current
                        val snappyViewConfiguration = remember(baseViewConfiguration) {
                            object : androidx.compose.ui.platform.ViewConfiguration by baseViewConfiguration {
                                override val doubleTapTimeoutMillis: Long = 170L
                            }
                        }
                        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalViewConfiguration provides snappyViewConfiguration) {
                        LazyVerticalStaggeredGrid(
                            columns = gridCells,
                            state = gridState,
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 86.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalItemSpacing = 8.dp,
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    kotlinx.coroutines.coroutineScope {
                                        val animScope = this
                                        var settleJob: kotlinx.coroutines.Job? = null
                                        try {
                                            this@pointerInput.awaitEachGesture {
                                                var isPinching = false
                                                var currentZoom = 1f
                                                do {
                                                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                                    val downCount = event.changes.count { it.pressed }
                                                    if (downCount >= 2) {
                                                        if (!isPinching) {
                                                            isPinching = true
                                                            currentZoom = 1f
                                                            settleJob?.cancel()
                                                        }
                                                        val zoom = event.calculateZoom()
                                                        currentZoom = (currentZoom * zoom).coerceIn(0.65f, 1.55f)
                                                        pinchScale = (1f + (currentZoom - 1f) * 0.45f).coerceIn(0.88f, 1.12f)
                                                        val centroid = event.calculateCentroid()
                                                        if (centroid.isSpecified && size.width > 0 && size.height > 0) {
                                                            pinchPivot = TransformOrigin(
                                                                (centroid.x / size.width).coerceIn(0f, 1f),
                                                                (centroid.y / size.height).coerceIn(0f, 1f)
                                                            )
                                                        }
                                                        event.changes.forEach { it.consume() }
                                                    } else if (isPinching) {
                                                        event.changes.forEach { it.consume() }
                                                    }
                                                } while (event.changes.any { it.pressed })

                                                if (isPinching) {
                                                    val finalZoom = currentZoom
                                                    val cur = if (vm.gridColumnsCount == 0) 2 else vm.gridColumnsCount
                                                    if (finalZoom > 1.18f && cur > 1) {
                                                        vm.setGridColumns(cur - 1)
                                                    } else if (finalZoom < 0.84f && cur < 3) {
                                                        vm.setGridColumns(cur + 1)
                                                    }
                                                    val fromScale = pinchScale
                                                    settleJob = animScope.launch {
                                                        animate(
                                                            initialValue = fromScale,
                                                            targetValue = 1f,
                                                            animationSpec = Motion.spatialDefault()
                                                        ) { value, _ -> pinchScale = value }
                                                    }
                                                }
                                            }
                                        } finally {
                                            settleJob?.cancel()
                                            pinchScale = 1f
                                        }
                                    }
                                }
                                .graphicsLayer {
                                    scaleX = pinchScale
                                    scaleY = pinchScale
                                    transformOrigin = pinchPivot
                                    translationY = pullOffset.value.dp.toPx()
                                }
                        ) {
                        itemsIndexed(
                            items = vm.results,
                            key = { _, m -> m.mediaKey },
                            contentType = { _, m -> if (m.isVideo) 1 else 0 }
                        ) { index, media ->
                            val ratio = remember(media.id, media.width, media.height) {
                                if (media.width > 0 && media.height > 0) {
                                    (media.width.toFloat() / media.height.toFloat()).coerceIn(0.55f, 1.6f)
                                } else {
                                    when ((media.id.hashCode() and 0x7FFFFFFF) % 3) {
                                        0 -> 3f / 4f
                                        1 -> 2f / 3f
                                        else -> 1f
                                    }
                                }
                            }

                            MediaCard(
                                media = media,
                                aspectRatio = ratio,
                                isFavorite = vm.isFavorite(media),
                                quality = vm.effectiveImageQuality,
                                onFavoriteClick = { vm.toggleFavorite(media) },
                                onClick = { vm.openFullscreen(vm.results, index, fromResults = true) },
                                modifier = Modifier
                                    .animateItem(
                                        fadeInSpec = Motion.effectsDefault(),
                                        placementSpec = null,
                                        fadeOutSpec = null
                                    )
                                    .edgeReveal(gridState, media.mediaKey)
                            )
                        }

                        item(span = StaggeredGridItemSpan.FullLine, key = "feed_footer", contentType = 2) {
                            FeedFooter(
                                loadingMore = vm.loadingMore,
                                loadMoreError = vm.loadMoreError,
                                reachedEnd = !vm.hasMore && vm.results.isNotEmpty(),
                                lang = lang,
                                onRetry = { vm.retryLoadMore() }
                            )
                        }
                    }
                        }
                }

                SleekTopProgressIndicator(
                    isRefreshing = vm.isRefreshing,
                    pullFraction = { if (pullRefreshState.isAnimating) 0f else pullRefreshState.distanceFraction },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                )
            }
        }
    }

        val pressSource1 = remember { MutableInteractionSource() }
        val searchPressed by pressSource1.collectIsPressedAsState()
        val searchOuter by androidx.compose.animation.core.animateDpAsState(
            targetValue = if (searchPressed) 16.dp else 28.dp,
            animationSpec = Motion.spatialFast(),
            label = "searchOuter"
        )
        val searchInner by androidx.compose.animation.core.animateDpAsState(
            targetValue = if (searchPressed) 4.dp else 8.dp,
            animationSpec = Motion.spatialFast(),
            label = "searchInner"
        )
        Surface(
            onClick = { searchExpanded = true },
            shape = RoundedCornerShape(topStart = searchOuter, topEnd = searchOuter, bottomStart = searchInner, bottomEnd = searchInner),
            interactionSource = pressSource1,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 6.dp)
                .height(56.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = Strings.tr(lang, "Search", "Поиск", "検索", "搜索", "검색", "بحث"),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = if (vm.query.isNotBlank()) vm.query else if (vm.isIncognito) {
                        Strings.tr(lang, "Incognito search…", "Поиск инкогнито…", "シークレット検索…", "无痕搜索…", "시크릿 검색…", "بحث متخفٍ…")
                    } else Strings.searchPlaceholder(lang),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (vm.query.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (vm.isIncognito && vm.query.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.VisibilityOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = Strings.incognitoMode(lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                if (vm.query.isNotBlank()) {
                    IconButton(
                        onClick = {
                            localQueryState.clearText()
                            vm.clearTagSuggestions()
                            vm.search(vm.source, "", vm.safeMode)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = Strings.closeBtn(lang),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = { vm.toggleIncognito() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (vm.isIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = Strings.tr(lang, "Incognito", "Инкогнито", "シークレット", "无痕模式", "시크릿", "التصفح المتخفي"),
                        tint = if (vm.isIncognito) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        fun submitSearch(raw: String) {
            val q = raw.trim().replace(WHITESPACE_REGEX, " ")
            localQueryState.setTextAndPlaceCursorAtEnd(q)
            vm.search(vm.source, q, vm.safeMode)
            searchExpanded = false
            vm.clearTagSuggestions()
        }

        fun applySuggestion(value: String, submit: Boolean) {
            val text = localQueryState.text.toString()
            val range = tokenRangeAt(text, localQueryState.selection.start)
            val token = text.substring(range.first, range.last)
            val operator = token.takeWhile { it == '-' || it == '~' || it == '+' }
            val before = text.substring(0, range.first)
            val after = text.substring(range.last).trimStart()
            val replaced = before + operator + value
            val full = if (after.isEmpty()) "$replaced " else "$replaced $after"
            if (submit) {
                submitSearch(full)
            } else {
                localQueryState.edit {
                    replace(0, length, full)
                    selection = TextRange(replaced.length + 1)
                }
                vm.clearTagSuggestions()
            }
        }

        AnimatedVisibility(
            visible = searchExpanded,
            enter = fadeIn(Motion.effectsDefault()),
            exit = fadeOut(Motion.effectsFast()),
            modifier = Modifier.fillMaxSize()
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                ) {
                    val hasHistory = vm.searchHistory.isNotEmpty()
                    val fieldEnd by androidx.compose.animation.core.animateDpAsState(
                        targetValue = if (hasHistory) 6.dp else 28.dp,
                        animationSpec = Motion.effectsDefault(),
                        label = "searchFieldEnd"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 6.dp)
                            .height(56.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = fieldEnd, bottomEnd = fieldEnd),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 6.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                searchExpanded = false
                                localQueryState.setTextAndPlaceCursorAtEnd(vm.query)
                                vm.clearTagSuggestions()
                            }) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = Strings.closeBtn(lang),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            BasicTextField(
                                state = localQueryState,
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focusRequester),
                                lineLimits = TextFieldLineLimits.SingleLine,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                onKeyboardAction = { submitSearch(localQueryState.text.toString()) },
                                decorator = { innerTextField ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (localQueryState.text.isEmpty()) {
                                            Text(
                                                text = if (vm.isIncognito) {
                                                    Strings.tr(lang, "Incognito search…", "Поиск инкогнито…", "シークレット検索…", "无痕搜索…", "시크릿 검색…", "بحث متخفٍ…")
                                                } else {
                                                    Strings.searchPlaceholder(lang)
                                                },
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                            if (localQueryState.text.isNotEmpty()) {
                                IconButton(onClick = {
                                    localQueryState.clearText()
                                    vm.clearTagSuggestions()
                                }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = Strings.closeBtn(lang),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { submitSearch(localQueryState.text.toString()) }) {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = Strings.tr(lang, "Search", "Поиск", "検索", "搜索", "검색", "بحث"),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            IconButton(onClick = { vm.toggleIncognito() }, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = if (vm.isIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = Strings.tr(lang, "Incognito", "Инкогнито", "シークレット", "无痕模式", "시크릿", "التصفح المتخفي"),
                                    tint = if (vm.isIncognito) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = hasHistory,
                        enter = fadeIn(Motion.effectsDefault()) + expandHorizontally(Motion.effectsDefault()),
                        exit = fadeOut(Motion.effectsFast()) + shrinkHorizontally(Motion.effectsDefault())
                    ) {
                        AnimatedConfirmDeleteButton(
                            onConfirmed = { vm.clearHistory() },
                            lang = lang,
                            initialIcon = Icons.Rounded.DeleteSweep,
                            initialText = null,
                            confirmText = Strings.confirmDeleteAction(lang),
                            height = 56.dp,
                            contentPadding = 16.dp,
                            idleContainerColor = MaterialTheme.colorScheme.errorContainer,
                            idleContentColor = MaterialTheme.colorScheme.onErrorContainer,
                            shape = ShapeTokens.ConnectedEnd
                        )
                    }
                    }
                    Spacer(Modifier.height(6.dp))

                    androidx.compose.animation.AnimatedVisibility(
                        visible = vm.suggestionsLoading,
                        enter = fadeIn(Motion.effectsDefault()),
                        exit = fadeOut(Motion.effectsFast())
                    ) {
                        LinearWavyProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 40.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        if (vm.tagSuggestions.isNotEmpty()) {
                            SearchSectionHeader(
                                icon = Icons.Rounded.AutoAwesome,
                                title = Strings.tagSuggestions(lang)
                            )
                            val suggestionCount = vm.tagSuggestions.size
                            vm.tagSuggestions.forEachIndexed { index, suggestion ->
                                val classified = remember(suggestion.value, suggestion.type) { TagClassifier.classify(suggestion.value, suggestion.type) }
                                val category = classified.category
                                val catRoles = category.roles()
                                val catColor = catRoles.accent
                                SearchListItem(
                                    shape = segmentedListShape(index, suggestionCount),
                                    onClick = { applySuggestion(suggestion.value, submit = false) },
                                    icon = category.icon,
                                    iconContainer = catRoles.container,
                                    iconTint = catRoles.onContainer,
                                    title = suggestion.value,
                                    titleColor = catColor,
                                    supporting = if (suggestion.count > 0) "${category.localizedName(lang)} · ${formatCompactCount(suggestion.count)}" else category.localizedName(lang)
                                ) {
                                    IconButton(
                                        onClick = { applySuggestion(suggestion.value, submit = true) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Search,
                                            contentDescription = Strings.tr(lang, "Search", "Поиск", "検索", "搜索", "검색", "بحث"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                        }

                        val historyFilter = localQueryState.text.toString().trim().lowercase()
                        val visibleHistory = remember(vm.searchHistory, historyFilter) {
                            if (historyFilter.isEmpty()) vm.searchHistory
                            else vm.searchHistory.filter { it.lowercase().contains(historyFilter) && !it.equals(historyFilter, ignoreCase = true) }
                        }
                        if (visibleHistory.isNotEmpty()) {
                            SearchSectionHeader(
                                icon = Icons.Rounded.History,
                                title = Strings.recentSearches(lang)
                            )
                            val shownHistory = visibleHistory.take(8)
                            shownHistory.forEachIndexed { index, hist ->
                                SearchListItem(
                                    shape = segmentedListShape(index, shownHistory.size),
                                    onClick = { submitSearch(hist) },
                                    icon = Icons.Rounded.History,
                                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    title = hist
                                ) {
                                    IconButton(
                                        onClick = { vm.removeFromHistory(hist) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = Strings.closeBtn(lang),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(96.dp))
                        Spacer(Modifier.navigationBarsPadding())
                    }
                }
            }
        }

        if (showSourceSheet) {
            SourceSelectionSheet(
                currentSource = vm.source,
                sources = vm.availableSources,
                customSources = vm.customSources.filter { it.enabled },
                lang = lang,
                onSelect = { selectedSource ->
                    vm.selectSource(selectedSource)
                },
                onDismiss = { showSourceSheet = false }
            )
        }

        if (showFilterSheet) {
            FilterSelectionBottomSheet(
                vm = vm,
                lang = lang,
                onDismiss = { showFilterSheet = false }
            )
        }
    }
}

@Composable
private fun SearchSectionHeader(
    icon: ImageVector,
    title: String,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(start = 4.dp, bottom = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

@Composable
private fun SearchListItem(
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
    icon: ImageVector,
    iconContainer: Color,
    iconTint: Color,
    title: String,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    supporting: String? = null,
    trailing: @Composable RowScope.() -> Unit
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = ShapeTokens.Medium,
                color = iconContainer,
                contentColor = iconTint,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (supporting != null) {
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            trailing()
        }
    }
}

@Composable
fun HeartBurstOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
    liked: Boolean = true,
    onAnimationEnd: () -> Unit = {}
) {
    if (!visible) return
    val heartScale = remember { Animatable(0f) }
    val heartAlpha = remember { Animatable(1f) }
    val heartLift = remember { Animatable(0f) }
    val ringScale = remember { Animatable(0.5f) }
    val ringAlpha = remember { Animatable(0.55f) }
    val tilt = remember { (-14..14).random().toFloat() }
    val ringColor = MaterialTheme.colorScheme.primary
    val latestOnAnimationEnd by rememberUpdatedState(onAnimationEnd)
    LaunchedEffect(visible, liked) {
        heartScale.snapTo(0f)
        heartAlpha.snapTo(1f)
        heartLift.snapTo(0f)
        if (!liked) {
            ringAlpha.snapTo(0f)
            heartScale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 700f))
            kotlinx.coroutines.delay(160)
            launch { heartLift.animateTo(44f, tween(320, easing = Motion.EmphasizedAccelerate)) }
            launch { heartScale.animateTo(0.7f, tween(320, easing = Motion.EmphasizedAccelerate)) }
            heartAlpha.animateTo(0f, tween(320, easing = Motion.EmphasizedAccelerate))
            latestOnAnimationEnd()
            return@LaunchedEffect
        }
        ringScale.snapTo(0.5f)
        ringAlpha.snapTo(0.55f)
        launch {
            ringScale.animateTo(1.9f, tween(420, easing = Motion.EmphasizedDecelerate))
        }
        launch {
            ringAlpha.animateTo(0f, tween(420, easing = LinearOutSlowInEasing))
        }
        heartScale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 520f))
        kotlinx.coroutines.delay(140)
        launch { heartLift.animateTo(-36f, tween(300, easing = Motion.EmphasizedAccelerate)) }
        launch { heartScale.animateTo(1.18f, tween(300, easing = Motion.EmphasizedAccelerate)) }
        heartAlpha.animateTo(0f, tween(300, easing = Motion.EmphasizedAccelerate))
        latestOnAnimationEnd()
    }
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .graphicsLayer {
                    scaleX = ringScale.value
                    scaleY = ringScale.value
                    alpha = ringAlpha.value
                }
                .border(3.dp, ringColor, CircleShape)
        )
        Icon(
            imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.HeartBroken,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(76.dp)
                .graphicsLayer {
                    scaleX = heartScale.value
                    scaleY = heartScale.value
                    alpha = heartAlpha.value
                    rotationZ = tilt * (1f - heartScale.value.coerceIn(0f, 1f) * 0.6f)
                    translationY = heartLift.value.dp.toPx()
                }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCard(
    media: RemoteMedia,
    aspectRatio: Float,
    isFavorite: Boolean,
    quality: ImageQuality,
    onFavoriteClick: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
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

            val isRealbooru = media.sourceId.equals("realbooru", ignoreCase = true) || media.url.contains("realbooru.com")
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (media.score > 0 && !isRealbooru) {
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
                            text = formatCompactCount(media.score),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                    modifier = Modifier.weight(1f, fill = false)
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

            HeartBurstOverlay(
                visible = showHeartBurst,
                liked = burstLiked,
                onAnimationEnd = { showHeartBurst = false }
            )
        }
    }
}

@Composable
private fun SkeletonGrid(columnsSetting: Int) {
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
private fun FeedFooter(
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
private fun EmptyResultActions(vm: GalleryViewModel, lang: AppLanguage) {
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

private const val PREFETCH_AHEAD = 14
private const val PREFETCH_DECODE_PX = 96
private val WHITESPACE_REGEX = Regex("\\s+")
private val IMAGE_ONLY_BOARDS = setOf("Yande.re", "Konachan", "Safebooru", "TBIB")

internal fun tokenRangeAt(text: String, cursor: Int): IntRange {
    val c = cursor.coerceIn(0, text.length)
    var start = c
    while (start > 0 && !text[start - 1].isWhitespace()) start--
    var end = c
    while (end < text.length && !text[end].isWhitespace()) end++
    return start..end
}

internal fun formatCompactCount(value: Int): String = when {
    value >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", value / 1_000_000f).replace(".0M", "M")
    value >= 10_000 -> "${value / 1000}k"
    value >= 1_000 -> String.format(java.util.Locale.US, "%.1fk", value / 1000f).replace(".0k", "k")
    else -> value.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceSelectionSheet(
    currentSource: String,
    sources: List<String> = BooruRepository.AVAILABLE_SOURCES,
    customSources: List<CustomBooruSource> = emptyList(),
    lang: AppLanguage,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    val scope = rememberCoroutineScope()
    var pendingSource by remember { mutableStateOf<String?>(null) }
    val columns = if (LocalWindowWidthClass.current == WindowWidthClass.Compact) 2 else 3

    fun isCustom(src: String): Boolean = customSources.any { it.id == src || it.key == src }

    fun isSelected(src: String): Boolean = pendingSource?.let { it == src }
        ?: (currentSource == src || (customSources.find { it.key == src || it.id == src }?.let { it.key == currentSource || it.id == currentSource } ?: false))

    fun select(src: String) {
        if (pendingSource == null) {
            pendingSource = src
            onSelect(src)
            scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
        }
    }

    fun label(src: String): String =
        if (src == BooruRepository.SOURCE_ALL) Strings.sourceRecommendations(lang) else BooruRepository.getSourceDisplayName(src, customSources)

    val builtInRows = buildList {
        sources.firstOrNull { it == BooruRepository.SOURCE_ALL }?.let { add(listOf(it)) }
        addAll(sources.filter { it != BooruRepository.SOURCE_ALL && !isCustom(it) }.chunked(columns))
    }
    val customRows = sources.filter { isCustom(it) }.chunked(columns)

    SheetMotion {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = ShapeTokens.ExtraLargeTop
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                ExpressiveSheetHeader(
                    icon = Icons.Rounded.Public,
                    title = Strings.selectSourceTitle(lang),
                    polygon = MaterialShapes.Sunny,
                    modifier = Modifier.padding(top = 4.dp)
                )

                val grid: @Composable (List<List<String>>) -> Unit = { rows ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.selectableGroup()
                    ) {
                        rows.forEachIndexed { r, row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                row.forEachIndexed { c, src ->
                                    val featured = src == BooruRepository.SOURCE_ALL
                                    SourceTile(
                                        label = label(src),
                                        icon = sourceIcon(src),
                                        selected = isSelected(src),
                                        onClick = { select(src) },
                                        supporting = if (featured) Strings.sourceRecommendationsDesc(lang) else null,
                                        featured = featured,
                                        outerTopStart = r == 0 && c == 0,
                                        outerTopEnd = r == 0 && c == row.lastIndex,
                                        outerBottomStart = r == rows.lastIndex && c == 0,
                                        outerBottomEnd = r == rows.lastIndex && c == row.lastIndex,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                grid(builtInRows)

                if (customRows.isNotEmpty()) {
                    SegmentedSectionHeader(
                        title = Strings.customSourcesTitle(lang),
                        icon = Icons.Rounded.Language,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                    grid(customRows)
                }
            }
        }
    }
}

private fun sourceIcon(src: String): ImageVector = when (src) {
    BooruRepository.SOURCE_ALL -> Icons.Rounded.AutoAwesome
    BooruRepository.SOURCE_RULE34 -> Icons.Rounded.Explicit
    BooruRepository.SOURCE_GELBOORU -> Icons.Rounded.Image
    BooruRepository.SOURCE_SANKAKU -> Icons.Rounded.PhotoLibrary
    BooruRepository.SOURCE_REALBOORU -> Icons.Rounded.VideoLibrary
    BooruRepository.SOURCE_TBIB -> Icons.Rounded.Public
    BooruRepository.SOURCE_YANDE -> Icons.Rounded.Collections
    BooruRepository.SOURCE_KONACHAN -> Icons.Rounded.Wallpaper
    BooruRepository.SOURCE_SAFEBOORU -> Icons.Rounded.Shield
    else -> Icons.Rounded.Language
}

@Composable
private fun SourceTile(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    featured: Boolean = false,
    outerTopStart: Boolean = true,
    outerTopEnd: Boolean = true,
    outerBottomStart: Boolean = true,
    outerBottomEnd: Boolean = true
) {
    val height = if (featured) 72.dp else 56.dp
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    @Composable
    fun corner(outer: Boolean, name: String): androidx.compose.ui.unit.Dp {
        val target = when {
            selected -> height / 2
            pressed -> 12.dp
            outer -> 20.dp
            else -> 4.dp
        }
        val value by androidx.compose.animation.core.animateDpAsState(
            targetValue = target,
            animationSpec = Motion.spatialDefault(),
            label = name
        )
        return value
    }

    val shape = RoundedCornerShape(
        topStart = corner(outerTopStart, "sourceTileTopStart"),
        topEnd = corner(outerTopEnd, "sourceTileTopEnd"),
        bottomEnd = corner(outerBottomEnd, "sourceTileBottomEnd"),
        bottomStart = corner(outerBottomStart, "sourceTileBottomStart")
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = Motion.effectsDefault(),
        label = "sourceTileColor"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        animationSpec = Motion.effectsDefault(),
        label = "sourceTileContent"
    )
    val badgeColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.primary
            featured -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = Motion.effectsDefault(),
        label = "sourceTileBadge"
    )
    val badgeContent by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.onPrimary
            featured -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = Motion.effectsDefault(),
        label = "sourceTileBadgeContent"
    )
    val morphProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = Motion.spatialDefault(),
        label = "sourceTileBadgeMorph"
    )
    val badgeMorph = remember { androidx.graphics.shapes.Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val badgeSize = if (featured) 44.dp else 36.dp

    Surface(
        selected = selected,
        onClick = onClick,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        interactionSource = interactionSource,
        modifier = modifier.height(height)
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(badgeSize)
                    .background(badgeColor, MorphShape(badgeMorph, morphProgress.coerceIn(0f, 1f)))
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = badgeContent,
                    modifier = Modifier.size(if (featured) 22.dp else 18.dp)
                )
            }
            Spacer(Modifier.width(if (featured) 14.dp else 10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = if (featured) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (supporting != null) {
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(Motion.effectsDefault()) + scaleIn(Motion.spatialFast(), initialScale = 0.5f),
                exit = fadeOut(Motion.effectsFast()) + scaleOut(Motion.effectsFast(), targetScale = 0.5f)
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun ConnectedBarButton(
    position: GroupPosition,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val outer by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (pressed) 12.dp else 20.dp,
        animationSpec = Motion.spatialFast(),
        label = "barButtonOuter"
    )
    val inner by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (pressed) 4.dp else 8.dp,
        animationSpec = Motion.spatialFast(),
        label = "barButtonInner"
    )
    val shape = when (position) {
        GroupPosition.Leading -> RoundedCornerShape(topStart = inner, bottomStart = outer, topEnd = inner, bottomEnd = inner)
        GroupPosition.Trailing -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = inner, bottomEnd = outer)
        GroupPosition.Middle -> RoundedCornerShape(inner)
    }
    Surface(
        onClick = onClick,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        interactionSource = interactionSource,
        modifier = modifier.height(40.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

enum class GroupPosition { Leading, Middle, Trailing }

fun groupPosition(index: Int, count: Int): GroupPosition = when {
    index == 0 -> GroupPosition.Leading
    index == count - 1 -> GroupPosition.Trailing
    else -> GroupPosition.Middle
}

@Composable
fun GroupPosition.toggleShapes(): ToggleButtonShapes = when (this) {
    GroupPosition.Leading -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    GroupPosition.Middle -> ButtonGroupDefaults.connectedMiddleButtonShapes()
    GroupPosition.Trailing -> ButtonGroupDefaults.connectedTrailingButtonShapes()
}

@Composable
fun FilterSectionIcon(icon: ImageVector) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(28.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
fun FilterOptionButton(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    position: GroupPosition = GroupPosition.Middle
) {
    ToggleGroupColors {
        ToggleButton(
            checked = selected,
            onCheckedChange = { onClick() },
            shapes = position.toggleShapes(),
            contentPadding = PaddingValues(horizontal = 6.dp),
            modifier = modifier.height(40.dp)
        ) {
            val contentColor = LocalContentColor.current
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn(animationSpec = Motion.effectsDefault()) +
                        expandHorizontally(
                            animationSpec = Motion.spatialDefault(),
                            expandFrom = Alignment.Start
                        ),
                    exit = fadeOut(animationSpec = Motion.effectsFast()) +
                        shrinkHorizontally(
                            animationSpec = Motion.spatialDefault(),
                            shrinkTowards = Alignment.Start
                        )
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = contentColor
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                }
                if (icon != null && !selected) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = contentColor
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSelectionBottomSheet(
    vm: GalleryViewModel,
    lang: AppLanguage,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    val scope = rememberCoroutineScope()

    var tempContentTypes by remember { mutableStateOf(vm.selectedContentTypes) }
    val isRealbooru = vm.source.equals("realbooru", ignoreCase = true) || vm.source.equals(BooruRepository.SOURCE_REALBOORU, ignoreCase = true)
    var tempSortOrder by remember { mutableStateOf(vm.sortOrder) }
    val minScoreInputState = rememberTextFieldState(if (vm.minScore > 0) vm.minScore.toString() else "")
    val tempMinScore = minScoreInputState.text.toString().filter(Char::isDigit).toIntOrNull()?.coerceIn(0, 100_000) ?: 0
    var tempSafeMode by remember { mutableStateOf(vm.safeMode) }
    var tempExcludeSafe by remember { mutableStateOf(vm.excludeSafe) }
    var tempNoAi by remember { mutableStateOf(vm.noAi) }
    var tempNoFurry by remember { mutableStateOf(vm.noFurry) }
    var tempRecRatio by remember { mutableFloatStateOf(vm.recommendationRatio) }
    var filterTab by rememberSaveable { mutableIntStateOf(0) }
    val showFeedMix = vm.source == BooruRepository.SOURCE_ALL && vm.query.isBlank()

    fun selectMinScorePreset(score: Int) {
        if (score > 0) {
            minScoreInputState.setTextAndPlaceCursorAtEnd(score.toString())
        } else {
            minScoreInputState.clearText()
        }
    }

    fun applyTemp() {
        val ratioChanged = showFeedMix && kotlin.math.abs(tempRecRatio - vm.recommendationRatio) > 0.01f
        val filtersChanged = tempContentTypes != vm.selectedContentTypes || tempSortOrder != vm.sortOrder ||
            tempMinScore != vm.minScore || tempSafeMode != vm.safeMode || tempExcludeSafe != vm.excludeSafe ||
            tempNoAi != vm.noAi || tempNoFurry != vm.noFurry
        if (ratioChanged) vm.updateRecommendationRatio(tempRecRatio)
        if (ratioChanged && !filtersChanged) vm.refresh(isPull = false)
        vm.applyAllFilters(
            contentTypes = tempContentTypes,
            sortOrder = tempSortOrder,
            safeMode = tempSafeMode,
            excludeSafe = tempExcludeSafe,
            noAi = tempNoAi,
            noFurry = tempNoFurry,
            minScore = tempMinScore
        )
    }

    SheetMotion {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = ShapeTokens.ExtraLargeTop
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp)
            ) {
                val canReset = tempContentTypes.isNotEmpty() || tempSortOrder != SortOrder.NEWEST ||
                    tempMinScore > 0 ||
                    (!isRealbooru && (tempSafeMode || tempExcludeSafe)) ||
                    tempNoAi || tempNoFurry ||
                    (showFeedMix && kotlin.math.abs(tempRecRatio - 0.5f) > 0.01f)
                ExpressiveSheetHeader(
                    icon = Icons.Rounded.Tune,
                    title = Strings.filtersAndSorting(lang),
                    polygon = MaterialShapes.Cookie9Sided,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    action = {
                        SheetResetButton(enabled = canReset, contentDescription = Strings.resetFilters(lang)) {
                            tempContentTypes = emptySet()
                            tempSortOrder = SortOrder.NEWEST
                            selectMinScorePreset(0)
                            if (!isRealbooru) {
                                tempSafeMode = false
                                tempExcludeSafe = false
                            }
                            tempNoAi = false
                            tempNoFurry = false
                            if (showFeedMix) {
                                tempRecRatio = 0.5f
                            }
                        }
                    }
                )
    
                ToggleGroupColors {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                    ) {
                        val tabs = listOf(
                            Pair(Strings.tr(lang, "Content & Rating", "Контент и рейтинг", "コンテンツと評価", "内容与分级", "콘텐츠 및 등급", "المحتوى والتصنيف"), Icons.Rounded.Category),
                            Pair(Strings.tr(lang, "Sorting & Feed", "Сортировка и лента", "並べ替えとフィード", "排序与推送", "정렬 및 피드", "الترتيب والخلاصة"), Icons.Rounded.AutoAwesome)
                        )
                        tabs.forEachIndexed { index, (title, icon) ->
                            ToggleButton(
                                checked = filterTab == index,
                                onCheckedChange = { filterTab = index },
                                shapes = groupPosition(index, tabs.size).toggleShapes(),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
    
                AnimatedContent(
                    targetState = filterTab,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (androidx.compose.animation.slideInHorizontally(Motion.spatialDefault()) { it / 8 * dir } + fadeIn(Motion.effectsDefault())) togetherWith
                            (androidx.compose.animation.slideOutHorizontally(Motion.spatialDefault()) { -it / 8 * dir } + fadeOut(Motion.effectsFast())) using
                            androidx.compose.animation.SizeTransform(clip = false) { _, _ -> Motion.spatialDefault() }
                    },
                    label = "filterTab",
                    modifier = Modifier.fillMaxWidth()
                ) { page ->
                    if (page == 0) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 440.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                                Card(
                                    shape = segmentedListShape(0, if (isRealbooru) 3 else 4),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            FilterSectionIcon(Icons.Rounded.PermMedia)
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = Strings.contentTypeTitle(lang),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                                        ) {
                                            val types = listOf(
                                                Triple(ContentType.PHOTOS, Strings.contentTypePhotos(lang), Icons.Rounded.Image),
                                                Triple(ContentType.VIDEOS, Strings.contentTypeVideos(lang), Icons.Rounded.Videocam),
                                                Triple(ContentType.GIFS, Strings.contentTypeGifs(lang), Icons.Rounded.Gif)
                                            )
                                            FilterOptionButton(
                                                selected = tempContentTypes.isEmpty(),
                                                onClick = { tempContentTypes = emptySet() },
                                                label = Strings.favFilterAll(lang),
                                                position = GroupPosition.Leading,
                                                modifier = Modifier.weight(1f)
                                            )
                                            types.forEachIndexed { typeIndex, (type, label, icon) ->
                                                val selected = tempContentTypes.contains(type)
                                                FilterOptionButton(
                                                    selected = selected,
                                                    onClick = {
                                                        val updated = if (selected) tempContentTypes - type else tempContentTypes + type
                                                        tempContentTypes = if (updated.size == types.size) emptySet() else updated
                                                    },
                                                    position = groupPosition(typeIndex + 1, types.size + 1),
                                                    label = label,
                                                    icon = icon,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
    
                                val filterCardCount = if (isRealbooru) 3 else 4
                                val toggleCardOffset = if (isRealbooru) 1 else 2
                                if (!isRealbooru) Card(
                                    shape = segmentedListShape(1, 4),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            FilterSectionIcon(Icons.Rounded.Shield)
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = Strings.allRatings(lang),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                                        ) {
                                            val isAllRating = !tempSafeMode && !tempExcludeSafe
                                            FilterOptionButton(
                                                selected = isAllRating,
                                                onClick = {
                                                    tempSafeMode = false
                                                    tempExcludeSafe = false
                                                },
                                                label = Strings.allRatings(lang),
                                                position = GroupPosition.Leading,
                                                modifier = Modifier.weight(1f)
                                            )
                                            FilterOptionButton(
                                                selected = tempExcludeSafe,
                                                onClick = {
                                                    tempExcludeSafe = !tempExcludeSafe
                                                    if (tempExcludeSafe) tempSafeMode = false
                                                },
                                                label = Strings.only18Badge(lang),
                                                icon = Icons.Rounded.Explicit,
                                                position = GroupPosition.Middle,
                                                modifier = Modifier.weight(1f)
                                            )
                                            FilterOptionButton(
                                                selected = tempSafeMode,
                                                onClick = {
                                                    tempSafeMode = !tempSafeMode
                                                    if (tempSafeMode) tempExcludeSafe = false
                                                },
                                                label = Strings.safeModeBadge(lang),
                                                icon = Icons.Rounded.Shield,
                                                position = GroupPosition.Trailing,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
    
                                Card(
                                    shape = segmentedListShape(toggleCardOffset, filterCardCount),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { tempNoAi = !tempNoAi }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = if (tempNoAi) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Rounded.AutoAwesome,
                                                        contentDescription = null,
                                                        tint = if (tempNoAi) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text(
                                                    text = Strings.noAiBadge(lang),
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = Strings.tr(
                                                        lang,
                                                        "By tags and by generator data inside the file",
                                                        "По тегам и по данным генератора внутри файла",
                                                        "タグとファイル内の生成情報で判定",
                                                        "根据标签和文件内的生成信息",
                                                        "태그와 파일 속 생성 정보로 판별",
                                                        "حسب الوسوم وبيانات المولّد داخل الملف"
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Switch(
                                            checked = tempNoAi,
                                            onCheckedChange = { tempNoAi = it },
                                            thumbContent = {
                                                Icon(
                                                    imageVector = if (tempNoAi) Icons.Rounded.Check else Icons.Rounded.Close,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                                )
                                            }
                                        )
                                    }
                                }

                                Card(
                                    shape = segmentedListShape(toggleCardOffset + 1, filterCardCount),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { tempNoFurry = !tempNoFurry }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = if (tempNoFurry) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Rounded.Pets,
                                                        contentDescription = null,
                                                        tint = if (tempNoFurry) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text(
                                                    text = Strings.tr(lang, "No furry", "Без фурри", "ケモノを除外", "排除兽人", "퍼리 제외", "بدون فوري"),
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = Strings.tr(
                                                        lang,
                                                        "Hides furry, anthro and feral posts",
                                                        "Скрывает фурри, антро и ферал",
                                                        "ケモノ・獣人・フェラルを非表示",
                                                        "隐藏兽人、拟人和野兽内容",
                                                        "퍼리, 수인, 페럴 게시물 숨김",
                                                        "يخفي منشورات الفوري والأنثرو والحيوانات"
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Switch(
                                            checked = tempNoFurry,
                                            onCheckedChange = { tempNoFurry = it },
                                            thumbContent = {
                                                Icon(
                                                    imageVector = if (tempNoFurry) Icons.Rounded.Check else Icons.Rounded.Close,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            val sortTabCount = if (showFeedMix) 3 else 2
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 460.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Card(
                                    shape = segmentedListShape(0, sortTabCount),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            FilterSectionIcon(Icons.AutoMirrored.Rounded.Sort)
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = Strings.tr(lang, "Sort by", "Сортировка", "並べ替え", "排序", "정렬", "ترتيب حسب"),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                                        ) {
                                            val sortOrders = listOf(
                                                Triple(SortOrder.NEWEST, Strings.sortNewest(lang), Icons.Rounded.Schedule),
                                                Triple(SortOrder.SCORE, Strings.sortScore(lang), Icons.Rounded.Star),
                                                Triple(SortOrder.RANDOM, Strings.sortRandom(lang), Icons.Rounded.Shuffle)
                                            )
                                            sortOrders.forEachIndexed { orderIndex, (order, label, icon) ->
                                                val selected = (tempSortOrder == order)
                                                FilterOptionButton(
                                                    selected = selected,
                                                    onClick = { tempSortOrder = order },
                                                    position = groupPosition(orderIndex, sortOrders.size),
                                                    label = label,
                                                    icon = icon,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }

                                Card(
                                    shape = segmentedListShape(1, sortTabCount),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                FilterSectionIcon(Icons.AutoMirrored.Rounded.TrendingUp)
                                                Spacer(Modifier.width(12.dp))
                                                Text(
                                                    text = Strings.tr(lang, "Minimum score", "Мин. рейтинг", "最低スコア", "最低评分", "최소 점수", "الحد الأدنى للتقييم"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Surface(
                                                shape = CircleShape,
                                                color = if (tempMinScore > 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
                                            ) {
                                                Text(
                                                    text = if (tempMinScore > 0) "≥ $tempMinScore" else Strings.tr(lang, "Any", "Любой", "指定なし", "不限", "전체", "الكل"),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (tempMinScore > 0) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        val presets = listOf(
                                            0 to Strings.tr(lang, "Any", "Любой", "なし", "不限", "전체", "الكل"),
                                            25 to "25+",
                                            50 to "50+",
                                            100 to "100+"
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                                        ) {
                                            presets.forEachIndexed { idx, (value, label) ->
                                                FilterOptionButton(
                                                    selected = tempMinScore == value,
                                                    onClick = { selectMinScorePreset(value) },
                                                    position = groupPosition(idx, presets.size),
                                                    label = label,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        val scoreFocusManager = androidx.compose.ui.platform.LocalFocusManager.current
                                        val digitsOnly = remember {
                                            InputTransformation {
                                                var i = length - 1
                                                while (i >= 0) {
                                                    if (!asCharSequence()[i].isDigit()) {
                                                        replace(i, i + 1, "")
                                                    }
                                                    i--
                                                }
                                            }.then(InputTransformation.maxLengthTrim(5))
                                        }
                                        Surface(
                                            shape = ShapeTokens.Medium,
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(44.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(start = 14.dp, end = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Edit,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                                    if (minScoreInputState.text.isEmpty()) {
                                                        Text(
                                                            text = Strings.tr(lang, "Custom score (e.g. 25, 500)", "Свой рейтинг (напр. 25, 500)", "任意のスコア（例: 25, 500）", "自定义评分（如 25、500）", "직접 입력 (예: 25, 500)", "تقييم مخصص (مثل 25، 500)"),
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    BasicTextField(
                                                        state = minScoreInputState,
                                                        inputTransformation = digitsOnly,
                                                        lineLimits = TextFieldLineLimits.SingleLine,
                                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            fontWeight = FontWeight.SemiBold
                                                        ),
                                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                        keyboardOptions = KeyboardOptions(
                                                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                                                            imeAction = ImeAction.Done
                                                        ),
                                                        onKeyboardAction = { scoreFocusManager.clearFocus() },
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                                if (minScoreInputState.text.isNotEmpty()) {
                                                    IconButton(
                                                        onClick = { selectMinScorePreset(0) },
                                                        modifier = Modifier.size(36.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.Close,
                                                            contentDescription = Strings.clearBtn(lang),
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (showFeedMix) {
                                    Card(
                                        shape = segmentedListShape(2, sortTabCount),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                FilterSectionIcon(Icons.Rounded.AutoAwesome)
                                                Spacer(Modifier.width(12.dp))
                                                Text(
                                                    text = Strings.feedMixTitle(lang),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Spacer(Modifier.height(10.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                                            ) {
                                                listOf(
                                                    Triple(0.0f, Strings.feedNewestOnly(lang), tempRecRatio < 0.25f),
                                                    Triple(0.5f, Strings.feedBalanced(lang), tempRecRatio >= 0.25f && tempRecRatio <= 0.75f),
                                                    Triple(1.0f, Strings.feedRecommendedOnly(lang), tempRecRatio > 0.75f)
                                                ).forEachIndexed { presetIndex, (presetVal, label, active) ->
                                                    FilterOptionButton(
                                                        selected = active,
                                                        onClick = { tempRecRatio = presetVal },
                                                        position = groupPosition(presetIndex, 3),
                                                        label = label,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(8.dp))
                                            var draggingRatio by remember { mutableStateOf(false) }
                                            val shownRatio by animateFloatAsState(
                                                targetValue = tempRecRatio,
                                                animationSpec = if (draggingRatio) snap() else Motion.spatialDefault(),
                                                label = "recRatio"
                                            )
                                            ExpressiveSlider(
                                                value = shownRatio,
                                                onValueChange = {
                                                    draggingRatio = true
                                                    tempRecRatio = it
                                                },
                                                onValueChangeFinished = { draggingRatio = false },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
    
                Spacer(Modifier.height(16.dp))
    
                var closing by remember { mutableStateOf(false) }
                Button(
                    onClick = {
                        if (!closing) {
                            closing = true
                            applyTemp()
                            scope.launch {
                                try {
                                    sheetState.hide()
                                } finally {
                                    onDismiss()
                                }
                            }
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(Icons.Rounded.Done, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = Strings.applyFilters(lang),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun SleekTopProgressIndicator(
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
private fun RefreshSweep(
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
