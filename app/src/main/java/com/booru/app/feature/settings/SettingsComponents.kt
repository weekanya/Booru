@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.feature.settings

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.booru.app.R
import com.booru.app.appVersionName
import com.booru.app.core.booru.BooruRepository
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.model.BooruEngine
import com.booru.app.core.model.CustomBooruSource
import com.booru.app.core.model.sanitizeBooruBaseUrl
import com.booru.app.core.preferences.ImageQuality
import com.booru.app.core.ui.components.ExpressiveSheetHeader
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.TabPagerController
import com.booru.app.core.ui.components.groupPosition
import com.booru.app.core.ui.components.readableContentWidth
import com.booru.app.core.ui.components.toggleShapes
import com.booru.app.core.ui.theme.AppPalette
import com.booru.app.core.ui.theme.paletteColorScheme
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.core.ui.theme.ToggleGroupColors
import com.booru.app.core.ui.theme.localizedTitle
import com.booru.app.feature.shell.GalleryViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun SettingsTabBar(
    titles: List<String>,
    icons: List<ImageVector>,
    controller: TabPagerController
) {
    val selectedIndex = controller.selectedPage
    ToggleGroupColors {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .readableContentWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            titles.forEachIndexed { index, title ->
                val selected = selectedIndex == index
                ToggleButton(
                    checked = selected,
                    onCheckedChange = { controller.select(index) },
                    shapes = groupPosition(index, titles.size).toggleShapes(),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .semantics { role = Role.Tab }
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = icons[index],
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PaletteTile(
    palette: AppPalette,
    lang: AppLanguage,
    isDark: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scheme = remember(palette, isDark) { paletteColorScheme(context, palette, isDark) }
    val corner by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (selected) 20.dp else 32.dp,
        animationSpec = Motion.spatialDefault(),
        label = "paletteCorner"
    )
    val ringColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = Motion.effectsDefault(),
        label = "paletteRing"
    )
    val checkScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = Motion.spatialFast(),
        label = "paletteCheck"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(ShapeTokens.Large)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(64.dp)
                .border(BorderStroke(2.dp, ringColor), RoundedCornerShape(corner))
                .padding(5.dp)
                .clip(RoundedCornerShape(corner - 3.dp))
                .background(scheme.surfaceContainerHighest)
        ) {
            ThemeSwatch(
                primary = scheme.primary,
                secondary = scheme.secondary,
                tertiary = scheme.tertiary,
                modifier = Modifier.size(40.dp)
            )
            Surface(
                shape = CircleShape,
                color = scheme.primary,
                contentColor = scheme.onPrimary,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = checkScale
                        scaleY = checkScale
                        alpha = checkScale.coerceIn(0f, 1f)
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = palette.localizedTitle(lang),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

@Composable
internal fun ThemeSwatch(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(modifier = modifier.clip(CircleShape)) {
        drawArc(color = primary, startAngle = 180f, sweepAngle = 180f, useCenter = true)
        drawArc(color = secondary, startAngle = 90f, sweepAngle = 90f, useCenter = true)
        drawArc(color = tertiary, startAngle = 0f, sweepAngle = 90f, useCenter = true)
    }
}

internal fun feedSourceIcon(source: String): ImageVector = when (source) {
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
internal fun SettingIconBadge(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = ShapeTokens.Medium,
        color = containerColor,
        modifier = Modifier.size(40.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 10.dp)
    )
}

@Composable
internal fun SettingsGroupCard(
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = ShapeTokens.ExtraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier.fillMaxWidth(),
        content = content
    )
}

@Composable
internal fun SettingRowItem(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .heightIn(min = 76.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            SettingIconBadge(
                icon = icon,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        } else if (onClick != null) {
            Spacer(Modifier.width(12.dp))
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
internal fun SettingSwitchItem(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isDangerous: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = {
                    haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onCheckedChange(it)
                }
            )
            .heightIn(min = 76.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            SettingIconBadge(
                icon = icon,
                containerColor = if (isDangerous && checked) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (isDangerous && checked) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Switch(
            checked = checked,
            onCheckedChange = null,
            thumbContent = if (checked) {
                {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize)
                    )
                }
            } else null,
            colors = if (isDangerous) {
                SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onError,
                    checkedTrackColor = MaterialTheme.colorScheme.error
                )
            } else {
                SwitchDefaults.colors()
            }
        )
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 76.dp, end = 20.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    )
}


internal fun gridCorners(index: Int, count: Int): BooleanArray {
    val rows = (count + 1) / 2
    val row = index / 2
    val col = index % 2
    val rowSize = minOf(2, count - row * 2)
    return booleanArrayOf(
        row == 0 && col == 0,
        row == 0 && col == rowSize - 1,
        row == rows - 1 && col == 0,
        row == rows - 1 && col == rowSize - 1
    )
}

@Composable
internal fun ChoiceGrid(
    count: Int,
    content: @Composable (index: Int, corners: BooleanArray, modifier: Modifier) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        (0 until count).chunked(2).forEach { rowIndices ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                rowIndices.forEach { i -> content(i, gridCorners(i, count), Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun ChoiceGridTile(
    title: String,
    supporting: String?,
    selected: Boolean,
    corners: BooleanArray,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: @Composable (selected: Boolean) -> Unit
) {
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = Motion.effectsDefault(),
        label = "gridTileColor"
    )
    val badgeColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        animationSpec = Motion.effectsDefault(),
        label = "gridTileBadge"
    )
    @Composable
    fun corner(outer: Boolean, label: String): androidx.compose.ui.unit.Dp {
        val v by androidx.compose.animation.core.animateDpAsState(
            targetValue = if (selected) 28.dp else if (outer) 24.dp else 6.dp,
            animationSpec = Motion.spatialDefault(),
            label = label
        )
        return v
    }
    val shape = RoundedCornerShape(
        topStart = corner(corners[0], "gTS"),
        topEnd = corner(corners[1], "gTE"),
        bottomStart = corner(corners[2], "gBS"),
        bottomEnd = corner(corners[3], "gBE")
    )
    Surface(onClick = onClick, shape = shape, color = container, modifier = modifier.height(60.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp, end = 12.dp)) {
            Surface(shape = CircleShape, color = badgeColor, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) { badge(selected) }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (supporting != null) {
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.labelSmall,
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
                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun BlacklistTagChip(
    tag: String,
    lang: AppLanguage,
    animateEnter: Boolean = false,
    onRemove: () -> Unit
) {
    val visibleState = remember {
        MutableTransitionState(!animateEnter).apply {
            targetState = true
        }
    }
    val coroutineScope = rememberCoroutineScope()
    var removalPending by remember { mutableStateOf(false) }
    val latestOnRemove by rememberUpdatedState(onRemove)
    DisposableEffect(Unit) {
        onDispose {
            if (removalPending) {
                removalPending = false
                latestOnRemove()
            }
        }
    }

    AnimatedVisibility(
        visibleState = visibleState,
        enter = fadeIn(Motion.effectsDefault()) + scaleIn(
            initialScale = 0.85f,
            animationSpec = Motion.effectsDefault()
        ),
        exit = fadeOut(Motion.effectsFast()) + scaleOut(
            targetScale = 0.8f,
            animationSpec = Motion.effectsDefault()
        ) + shrinkHorizontally(
            animationSpec = Motion.effectsDefault()
        )
    ) {
        Surface(
            shape = ShapeTokens.Small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "#",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = tag,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (visibleState.targetState && !removalPending) {
                                removalPending = true
                                visibleState.targetState = false
                                coroutineScope.launch {
                                    delay(180)
                                    if (removalPending) {
                                        removalPending = false
                                        latestOnRemove()
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = Strings.tr(lang, "Remove", "Удалить", "削除", "移除", "삭제", "إزالة"),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

internal val BLACKLIST_SPLIT_REGEX = Regex("[\\s,]+")

internal fun android.content.Context.openUrlSafely(url: String, lang: AppLanguage, showMessage: (String) -> Unit) {
    val opened = runCatching {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
    }.isSuccess
    if (!opened) showMessage(Strings.noBrowserFound(lang))
}

@Composable
internal fun SheetHeader(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    polygon: androidx.graphics.shapes.RoundedPolygon = MaterialShapes.Cookie9Sided
) {
    ExpressiveSheetHeader(
        icon = icon,
        title = title,
        subtitle = subtitle,
        polygon = polygon,
        containerColor = containerColor,
        contentColor = contentColor
    )
}

@Composable
internal fun GroupedField(
    lang: AppLanguage,
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    shape: androidx.compose.ui.graphics.Shape,
    placeholder: String? = null,
    error: String? = null,
    secret: Boolean = false,
    keyboardType: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text
) {
    var reveal by remember { mutableStateOf(false) }
    val colors = TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        errorContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        errorIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        focusedLeadingIconColor = MaterialTheme.colorScheme.primary,
        unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (secret) {
        val secretState = rememberTextFieldState(value)
        val currentValue by rememberUpdatedState(value)
        val currentOnValueChange by rememberUpdatedState(onValueChange)
        LaunchedEffect(value) {
            if (secretState.text.toString() != value) {
                secretState.setTextAndPlaceCursorAtEnd(value)
            }
        }
        LaunchedEffect(secretState) {
            snapshotFlow { secretState.text.toString() }.collect { text ->
                if (text != currentValue) currentOnValueChange(text)
            }
        }
        SecureTextField(
            state = secretState,
            label = { Text(label) },
            placeholder = placeholder?.let { p -> { Text(p) } },
            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                IconButton(onClick = { reveal = !reveal }) {
                    Icon(
                        if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (reveal) {
                            Strings.tr(lang, "Hide", "Скрыть", "隠す", "隐藏", "숨기기", "إخفاء")
                        } else {
                            Strings.tr(lang, "Show", "Показать", "表示", "显示", "표시", "إظهار")
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            },
            isError = error != null,
            supportingText = error?.let { msg -> { Text(msg) } },
            textObfuscationMode = if (reveal) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            keyboardOptions = KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                autoCorrectEnabled = false
            ),
            shape = shape,
            colors = colors,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp)
        )
    } else {
        TextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = placeholder?.let { p -> { Text(p) } },
            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = if (value.isNotEmpty()) {
                {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = Strings.tr(lang, "Clear", "Очистить", "クリア", "清除", "지우기", "مسح"), modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                null
            },
            isError = error != null,
            supportingText = error?.let { msg -> { Text(msg) } },
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                autoCorrectEnabled = if (keyboardType == androidx.compose.ui.text.input.KeyboardType.Uri) false else null
            ),
            singleLine = true,
            shape = shape,
            colors = colors,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp)
        )
    }
}


internal fun qualityAutoLabel(lang: AppLanguage) =
    Strings.tr(lang, "Auto", "Авто", "自動", "自动", "자동", "تلقائي")
