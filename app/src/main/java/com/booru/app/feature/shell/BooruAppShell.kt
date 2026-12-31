@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.feature.shell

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
import com.booru.app.core.ui.components.LocalAppLanguage
import com.booru.app.core.ui.components.LocalMessageRouter
import com.booru.app.core.ui.components.LocalShowMessage
import com.booru.app.core.ui.components.LocalWindowWidthClass
import com.booru.app.core.ui.components.MessageRouter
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
import com.booru.app.feature.update.ExpressiveBadge
import com.booru.app.feature.update.UpdateBottomSheet
import com.booru.app.feature.update.versionLabel
import com.booru.app.feature.viewer.MediaDetailSheet
import com.booru.app.isDeviceAuthenticationAvailable
import com.booru.app.isDeviceLockConfigured
import kotlinx.coroutines.launch

private data class NavItemData(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val badgeCount: Int = 0
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BooruApp(
    vm: GalleryViewModel = viewModel(),
    isAppLocked: Boolean = false,
    onUnlockRequest: () -> Unit = {},
    onLockNeeded: () -> Unit = {}
) {
    val lang = vm.language
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabStateHolder = rememberSaveableStateHolder()

    LaunchedEffect(vm.biometricLockEnabled) {
        if (vm.biometricLockEnabled) {
            onLockNeeded()
        }
    }

    if (!vm.lockStateLoaded) {
        BooruTheme(themeMode = vm.themeMode, palette = vm.palette) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {}
        }
        return
    }

    if (isAppLocked || (vm.biometricLockEnabled && !vm.hasUnlockedSession)) {
        val context = LocalContext.current
        BackHandler(enabled = true) {
            (context as? Activity)?.finish()
        }
        val lockLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
        val latestOnUnlockRequest by rememberUpdatedState(onUnlockRequest)
        DisposableEffect(lockLifecycle) {
            if (lockLifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                latestOnUnlockRequest()
            }
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    latestOnUnlockRequest()
                }
            }
            lockLifecycle.addObserver(observer)
            onDispose { lockLifecycle.removeObserver(observer) }
        }
        BooruTheme(
            themeMode = vm.themeMode,
            palette = vm.palette
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .padding(horizontal = 32.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    ExpressiveBadge(
                        polygon = MaterialShapes.Cookie9Sided,
                        icon = Icons.Rounded.Lock,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        size = 128.dp
                    )
                    Spacer(Modifier.height(32.dp))
                    Text(
                        text = Strings.appLocked(lang),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(40.dp))
                    Button(
                        onClick = onUnlockRequest,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = ButtonDefaults.MediumContentPadding,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 320.dp)
                            .heightIn(min = ButtonDefaults.MediumContainerHeight)
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                        Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
                        Text(Strings.unlockApp(lang), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        return
    }

    val navItems = remember(vm.favoritesList.size, lang) {
        listOf(
            NavItemData(Strings.navExplore(lang), Icons.Rounded.Explore, Icons.Rounded.Explore),
            NavItemData(Strings.navFavorites(lang), Icons.Rounded.FavoriteBorder, Icons.Rounded.Favorite, badgeCount = vm.favoritesList.size),
            NavItemData(Strings.navSettings(lang), Icons.Rounded.Settings, Icons.Rounded.Settings)
        )
    }

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val appSnackbarHostState = remember { SnackbarHostState() }
    val messageScope = rememberCoroutineScope()
    val messageRouter = remember(appSnackbarHostState, messageScope) {
        MessageRouter { message ->
            messageScope.launch {
                appSnackbarHostState.currentSnackbarData?.dismiss()
                appSnackbarHostState.showSnackbar(message)
            }
        }
    }
    val showMessage: (String) -> Unit = remember(messageRouter) { { message -> messageRouter.show(message) } }
    LaunchedEffect(messageRouter) {
        vm.messages.collect { messageRouter.show(it) }
    }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }

    BackHandler(enabled = vm.fullscreenState == null) {
        if (selectedTab != 0) {
            selectedTab = 0
        } else if (vm.query.isNotBlank()) {
            vm.search(vm.source, "", vm.safeMode)
        } else {
            val now = System.currentTimeMillis()
            if (now - lastBackPressTime < 2000L) {
                (context as? Activity)?.finish()
            } else {
                lastBackPressTime = now
                showMessage(Strings.pressBackAgainToExit(lang))
            }
        }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 0) {
            vm.refreshFeedIfNeeded()
        }
    }

    val layoutDirection = if (lang == AppLanguage.ARABIC) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalShowMessage provides showMessage,
        LocalMessageRouter provides messageRouter,
        com.booru.app.core.ui.components.LocalAppLanguage provides lang
    ) {
        BooruTheme(
            themeMode = vm.themeMode,
            palette = vm.palette
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val widthClass = WindowWidthClass.fromWidth(maxWidth)
                    val onNavSelect: (Int) -> Unit = { index ->
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        if (selectedTab == index) {
                            if (index == 0) vm.scrollToTop()
                        } else {
                            selectedTab = index
                        }
                    }
                    val state = vm.fullscreenState

                    val mainContent = @Composable {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .displayCutoutPadding()
                                .statusBarsPadding()
                        ) {
                            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                            Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                            val visitedTabs = remember { mutableStateListOf(selectedTab) }
                            LaunchedEffect(selectedTab) {
                                if (selectedTab !in visitedTabs) visitedTabs.add(selectedTab)
                            }
                            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                            val inertBackOwner = remember(lifecycleOwner) {
                                object : androidx.activity.OnBackPressedDispatcherOwner {
                                    override val lifecycle get() = lifecycleOwner.lifecycle
                                    override val onBackPressedDispatcher = androidx.activity.OnBackPressedDispatcher()
                                }
                            }
                            val activeBackOwner = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
                            Box(modifier = Modifier.fillMaxSize()) {
                                for (tab in 0..2) {
                                    if (tab !in visitedTabs) continue
                                    key(tab) {
                                    val isCurrent = tab == selectedTab
                                    val visibility by animateFloatAsState(
                                        targetValue = if (isCurrent) 1f else 0f,
                                        animationSpec = tween(
                                            durationMillis = if (isCurrent) Motion.FADE_THROUGH_IN_MS else Motion.FADE_THROUGH_OUT_MS,
                                            delayMillis = if (isCurrent) Motion.FADE_THROUGH_OUT_MS else 0,
                                            easing = if (isCurrent) Motion.EmphasizedDecelerate else Motion.EmphasizedAccelerate
                                        ),
                                        label = "tabVisibility$tab"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .zIndex(if (isCurrent) 1f else 0f)
                                            .then(if (!isCurrent) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier)
                                            .graphicsLayer {
                                                alpha = visibility
                                                val scale = 0.96f + 0.04f * visibility
                                                scaleX = scale
                                                scaleY = scale
                                            }
                                    ) {
                                        CompositionLocalProvider(
                                            androidx.activity.compose.LocalOnBackPressedDispatcherOwner provides
                                                (if (isCurrent) activeBackOwner ?: inertBackOwner else inertBackOwner)
                                        ) {
                                            Surface(
                                                modifier = Modifier.fillMaxSize(),
                                                color = MaterialTheme.colorScheme.surface
                                            ) {
                                                tabStateHolder.SaveableStateProvider(tab) {
                                                when (tab) {
                                                    0 -> ExploreScreen(
                                                        vm = vm,
                                                        isActive = isCurrent,
                                                        onNavigateToSettings = { selectedTab = 2 }
                                                    )
                                                    1 -> FavoritesScreen(
                                                        vm = vm,
                                                        onNavigateToExplore = { selectedTab = 0 }
                                                    )
                                                    2 -> SettingsScreen(
                                                        vm = vm
                                                    )
                                                }
                                                }
                                            }
                                        }
                                    }
                                    }
                                }
                            }

                            }
                            }
                            }

                            if (widthClass.usesNavigationRail) {
                                FloatingTabToolbar(
                                    tabs = navItems.map { FloatingTab(it.label, it.icon, it.selectedIcon, it.badgeCount) },
                                    selected = selectedTab,
                                    onSelect = onNavSelect,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(bottom = 12.dp)
                                )
                            } else {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(horizontal = 24.dp, vertical = 12.dp)
                                        .height(64.dp)
                                        .widthIn(max = 480.dp)
                                        .fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        navItems.forEachIndexed { index, item ->
                                            val isSelected = selectedTab == index
                                            val containerColor by animateColorAsState(
                                                targetValue = if (isSelected)
                                                    MaterialTheme.colorScheme.primaryContainer
                                                else
                                                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0f),
                                                animationSpec = Motion.effectsDefault(),
                                                label = "navItemBg"
                                            )
                                            val contentColor by animateColorAsState(
                                                targetValue = if (isSelected)
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                else
                                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                                animationSpec = Motion.effectsDefault(),
                                                label = "navItemColor"
                                            )

                                            val navPress = remember { MutableInteractionSource() }
                                            val navShape = pressMorphShape(navPress, pressedFraction = 0.3f)
                                            Surface(
                                                shape = navShape,
                                                color = containerColor,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .clip(navShape)
                                                    .selectable(
                                                        selected = isSelected,
                                                        interactionSource = navPress,
                                                        indication = ripple(),
                                                        role = Role.Tab,
                                                        onClick = {
                                                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                            if (selectedTab == index) {
                                                                if (index == 0) {
                                                                    vm.scrollToTop()
                                                                }
                                                            } else {
                                                                selectedTab = index
                                                            }
                                                        }
                                                    )
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(horizontal = 4.dp),
                                                    horizontalArrangement = Arrangement.Center,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    val iconView = @Composable {
                                                        Crossfade(
                                                            targetState = isSelected,
                                                            animationSpec = Motion.effectsDefault(),
                                                            label = "navIconFade"
                                                        ) { sel ->
                                                            Icon(
                                                                imageVector = if (sel) item.selectedIcon else item.icon,
                                                                contentDescription = if (isSelected) null else item.label,
                                                                tint = contentColor,
                                                                modifier = Modifier.size(22.dp)
                                                            )
                                                        }
                                                    }

                                                    if (item.badgeCount > 0) {
                                                        BadgedBox(
                                                            badge = {
                                                                Badge(
                                                                    containerColor = MaterialTheme.colorScheme.primary,
                                                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                                                ) {
                                                                    Text(if (item.badgeCount > 99) "99+" else "${item.badgeCount}")
                                                                }
                                                            }
                                                        ) {
                                                            iconView()
                                                        }
                                                    } else {
                                                        iconView()
                                                    }

                                                    AnimatedVisibility(
                                                        visible = isSelected,
                                                        enter = fadeIn(animationSpec = Motion.effectsDefault()) + expandHorizontally(
                                                            animationSpec = Motion.spatialFast(),
                                                            expandFrom = Alignment.Start
                                                        ),
                                                        exit = fadeOut(animationSpec = Motion.effectsFast()) + shrinkHorizontally(
                                                            animationSpec = Motion.spatialFast(),
                                                            shrinkTowards = Alignment.Start
                                                        )
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Spacer(Modifier.width(6.dp))
                                                            Text(
                                                                text = item.label,
                                                                style = MaterialTheme.typography.labelLarge,
                                                                fontWeight = FontWeight.Bold,
                                                                color = contentColor,
                                                                maxLines = 1
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            }
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        mainContent()
                        AnimatedVisibility(
                            visible = vm.showOfflinePosts,
                            enter = fadeIn(Motion.effectsDefault()) + androidx.compose.animation.slideInVertically(Motion.spatialDefault()) { it / 6 },
                            exit = fadeOut(Motion.effectsDefault()) + androidx.compose.animation.slideOutVertically(Motion.spatialDefault()) { it / 6 }
                        ) {
                            OfflinePostsScreen(vm = vm, lang = lang, onClose = { vm.closeOfflinePosts() })
                        }
                        if (state != null) {
                            key(state.openId) {
                                MediaDetailSheet(
                                    initialIndex = state.index,
                                    mediaList = if (state.isFromResults) vm.results else state.list,
                                    vm = vm,
                                    onDismiss = { vm.closeFullscreen() },
                                    onLoadMore = if (state.isFromResults) { { vm.loadMore() } } else null,
                                    onNavigateToExplore = { selectedTab = 0 }
                                )
                            }
                        }
                    }

                    FlatSnackbarHost(
                        hostState = appSnackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 88.dp)
                    )
                }
            }

        vm.updateInfo?.let { info ->
            UpdateBottomSheet(
                info = info,
                vm = vm,
                lang = lang,
                onDismiss = { vm.dismissUpdate() }
            )
        }

        vm.manualCheckResult?.let { result ->
            val checkSheetState = rememberExpandedSheetState()
            val scope = rememberCoroutineScope()
            val upToDate = result == "UP_TO_DATE"
            val scheme = MaterialTheme.colorScheme
            val checkContext = LocalContext.current
            val currentVersion = remember(checkContext) { checkContext.appVersionName() }
            SheetMotion {
                ModalBottomSheet(
                    onDismissRequest = { vm.clearManualCheckResult() },
                    sheetState = checkSheetState,
                    containerColor = scheme.surfaceContainerLow,
                    shape = ShapeTokens.ExtraLargeTop
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ExpressiveBadge(
                            polygon = if (upToDate) MaterialShapes.Cookie9Sided else MaterialShapes.Clover4Leaf,
                            icon = if (upToDate) Icons.Rounded.Check else Icons.Rounded.ErrorOutline,
                            containerColor = if (upToDate) scheme.primaryContainer else scheme.errorContainer,
                            contentColor = if (upToDate) scheme.onPrimaryContainer else scheme.onErrorContainer
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = if (upToDate) Strings.upToDateTitle(lang) else Strings.updateCheckFailedTitle(lang),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (upToDate) Strings.upToDateDesc(lang) else Strings.updateCheckFailedDesc(lang),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (upToDate && currentVersion != null) {
                            Spacer(Modifier.height(16.dp))
                            Surface(shape = CircleShape, color = scheme.surfaceContainerHigh) {
                                Text(
                                    text = versionLabel(currentVersion),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Button(
                            onClick = {
                                scope.launch { checkSheetState.hide() }.invokeOnCompletion { vm.clearManualCheckResult() }
                            },
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = ButtonDefaults.MediumContentPadding,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ButtonDefaults.MediumContainerHeight)
                        ) {
                            Text(Strings.tr(lang, "OK", "ОК", "OK", "确定", "확인", "موافق"), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }
}
}
