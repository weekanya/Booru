@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app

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
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.ui.components.FlatSnackbarHost
import com.booru.app.core.ui.components.FloatingTab
import com.booru.app.core.ui.components.FloatingTabToolbar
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
import com.booru.app.feature.shell.BooruApp
import com.booru.app.feature.shell.GalleryViewModel
import com.booru.app.feature.viewer.MediaDetailSheet
import kotlinx.coroutines.launch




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
        vm.markForegrounded()
        vm.markSessionUnlocked(SystemClock.elapsedRealtime())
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

