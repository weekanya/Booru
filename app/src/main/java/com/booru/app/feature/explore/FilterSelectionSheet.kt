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
import com.booru.app.core.model.Rating
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.model.SortOrder
import com.booru.app.core.preferences.ImageQuality
import com.booru.app.core.tags.TagCategory
import com.booru.app.core.tags.TagClassifier
import com.booru.app.core.ui.components.ExpressiveSheetHeader
import com.booru.app.core.ui.components.FilterOptionButton
import com.booru.app.core.ui.components.FilterSectionIcon
import com.booru.app.core.ui.components.GroupPosition
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.SheetMotion
import com.booru.app.core.ui.components.SheetResetButton
import com.booru.app.core.ui.components.groupPosition
import com.booru.app.core.ui.components.toggleShapes
import com.booru.app.core.ui.theme.ExpressiveSlider
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.core.ui.theme.ToggleGroupColors
import com.booru.app.core.ui.theme.rememberExpandedSheetState
import com.booru.app.core.ui.theme.segmentedListShape
import com.booru.app.feature.shell.GalleryViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterSelectionBottomSheet(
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
