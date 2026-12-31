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
import com.booru.app.core.ui.components.AnimatedConfirmDeleteButton
import com.booru.app.core.ui.components.ConnectedBarButton
import com.booru.app.core.ui.components.GroupPosition
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.adaptiveColumns
import com.booru.app.core.ui.components.edgeReveal
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.core.ui.theme.roles
import com.booru.app.core.ui.theme.segmentedListShape
import com.booru.app.feature.offline.OfflineStore
import com.booru.app.feature.offline.offlineTitle
import com.booru.app.feature.shell.GalleryViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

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

    LaunchedEffect(gridState, vm.resultsEpoch) {
        snapshotFlow {
            val info = gridState.layoutInfo.visibleItemsInfo
            val first = info.firstOrNull()?.index ?: -1
            val last = info.lastOrNull()?.index ?: -1
            Triple(first, last, vm.results.size)
        }
            .distinctUntilChanged()
            .collect { (first, last, _) ->
                if (first < 0 || last < first) return@collect
                val items = vm.results
                val end = (last + 4).coerceAtMost(items.lastIndex)
                val realbooruIds = ArrayList<String>()
                for (i in first..end) {
                    val item = items.getOrNull(i) ?: continue
                    val isReal = item.sourceId.equals("realbooru", ignoreCase = true) || item.source.equals("realbooru", ignoreCase = true)
                    if (isReal && item.score == 0 && item.id.isNotBlank()) {
                        realbooruIds.add(item.id)
                    }
                }
                if (realbooruIds.isNotEmpty()) {
                    vm.prefetchRealbooruScores(realbooruIds)
                }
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
                                if (vm.isNetworkError && com.booru.app.feature.offline.OfflineStore.posts.isNotEmpty()) {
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
                                .graphicsLayer {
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

                            val displayScore = if (media.score > 0) media.score else vm.realbooruScores[media.id] ?: 0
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
                                    .edgeReveal(gridState, media.mediaKey),
                                scoreOverride = displayScore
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
