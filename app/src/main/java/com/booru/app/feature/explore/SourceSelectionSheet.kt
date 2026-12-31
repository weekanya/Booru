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
import com.booru.app.core.ui.components.ExpressiveSheetHeader
import com.booru.app.core.ui.components.LocalWindowWidthClass
import com.booru.app.core.ui.components.MorphShape
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.SegmentedSectionHeader
import com.booru.app.core.ui.components.SheetMotion
import com.booru.app.core.ui.components.WindowWidthClass
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.core.ui.theme.rememberExpandedSheetState
import com.booru.app.feature.shell.GalleryViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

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

internal fun sourceIcon(src: String): ImageVector = when (src) {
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
