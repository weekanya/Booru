@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app

import android.content.Context
import android.app.Activity
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.SizeTransform
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.foundation.selection.selectable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.booru.app.data.AppLanguage
import com.booru.app.ui.pressMorphShape
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.withResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import com.booru.app.data.Strings
import kotlinx.coroutines.launch
import com.booru.app.ui.BooruTheme
import com.booru.app.ui.ExploreScreen
import com.booru.app.ui.FavoritesScreen
import com.booru.app.ui.MediaDetailSheet
import com.booru.app.ui.Motion
import com.booru.app.ui.OfflinePostsScreen
import com.booru.app.ui.SettingsScreen
import com.booru.app.ui.SheetMotion
import com.booru.app.ui.rememberExpandedSheetState
import com.booru.app.ui.ShapeTokens
import com.booru.app.ui.LocalWindowWidthClass
import com.booru.app.ui.WindowWidthClass
import com.booru.app.ui.FloatingTab
import com.booru.app.ui.FloatingTabToolbar
import com.booru.app.ui.LocalShowMessage
import com.booru.app.ui.LocalMessageRouter
import com.booru.app.ui.MessageRouter
import com.booru.app.ui.FlatSnackbarHost
import com.booru.app.ui.SheetSnackbarHost

internal fun Context.isDeviceLockConfigured(): Boolean =
    getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true

internal fun Context.isDeviceAuthenticationAvailable(): Boolean {
    if (isDeviceLockConfigured()) return true
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    val manager = getSystemService(BiometricManager::class.java) ?: return false
    return manager.canAuthenticate(
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
    ) == BiometricManager.BIOMETRIC_SUCCESS
}

class MainActivity : ComponentActivity() {
    private val isAppLocked = mutableStateOf(false)
    private var activeSignal: CancellationSignal? = null
    private val vm by lazy { ViewModelProvider(this)[GalleryViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        super.onCreate(savedInstanceState)
        isAppLocked.value = vm.biometricLockEnabled && !vm.hasUnlockedSession
        setContent {
            BooruApp(
                vm = vm,
                isAppLocked = isAppLocked.value,
                onUnlockRequest = { promptBiometric() },
                onLockNeeded = {
                    if (!vm.hasUnlockedSession) {
                        isAppLocked.value = true
                    }
                }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        if (vm.biometricLockEnabled) {
            val timeoutMs = vm.biometricLockTimeoutMin * 60 * 1000L
            val elapsed = SystemClock.elapsedRealtime() - vm.lastBackgroundAt
            val leftApp = vm.isBackgrounded && elapsed >= timeoutMs
            if (!vm.hasUnlockedSession || leftApp) {
                vm.markSessionLocked()
                isAppLocked.value = true
            }
        }
        if (!isAppLocked.value) {
            vm.markForegrounded()
        }
    }

    override fun onStop() {
        super.onStop()
        activeSignal?.cancel()
        activeSignal = null
        if (!isChangingConfigurations) {
            vm.markBackgrounded(SystemClock.elapsedRealtime())
        }
    }

    override fun onDestroy() {
        activeSignal?.cancel()
        activeSignal = null
        super.onDestroy()
    }

    private fun unlock() {
        activeSignal = null
        isAppLocked.value = false
        vm.markSessionUnlocked(SystemClock.elapsedRealtime())
        vm.markForegrounded()
    }

    private fun promptBiometric() {
        if (!vm.biometricLockEnabled) {
            unlock()
            return
        }
        if (!isDeviceAuthenticationAvailable()) {
            vm.setBiometricLock(false)
            unlock()
            Toast.makeText(this, Strings.biometricUnavailable(vm.language), Toast.LENGTH_LONG).show()
            return
        }
        if (activeSignal != null) return
        try {
            val builder = BiometricPrompt.Builder(this)
                .setTitle(Strings.biometricLockTitle(vm.language))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val manager = getSystemService(BiometricManager::class.java)
                val strongAndCred = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                val authenticators = if (manager?.canAuthenticate(strongAndCred) == BiometricManager.BIOMETRIC_SUCCESS) {
                    strongAndCred
                } else {
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                }
                builder.setAllowedAuthenticators(authenticators)
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }
            val prompt = builder.build()
            val signal = CancellationSignal()
            activeSignal = signal
            prompt.authenticate(
                signal,
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        if (isDestroyed || isFinishing) return
                        unlock()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (activeSignal === signal) activeSignal = null
                        if (isDestroyed || isFinishing) return
                        when (errorCode) {
                            BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT,
                            BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS,
                            BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL -> {
                                if (!isDeviceAuthenticationAvailable()) {
                                    vm.setBiometricLock(false)
                                    unlock()
                                }
                            }
                            BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE,
                            BiometricPrompt.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED,
                            BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT,
                            BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT -> {
                                Toast.makeText(
                                    this@MainActivity,
                                    errString?.toString()?.takeIf { it.isNotBlank() } ?: Strings.biometricUnavailable(vm.language),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
            )
        } catch (e: Exception) {
            activeSignal = null
            Toast.makeText(this, Strings.biometricUnavailable(vm.language), Toast.LENGTH_LONG).show()
        }
    }
}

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
        com.booru.app.ui.LocalAppLanguage provides lang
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
            val currentVersion = remember {
                runCatching { checkContext.packageManager.getPackageInfo(checkContext.packageName, 0).versionName }.getOrNull()
            }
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

private enum class UpdateStage { Available, Downloading, Ready, Failed }

private fun versionLabel(version: String): String =
    if (version.startsWith("v", ignoreCase = true)) version else "v$version"

@Composable
private fun ExpressiveBadge(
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
                .background(container, com.booru.app.ui.MorphShape(morph, progress.value.coerceIn(0f, 1f)))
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
                com.booru.app.ui.MarkdownText(markdown = notes)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateBottomSheet(
    info: com.booru.app.data.AppUpdateInfo,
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
    val currentVersion = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    }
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
                                                com.booru.app.data.UpdateChecker.isTrustedApkUrl(candidateUrl) ||
                                                com.booru.app.data.UpdateChecker.isTrustedReleaseUrl(candidateUrl)
                                            ) {
                                                candidateUrl
                                            } else {
                                                "https://github.com/weekanya/Booru/releases/latest"
                                            }
                                            val opened = runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
