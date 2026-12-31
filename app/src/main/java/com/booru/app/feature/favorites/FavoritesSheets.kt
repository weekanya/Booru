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
import com.booru.app.core.ui.components.AnimatedConfirmDeleteButton
import com.booru.app.core.ui.components.ExpressiveSheetHeader
import com.booru.app.core.ui.components.FilterOptionButton
import com.booru.app.core.ui.components.FilterSectionIcon
import com.booru.app.core.ui.components.GroupPosition
import com.booru.app.core.ui.components.KeyboardSheetEffects
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.SheetMotion
import com.booru.app.core.ui.components.SheetResetButton
import com.booru.app.core.ui.components.groupPosition
import com.booru.app.core.ui.components.rememberKeyboardSheetState
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.core.ui.theme.rememberExpandedSheetState
import com.booru.app.core.ui.theme.segmentedListShape
import com.booru.app.feature.shell.GalleryViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderPickerSheet(
    folders: List<String?>,
    selectedIndex: Int,
    countFor: (String?) -> Int,
    lang: AppLanguage,
    onSelect: (Int) -> Unit,
    onCreate: () -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val closeThen: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            scope.launch { sheetState.hide() }.invokeOnCompletion { action() }
        }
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
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp)
            ) {
                ExpressiveSheetHeader(
                    icon = Icons.Rounded.FolderOpen,
                    title = Strings.tr(lang, "Folders", "Папки", "フォルダ", "文件夹", "폴더", "المجلدات"),
                    polygon = MaterialShapes.Clover4Leaf,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    action = {
                        FilledTonalButton(
                            onClick = { closeThen(onCreate) },
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(Strings.newFolder(lang), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                )

                Column(
                    modifier = Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    folders.forEachIndexed { index, folder ->
                        val selected = index == selectedIndex
                        val outer = 20.dp
                        val inner = 4.dp
                        val shape = when {
                            folders.size == 1 -> RoundedCornerShape(outer)
                            index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
                            index == folders.lastIndex -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
                            else -> RoundedCornerShape(inner)
                        }
                        Surface(
                            onClick = { closeThen { onSelect(index) } },
                            shape = shape,
                            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when {
                                        selected -> Icons.Rounded.Check
                                        folder == null -> Icons.Rounded.FolderSpecial
                                        else -> Icons.Rounded.Folder
                                    },
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    text = folder ?: Strings.allFavoritesFolder(lang),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = countFor(folder).toString(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                if (folder != null) {
                                    IconButton(
                                        onClick = { closeThen { onDelete(folder) } },
                                        shapes = IconButtonDefaults.shapes()
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = Strings.tr(lang, "Delete folder", "Удалить папку", "フォルダを削除", "删除文件夹", "폴더 삭제", "حذف المجلد"),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                } else {
                                    Spacer(Modifier.width(48.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavoritesFilterBottomSheet(
    currentSort: FavoriteSortOrder,
    currentType: FavoriteMediaTypeFilter,
    allCount: Int,
    imagesCount: Int,
    gifsCount: Int,
    videosCount: Int,
    lang: AppLanguage,
    onSortSelected: (FavoriteSortOrder) -> Unit,
    onTypeSelected: (FavoriteMediaTypeFilter) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    val scope = rememberCoroutineScope()
    var draftSort by remember { mutableStateOf(currentSort) }
    var draftType by remember { mutableStateOf(currentType) }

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
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                ExpressiveSheetHeader(
                    icon = Icons.Rounded.Tune,
                    title = Strings.tr(lang, "Sort & Filters", "Сортировка и фильтры", "並べ替えとフィルター", "排序与筛选", "정렬 및 필터", "الترتيب والفلاتر"),
                    polygon = MaterialShapes.Cookie6Sided,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    action = {
                        SheetResetButton(
                            enabled = draftSort != FavoriteSortOrder.NEWEST || draftType != FavoriteMediaTypeFilter.ALL,
                            contentDescription = Strings.resetFilters(lang)
                        ) {
                            draftSort = FavoriteSortOrder.NEWEST
                            draftType = FavoriteMediaTypeFilter.ALL
                        }
                    }
                )
    
                Surface(
                    shape = segmentedListShape(0, 2),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            FilterSectionIcon(Icons.AutoMirrored.Rounded.Sort)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = Strings.favSortTitle(lang),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
    
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                        ) {
                            val sortOptions = listOf(
                                Triple(FavoriteSortOrder.NEWEST, Strings.favSortNewest(lang), Icons.Rounded.Schedule),
                                Triple(FavoriteSortOrder.OLDEST, Strings.favSortOldest(lang), Icons.Rounded.History)
                            )
                            sortOptions.forEachIndexed { orderIndex, (order, label, icon) ->
                                FilterOptionButton(
                                    selected = draftSort == order,
                                    onClick = { draftSort = order },
                                    position = groupPosition(orderIndex, sortOptions.size),
                                    label = label,
                                    icon = icon,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
    
                Spacer(Modifier.height(2.dp))
    
                Surface(
                    shape = segmentedListShape(1, 2),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            FilterSectionIcon(Icons.Rounded.Category)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = Strings.contentTypeTitle(lang),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
    
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                        ) {
                            FilterOptionButton(
                                selected = draftType == FavoriteMediaTypeFilter.ALL,
                                position = GroupPosition.Leading,
                                onClick = { draftType = FavoriteMediaTypeFilter.ALL },
                                label = "${Strings.favFilterAll(lang)} ($allCount)",
                                modifier = Modifier.weight(1f)
                            )
                            FilterOptionButton(
                                selected = draftType == FavoriteMediaTypeFilter.IMAGES,
                                position = GroupPosition.Trailing,
                                onClick = { draftType = FavoriteMediaTypeFilter.IMAGES },
                                label = "${Strings.favFilterImages(lang)} ($imagesCount)",
                                icon = Icons.Rounded.Image,
                                modifier = Modifier.weight(1f)
                            )
                        }
    
                        Spacer(Modifier.height(8.dp))
    
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                        ) {
                            FilterOptionButton(
                                selected = draftType == FavoriteMediaTypeFilter.GIFS,
                                position = GroupPosition.Leading,
                                onClick = { draftType = FavoriteMediaTypeFilter.GIFS },
                                label = "${Strings.favFilterGifs(lang)} ($gifsCount)",
                                icon = Icons.Rounded.Gif,
                                modifier = Modifier.weight(1f)
                            )
                            FilterOptionButton(
                                selected = draftType == FavoriteMediaTypeFilter.VIDEOS,
                                position = GroupPosition.Trailing,
                                onClick = { draftType = FavoriteMediaTypeFilter.VIDEOS },
                                label = "${Strings.favFilterVideos(lang)} ($videosCount)",
                                icon = Icons.Rounded.Videocam,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
    
                Spacer(Modifier.height(14.dp))
    
                var closing by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (!closing) {
                                closing = true
                                onSortSelected(draftSort)
                                onTypeSelected(draftType)
                                scope.launch {
                                    try {
                                        sheetState.hide()
                                    } finally {
                                        onDismiss()
                                    }
                                }
                            }
                        },
                        shape = ShapeTokens.ConnectedStart,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                    ) {
                        Icon(Icons.Rounded.Done, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = Strings.applyFilters(lang),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    AnimatedConfirmDeleteButton(
                        onConfirmed = {
                            if (!closing) {
                                closing = true
                                scope.launch {
                                    try {
                                        sheetState.hide()
                                    } finally {
                                        onClearAll()
                                    }
                                }
                            }
                        },
                        lang = lang,
                        initialIcon = Icons.Rounded.DeleteSweep,
                        initialText = Strings.tr(lang, "Clear all", "Очистить", "すべて消去", "全部清除", "모두 지우기", "مسح الكل"),
                        confirmText = Strings.confirmDeleteAction(lang),
                        height = 56.dp,
                        contentPadding = 18.dp,
                        idleContainerColor = MaterialTheme.colorScheme.errorContainer,
                        idleContentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = ShapeTokens.ConnectedEnd
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreateFolderBottomSheet(
    lang: AppLanguage,
    existingNames: Set<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val keyboardSheet = rememberKeyboardSheetState()
    val sheetState = keyboardSheet.state
    val scope = rememberCoroutineScope()
    val folderNameState = rememberTextFieldState()
    var submitted by remember { mutableStateOf(false) }
    val trimmedName = folderNameState.text.toString().trim()
    val reserved = remember(lang) { setOf("all", "все", Strings.allFavoritesFolder(lang).lowercase()) }
    val isDuplicate = !submitted && trimmedName.isNotEmpty() &&
        (existingNames.any { it.equals(trimmedName, ignoreCase = true) } || trimmedName.lowercase() in reserved)
    val canCreate = trimmedName.isNotEmpty() && !isDuplicate
    val submit: () -> Unit = {
        if (canCreate && !submitted) {
            submitted = true
            onConfirm(trimmedName)
            scope.launch { keyboardSheet.hide() }.invokeOnCompletion { onDismiss() }
        }
    }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { sheetState.currentValue }
            .first { it == androidx.compose.material3.SheetValue.Expanded }
        delay(60)
        try {
            focusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    SheetMotion {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = ShapeTokens.ExtraLargeTop
        ) {
            KeyboardSheetEffects(keyboardSheet, onDismiss = onDismiss)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                ExpressiveSheetHeader(
                    icon = Icons.Rounded.CreateNewFolder,
                    title = Strings.newFolder(lang),
                    polygon = MaterialShapes.Puffy,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )

                val fieldColor by animateColorAsState(
                    targetValue = if (isDuplicate) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    animationSpec = Motion.effectsDefault(),
                    label = "folderFieldColor"
                )
                val createCorner by animateDpAsState(
                    targetValue = if (canCreate) 28.dp else 8.dp,
                    animationSpec = Motion.spatialDefault(),
                    label = "folderCreateCorner"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Surface(
                        shape = ShapeTokens.ConnectedStart,
                        color = fieldColor,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 18.dp, end = 6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = if (isDuplicate) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (folderNameState.text.isEmpty()) {
                                    Text(
                                        text = Strings.folderNamePlaceholder(lang),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                BasicTextField(
                                    state = folderNameState,
                                    inputTransformation = InputTransformation.maxLengthTrim(40),
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = if (isDuplicate) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    onKeyboardAction = { submit() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                )
                            }
                            AnimatedVisibility(
                                visible = folderNameState.text.isNotEmpty(),
                                enter = fadeIn(Motion.effectsDefault()) + scaleIn(Motion.spatialFast()),
                                exit = fadeOut(Motion.effectsFast()) + scaleOut(Motion.spatialFast())
                            ) {
                                IconButton(onClick = { folderNameState.clearText() }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = Strings.tr(lang, "Clear", "Очистить", "クリア", "清除", "지우기", "مسح"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    FilledIconButton(
                        onClick = submit,
                        enabled = canCreate,
                        shape = RoundedCornerShape(topStart = createCorner, bottomStart = createCorner, topEnd = 28.dp, bottomEnd = 28.dp),
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = Strings.create(lang), modifier = Modifier.size(24.dp))
                    }
                }

                AnimatedVisibility(
                    visible = isDuplicate,
                    enter = fadeIn(Motion.effectsDefault()) + expandVertically(Motion.spatialDefault()),
                    exit = fadeOut(Motion.effectsFast()) + shrinkVertically(Motion.spatialDefault())
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 18.dp, top = 8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = Strings.folderNameExists(lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeleteFolderBottomSheet(
    folderName: String,
    lang: AppLanguage,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    val scope = rememberCoroutineScope()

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
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp)
            ) {
                ExpressiveSheetHeader(
                    icon = Icons.Rounded.DeleteOutline,
                    title = Strings.tr(lang, "Delete collection?", "Удалить коллекцию?", "コレクションを削除しますか？", "删除此收藏夹？", "컬렉션을 삭제할까요?", "حذف المجموعة؟"),
                    polygon = MaterialShapes.Burst,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    subtitle = folderName
                )
    
                Spacer(Modifier.height(8.dp))
    
                var closing by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (!closing) {
                                closing = true
                                scope.launch {
                                    try {
                                        sheetState.hide()
                                    } finally {
                                        onDismiss()
                                    }
                                }
                            }
                        },
                        shapes = ButtonDefaults.shapes(shape = ShapeTokens.Large, pressedShape = ButtonDefaults.pressedShape),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(Strings.cancelBtn(lang))
                    }
    
                    Button(
                        onClick = {
                            if (!closing) {
                                closing = true
                                scope.launch {
                                    try {
                                        sheetState.hide()
                                    } finally {
                                        onConfirm()
                                        onDismiss()
                                    }
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shapes = ButtonDefaults.shapes(shape = ShapeTokens.Large, pressedShape = ButtonDefaults.pressedShape),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(Strings.tr(lang, "Delete", "Удалить", "削除", "删除", "삭제", "حذف"))
                    }
                }
            }
        }
    }
}
