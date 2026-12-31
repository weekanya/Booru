@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.feature.favorites

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.preferences.ImageQuality
import com.booru.app.core.ui.components.FlatSnackbarHost
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.adaptiveColumns
import com.booru.app.core.ui.components.edgeReveal
import com.booru.app.core.ui.components.rememberTabPagerController
import com.booru.app.core.ui.components.tabTransition
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.feature.shell.GalleryViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class FavoriteMediaTypeFilter {
    ALL,
    IMAGES,
    GIFS,
    VIDEOS
}

enum class FavoriteSortOrder {
    NEWEST,
    OLDEST
}

private val FAV_WHITESPACE_REGEX = Regex("\\s+")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    vm: GalleryViewModel,
    modifier: Modifier = Modifier,
    onNavigateToExplore: () -> Unit = {}
) {
    val lang = vm.language
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    val filterTextState = rememberTextFieldState()
    var appliedFilter by remember { mutableStateOf(filterTextState.text.toString()) }
    LaunchedEffect(filterTextState) {
        snapshotFlow { filterTextState.text.toString() }.collectLatest { text ->
            if (text.isNotBlank()) delay(200)
            appliedFilter = text
        }
    }
    var mediaTypeFilter by rememberSaveable { mutableStateOf(FavoriteMediaTypeFilter.ALL) }
    var sortOrder by rememberSaveable { mutableStateOf(FavoriteSortOrder.NEWEST) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var folderToDelete by remember { mutableStateOf<String?>(null) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showFolderSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val folders = remember(vm.customFolders) {
        listOf<String?>(null) + vm.customFolders.sortedBy { it.lowercase() }
    }
    var pendingFolder by remember { mutableStateOf<String?>(null) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { folders.size })
    val folderTabController = rememberTabPagerController(pagerState)

    LaunchedEffect(folders, pendingFolder) {
        val target = pendingFolder ?: return@LaunchedEffect
        val idx = folders.indexOf(target)
        if (idx >= 0) {
            pendingFolder = null
            folderTabController.select(idx)
        }
    }

    LaunchedEffect(pagerState.isScrollInProgress) {
        if (pagerState.isScrollInProgress) {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }

    fun getFolderMediaList(folder: String?): List<RemoteMedia> {
        var list = vm.favoritesList.asSequence()

        if (folder != null) {
            list = list.filter {
                vm.getMediaFolder(it) == folder
            }
        }

        when (mediaTypeFilter) {
            FavoriteMediaTypeFilter.ALL -> {}
            FavoriteMediaTypeFilter.IMAGES -> {
                list = list.filter { !it.isVideo && !it.isGif }
            }
            FavoriteMediaTypeFilter.GIFS -> {
                list = list.filter { it.isGif }
            }
            FavoriteMediaTypeFilter.VIDEOS -> {
                list = list.filter { it.isVideo }
            }
        }

        val trimmed = appliedFilter.trim().lowercase()
        if (trimmed.isNotBlank()) {
            val tokens = trimmed.split(FAV_WHITESPACE_REGEX).filter { it.isNotBlank() }
            val excluded = tokens.filter { it.length > 1 && it.startsWith("-") }.map { it.drop(1) }
            val included = tokens.filterNot { it.startsWith("-") }
            list = list.filter { media ->
                included.all { token ->
                    media.tagList.any { it.contains(token, ignoreCase = true) } ||
                        media.source.contains(token, ignoreCase = true)
                } && excluded.none { token ->
                    media.tagList.any { it.equals(token, ignoreCase = true) }
                }
            }
        }

        return when (sortOrder) {
            FavoriteSortOrder.NEWEST -> list.toList()
            FavoriteSortOrder.OLDEST -> list.toList().asReversed()
        }
    }

    if (showFolderSheet) {
        val folderCounts = remember(vm.favoritesList, vm.favoriteFolders) {
            vm.favoritesList.groupingBy { vm.getMediaFolder(it) }.eachCount()
        }
        FolderPickerSheet(
            folders = folders,
            selectedIndex = folderTabController.selectedPage,
            countFor = { folder ->
                if (folder == null) vm.favoritesList.size
                else folderCounts[folder] ?: 0
            },
            lang = lang,
            onSelect = { index ->
                folderTabController.select(index)
                showFolderSheet = false
            },
            onCreate = {
                showFolderSheet = false
                showCreateFolderDialog = true
            },
            onDelete = { folder ->
                showFolderSheet = false
                folderToDelete = folder
            },
            onDismiss = { showFolderSheet = false }
        )
    }

    if (showFilterSheet) {
        val activeFolder = folders.getOrNull(folderTabController.selectedPage)
        val activeFolderItems = remember(vm.favoritesList, if (activeFolder == null) null else vm.favoriteFolders, activeFolder) {
            if (activeFolder == null) vm.favoritesList
            else vm.favoritesList.filter { vm.getMediaFolder(it) == activeFolder }
        }
        val (imagesCount, gifsCount, videosCount) = remember(activeFolderItems) {
            var images = 0
            var gifs = 0
            var videos = 0
            for (item in activeFolderItems) {
                when {
                    item.isVideo -> videos++
                    item.isGif -> gifs++
                    else -> images++
                }
            }
            Triple(images, gifs, videos)
        }
        FavoritesFilterBottomSheet(
            currentSort = sortOrder,
            currentType = mediaTypeFilter,
            allCount = activeFolderItems.size,
            imagesCount = imagesCount,
            gifsCount = gifsCount,
            videosCount = videosCount,
            lang = lang,
            onSortSelected = { sortOrder = it },
            onTypeSelected = { mediaTypeFilter = it },
            onClearAll = {
                vm.clearFavorites()
                showFilterSheet = false
            },
            onDismiss = { showFilterSheet = false }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                })
            }
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = Strings.navFavorites(lang),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                if (vm.favoritesList.isNotEmpty() || vm.customFolders.isNotEmpty()) {
                    val currentFolder = folders.getOrNull(folderTabController.selectedPage)
                    FilledTonalButton(
                        onClick = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            showFolderSheet = true
                        },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(start = 12.dp, end = 8.dp),
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .widthIn(max = 200.dp)
                    ) {
                        Icon(
                            imageVector = if (currentFolder == null) Icons.Rounded.FolderSpecial else Icons.Rounded.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = currentFolder ?: Strings.allFavoritesFolder(lang),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        if (vm.favoritesList.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = ShapeTokens.ConnectedStart,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 18.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (filterTextState.text.isEmpty()) {
                                Text(
                                    text = Strings.favSearchHint(lang),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            BasicTextField(
                                state = filterTextState,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                onKeyboardAction = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        AnimatedVisibility(
                            visible = filterTextState.text.isNotEmpty(),
                            enter = fadeIn(Motion.effectsDefault()) + scaleIn(Motion.spatialDefault()),
                            exit = fadeOut(Motion.effectsFast()) + scaleOut()
                        ) {
                            IconButton(
                                shapes = IconButtonDefaults.shapes(),
                                onClick = { filterTextState.clearText() }
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = Strings.clearBtn(lang),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                val activeFilterCount = (if (sortOrder != FavoriteSortOrder.NEWEST) 1 else 0) +
                    (if (mediaTypeFilter != FavoriteMediaTypeFilter.ALL) 1 else 0)
                val filterInteraction = remember { MutableInteractionSource() }
                val filterPressed by filterInteraction.collectIsPressedAsState()
                val filterOuter by animateDpAsState(if (filterPressed) 12.dp else 28.dp, Motion.spatialFast(), label = "filterOuter")
                Surface(
                    onClick = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        showFilterSheet = true
                    },
                    shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = filterOuter, bottomEnd = filterOuter),
                    color = if (activeFilterCount > 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (activeFilterCount > 0) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    interactionSource = filterInteraction,
                    modifier = Modifier.size(width = 64.dp, height = 56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        BadgedBox(
                            badge = {
                                if (activeFilterCount > 0) {
                                    Badge { Text("$activeFilterCount") }
                                }
                            }
                        ) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = Strings.filtersButton(lang),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            if (appliedFilter.isNotBlank()) {
                val currentFolder = folders.getOrNull(folderTabController.selectedPage)
                val folderKey = if (currentFolder == null) null else vm.favoriteFolders
                val currentCount = remember(vm.favoritesList, appliedFilter, mediaTypeFilter, currentFolder, folderKey) {
                    getFolderMediaList(currentFolder).size
                }
                Surface(
                    shape = ShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.FilterList,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = Strings.favFoundCount(currentCount, lang),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(
                            onClick = { filterTextState.clearText() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(
                                Strings.clearBtn(lang),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(4.dp))
            }
        }

        folderToDelete?.let { targetFolder ->
            DeleteFolderBottomSheet(
                folderName = targetFolder,
                lang = lang,
                onConfirm = {
                    val deleteIdx = folders.indexOf(targetFolder)
                    val current = folderTabController.selectedPage
                    folderToDelete = null
                    when {
                        current == deleteIdx -> {
                            scope.launch {
                                try {
                                    pagerState.scrollToPage(0)
                                } finally {
                                    vm.removeCustomFolder(targetFolder)
                                }
                            }
                        }
                        deleteIdx in 1 until current -> {
                            vm.removeCustomFolder(targetFolder)
                            scope.launch { pagerState.scrollToPage((current - 1).coerceAtLeast(0)) }
                        }
                        else -> vm.removeCustomFolder(targetFolder)
                    }
                },
                onDismiss = { folderToDelete = null }
            )
        }

        if (showCreateFolderDialog) {
            CreateFolderBottomSheet(
                lang = lang,
                existingNames = vm.customFolders,
                onConfirm = { name ->
                    vm.addCustomFolder(name)
                    pendingFolder = name
                },
                onDismiss = { showCreateFolderDialog = false }
            )
        }

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize().tabTransition(folderTabController),
            key = { page -> if (page == 0) "all" else folders.getOrNull(page)?.let { "folder:$it" } ?: "missing:$page" }
        ) { page ->
            val currentFolder = folders.getOrNull(page)
            val folderKey = if (currentFolder == null) null else vm.favoriteFolders
            val pageList = remember(vm.favoritesList, appliedFilter, mediaTypeFilter, sortOrder, currentFolder, folderKey) {
                getFolderMediaList(currentFolder)
            }
            val pageGridState = rememberLazyStaggeredGridState()
            LaunchedEffect(pageGridState.isScrollInProgress) {
                if (pageGridState.isScrollInProgress) {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                }
            }

            if (vm.favoritesList.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(92.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(46.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(
                            Strings.favoritesEmptyTitle(lang),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(24.dp))
                        Button(
                            onClick = onNavigateToExplore,
                            shapes = ButtonDefaults.shapes(shape = ShapeTokens.LargeIncreased, pressedShape = ButtonDefaults.pressedShape),
                            modifier = Modifier
                        ) {
                            Icon(Icons.Rounded.Explore, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(Strings.goToExplore(lang), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (pageList.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    ) {
                        if (currentFolder != null && appliedFilter.isBlank() && mediaTypeFilter == FavoriteMediaTypeFilter.ALL) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(80.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(40.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Text(
                                Strings.tr(lang, "This collection is empty", "В этой коллекции пока ничего нет", "このコレクションは空です", "此收藏夹为空", "이 컬렉션은 비어 있습니다", "هذه المجموعة فارغة"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(20.dp))
                            OutlinedButton(
                                onClick = {
                                    folderTabController.select(0)
                                },
                                shapes = ButtonDefaults.shapes(shape = ShapeTokens.LargeIncreased, pressedShape = ButtonDefaults.pressedShape),
                                modifier = Modifier
                            ) {
                                Icon(Icons.Rounded.FolderSpecial, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(Strings.allFavoritesFolder(lang), fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.size(76.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.SearchOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(38.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Text(
                                Strings.nothingFound(lang),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(12.dp))
                            FilledTonalButton(
                                onClick = {
                                    filterTextState.clearText()
                                    mediaTypeFilter = FavoriteMediaTypeFilter.ALL
                                },
                                shapes = ButtonDefaults.shapes(shape = ShapeTokens.LargeIncreased, pressedShape = ButtonDefaults.pressedShape),
                                modifier = Modifier
                            ) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(Strings.clearBtn(lang), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            } else {
                val gridCells = when (vm.gridColumnsCount) {
                    1 -> StaggeredGridCells.Fixed(adaptiveColumns(1))
                    2 -> StaggeredGridCells.Fixed(adaptiveColumns(2))
                    3 -> StaggeredGridCells.Fixed(adaptiveColumns(3))
                    else -> StaggeredGridCells.Adaptive(minSize = 175.dp)
                }
                LazyVerticalStaggeredGrid(
                    state = pageGridState,
                    columns = gridCells,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 86.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalItemSpacing = 8.dp,
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = pageList,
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
                        val mediaFolder = remember(media.id, media.mediaKey, vm.favoriteFolders) {
                            vm.getMediaFolder(media)
                        }
                        FavoriteCard(
                            media = media,
                            aspectRatio = ratio,
                            quality = vm.effectiveImageQuality,
                            folder = mediaFolder,
                            lang = lang,
                            modifier = Modifier.edgeReveal(pageGridState, media.mediaKey),
                            onRemove = {
                                vm.toggleFavorite(media)
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val result = snackbarHostState.showSnackbar(
                                        message = Strings.favoriteRemoved(lang),
                                        actionLabel = Strings.undoBtn(lang),
                                        withDismissAction = true,
                                        duration = SnackbarDuration.Short
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        vm.restoreFavorite(media)
                                    }
                                }
                            },
                            onClick = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                vm.openFullscreen(pageList, index)
                            }
                        )
                    }
                }
            }
        }
    }
    FlatSnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = 84.dp, start = 12.dp, end = 12.dp)
    )
    }
}
