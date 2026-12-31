@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.feature.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.withResumed
import com.booru.app.appVersionName
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.ui.components.FlatSnackbarHost
import com.booru.app.core.ui.components.FloatingTab
import com.booru.app.core.ui.components.FloatingTabToolbar
import com.booru.app.core.ui.components.LocalMessageRouter
import com.booru.app.core.ui.components.LocalShowMessage
import com.booru.app.core.ui.components.LocalWindowWidthClass
import com.booru.app.core.ui.components.MarkdownText
import com.booru.app.core.ui.components.MessageRouter
import com.booru.app.core.ui.components.MorphShape
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.SheetMotion
import com.booru.app.core.ui.components.SheetSnackbarHost
import com.booru.app.core.ui.components.WindowWidthClass
import com.booru.app.core.ui.components.pressMorphShape
import com.booru.app.core.ui.theme.BooruTheme
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.core.ui.theme.rememberExpandedSheetState
import com.booru.app.feature.explore.ExploreScreen
import com.booru.app.feature.favorites.FavoritesScreen
import com.booru.app.feature.offline.OfflinePostsScreen
import com.booru.app.feature.settings.SettingsScreen
import com.booru.app.feature.shell.GalleryViewModel
import com.booru.app.feature.viewer.MediaDetailSheet
import kotlinx.coroutines.launch

private enum class UpdateStage { Available, Downloading, Ready, Failed }

internal fun versionLabel(version: String): String =
    if (version.startsWith("v", ignoreCase = true)) version else "v$version"

@Composable
internal fun ExpressiveBadge(
    polygon: androidx.graphics.shapes.RoundedPolygon,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 88.dp
) {
    var from by remember { mutableStateOf(polygon) }
    var to by remember { mutableStateOf(polygon) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(polygon) {
        if (polygon !== to) {
            from = to
            to = polygon
            progress.snapTo(0f)
            progress.animateTo(1f, Motion.spatialDefault())
        }
    }
    val morph = remember(from, to) { androidx.graphics.shapes.Morph(from, to) }
    val idleSpin = androidx.compose.animation.core.rememberInfiniteTransition(label = "badgeSpin")
    val badgeTurn by idleSpin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(16000, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "badgeTurn"
    )
    val container by animateColorAsState(containerColor, Motion.effectsDefault(), label = "badgeContainer")
    val content by animateColorAsState(contentColor, Motion.effectsDefault(), label = "badgeContent")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = badgeTurn }
                .background(container, com.booru.app.core.ui.components.MorphShape(morph, progress.value.coerceIn(0f, 1f)))
        )
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (fadeIn(Motion.effectsDefault()) + scaleIn(Motion.spatialFast(), initialScale = 0.6f))
                    .togetherWith(fadeOut(Motion.effectsFast()) + scaleOut(Motion.effectsFast(), targetScale = 0.6f))
            },
            label = "badgeIcon"
        ) { target ->
            Icon(target, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.4f))
        }
    }
}

@Composable
private fun VersionTransition(current: String?, latest: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (current != null) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    text = versionLabel(current),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Text(
                text = versionLabel(latest),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun UpdateStatusCard(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = ShapeTokens.ExtraLarge,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = contentColor.copy(alpha = 0.12f),
                contentColor = contentColor,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.8f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateProgressCard(vm: GalleryViewModel, lang: AppLanguage) {
    val progress by animateFloatAsState(
        targetValue = vm.updateDownloadProgress.coerceIn(0f, 1f),
        animationSpec = Motion.effectsDefault(),
        label = "updateProgress"
    )
    val sizeText = vm.updateDownloadProgressText.substringAfter("(", "").substringBefore(")")
    Surface(
        shape = ShapeTokens.ExtraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = Strings.downloadingUpdate(lang),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (sizeText.isNotBlank()) {
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = "${(vm.updateDownloadProgress * 100).toInt()}%",
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(16.dp))
            LinearWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }
    }
}

@Composable
private fun ReleaseNotesCard(notes: String, lang: AppLanguage) {
    Surface(
        shape = ShapeTokens.ExtraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.NewReleases,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Strings.whatsNewTitle(lang),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp)
            ) {
                com.booru.app.core.ui.components.MarkdownText(markdown = notes)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdateBottomSheet(
    info: com.booru.app.feature.update.AppUpdateInfo,
    vm: GalleryViewModel,
    lang: AppLanguage,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isDownloading by rememberUpdatedState(vm.isDownloadingUpdate)
    val sheetState = rememberExpandedSheetState(
        confirmValueChange = { it != SheetValue.Hidden || !isDownloading }
    )
    val scope = rememberCoroutineScope()
    val showMessage = LocalShowMessage.current
    val currentVersion = remember(context) { context.appVersionName() }
    val stage = when {
        vm.isDownloadingUpdate -> UpdateStage.Downloading
        vm.downloadedApkFile != null -> UpdateStage.Ready
        vm.updateDownloadError != null -> UpdateStage.Failed
        else -> UpdateStage.Available
    }
    val close: () -> Unit = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } }
    val scheme = MaterialTheme.colorScheme

    SheetMotion {
        ModalBottomSheet(
            onDismissRequest = {
                if (!vm.isDownloadingUpdate) {
                    onDismiss()
                }
            },
            sheetState = sheetState,
            containerColor = scheme.surfaceContainerLow,
            shape = ShapeTokens.ExtraLargeTop
        ) {
            Box {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (stage) {
                        UpdateStage.Available -> ExpressiveBadge(MaterialShapes.Cookie9Sided, Icons.Rounded.SystemUpdate, scheme.primaryContainer, scheme.onPrimaryContainer)
                        UpdateStage.Downloading -> ExpressiveBadge(MaterialShapes.SoftBurst, Icons.Rounded.Download, scheme.secondaryContainer, scheme.onSecondaryContainer)
                        UpdateStage.Ready -> ExpressiveBadge(MaterialShapes.Sunny, Icons.Rounded.DownloadDone, scheme.tertiaryContainer, scheme.onTertiaryContainer)
                        UpdateStage.Failed -> ExpressiveBadge(MaterialShapes.Clover4Leaf, Icons.Rounded.ErrorOutline, scheme.errorContainer, scheme.onErrorContainer)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = Strings.updateHeadline(lang),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    VersionTransition(current = currentVersion, latest = info.latestVersion)
                    Spacer(Modifier.height(24.dp))

                    AnimatedContent(
                        targetState = stage,
                        transitionSpec = {
                            (fadeIn(Motion.effectsDefault()) + scaleIn(Motion.spatialFast(), initialScale = 0.96f))
                                .togetherWith(fadeOut(Motion.effectsFast()))
                                .using(SizeTransform(clip = false) { _, _ -> Motion.spatialDefault() })
                        },
                        label = "updateStatus"
                    ) { target ->
                        when (target) {
                            UpdateStage.Downloading -> UpdateProgressCard(vm, lang)
                            UpdateStage.Ready -> UpdateStatusCard(
                                icon = Icons.Rounded.DownloadDone,
                                title = Strings.updateReadyToInstall(lang),
                                subtitle = null,
                                containerColor = scheme.tertiaryContainer,
                                contentColor = scheme.onTertiaryContainer
                            )
                            UpdateStage.Failed -> UpdateStatusCard(
                                icon = Icons.Rounded.ErrorOutline,
                                title = Strings.updateDownloadFailed(lang),
                                subtitle = vm.updateDownloadError,
                                containerColor = scheme.errorContainer,
                                contentColor = scheme.onErrorContainer
                            )
                            UpdateStage.Available -> Spacer(Modifier.fillMaxWidth())
                        }
                    }

                    if (info.releaseNotes.isNotBlank()) {
                        ReleaseNotesCard(info.releaseNotes, lang)
                    }

                    Spacer(Modifier.height(24.dp))

                    AnimatedContent(
                        targetState = stage,
                        transitionSpec = {
                            fadeIn(Motion.effectsDefault())
                                .togetherWith(fadeOut(Motion.effectsFast()))
                                .using(SizeTransform(clip = false) { _, _ -> Motion.spatialDefault() })
                        },
                        label = "updateActions"
                    ) { target ->
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            when (target) {
                                UpdateStage.Available -> UpdatePrimaryButton(
                                    text = Strings.updateButton(lang),
                                    icon = Icons.Rounded.SystemUpdate,
                                    onClick = { vm.downloadUpdate(context, info) }
                                )
                                UpdateStage.Downloading -> OutlinedButton(
                                    onClick = {
                                        vm.cancelUpdateDownload()
                                        close()
                                    },
                                    shapes = ButtonDefaults.shapes(),
                                    border = BorderStroke(1.dp, scheme.error),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
                                    contentPadding = ButtonDefaults.MediumContentPadding,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = ButtonDefaults.MediumContainerHeight)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                                    Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
                                    Text(Strings.cancelBtn(lang), style = MaterialTheme.typography.titleMedium)
                                }
                                UpdateStage.Ready -> {
                                    UpdatePrimaryButton(
                                        text = Strings.installUpdate(lang),
                                        icon = Icons.Rounded.InstallMobile,
                                        onClick = { vm.downloadedApkFile?.let { vm.installApk(context, it) } }
                                    )
                                }
                                UpdateStage.Failed -> {
                                    UpdatePrimaryButton(
                                        text = Strings.updateButton(lang),
                                        icon = Icons.Rounded.Refresh,
                                        onClick = { vm.downloadUpdate(context, info) }
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            val candidateUrl = info.apkDownloadUrl ?: info.releaseUrl
                                            val targetUrl = if (
                                                com.booru.app.feature.update.UpdateChecker.isTrustedApkUrl(candidateUrl) ||
                                                com.booru.app.feature.update.UpdateChecker.isTrustedReleaseUrl(candidateUrl)
                                            ) {
                                                candidateUrl
                                            } else {
                                                "https://github.com/weekanya/Booru/releases/latest"
                                            }
                                            val opened = runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, targetUrl.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            }.isSuccess
                                            if (opened) {
                                                scope.launch { sheetState.hide() }.invokeOnCompletion { vm.dismissUpdate() }
                                            } else {
                                                showMessage(Strings.noBrowserFound(lang))
                                            }
                                        },
                                        shapes = ButtonDefaults.shapes(),
                                        contentPadding = ButtonDefaults.MediumContentPadding,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = ButtonDefaults.MediumContainerHeight)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                                        Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
                                        Text(Strings.openInBrowser(lang), style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }

                            if (target != UpdateStage.Downloading) {
                                Spacer(Modifier.height(4.dp))
                                if (target == UpdateStage.Ready) {
                                    UpdateSecondaryActions(
                                        leadingText = Strings.downloadAgain(lang),
                                        leadingIcon = Icons.Rounded.Refresh,
                                        onLeading = {
                                            vm.deleteDownloadedApk()
                                            vm.downloadUpdate(context, info)
                                        },
                                        trailingText = Strings.closeBtn(lang),
                                        onTrailing = close
                                    )
                                } else {
                                    UpdateSecondaryActions(
                                        leadingText = Strings.dontRemindAgain(lang),
                                        leadingIcon = Icons.Rounded.NotificationsOff,
                                        onLeading = {
                                            scope.launch { sheetState.hide() }.invokeOnCompletion {
                                                vm.ignoreUpdate(info.latestVersion)
                                            }
                                        },
                                        trailingText = Strings.closeBtn(lang),
                                        onTrailing = close
                                    )
                                }
                            }
                        }
                    }
                }
                SheetSnackbarHost(Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
private fun UpdatePrimaryButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        contentPadding = ButtonDefaults.MediumContentPadding,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ButtonDefaults.MediumContainerHeight)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
        Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun UpdateSecondaryActions(
    leadingText: String,
    leadingIcon: ImageVector,
    onLeading: () -> Unit,
    trailingText: String,
    onTrailing: () -> Unit
) {
    val colors = ButtonDefaults.filledTonalButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
    ) {
        FilledTonalButton(
            onClick = onLeading,
            shapes = ButtonDefaults.shapes(
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                pressedShape = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp, topEnd = 4.dp, bottomEnd = 4.dp)
            ),
            colors = colors,
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                leadingText,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        FilledTonalButton(
            onClick = onTrailing,
            shapes = ButtonDefaults.shapes(
                shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp),
                pressedShape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp)
            ),
            colors = colors,
            contentPadding = PaddingValues(horizontal = 20.dp),
            modifier = Modifier
                .widthIn(min = 96.dp)
                .fillMaxHeight()
        ) {
            Text(trailingText, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
