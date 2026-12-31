@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.core.ui.components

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
import com.booru.app.feature.shell.GalleryViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun HeartBurstOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
    liked: Boolean = true,
    onAnimationEnd: () -> Unit = {}
) {
    if (!visible) return
    val heartScale = remember { Animatable(0f) }
    val heartAlpha = remember { Animatable(1f) }
    val heartLift = remember { Animatable(0f) }
    val ringScale = remember { Animatable(0.5f) }
    val ringAlpha = remember { Animatable(0.55f) }
    val tilt = remember { (-14..14).random().toFloat() }
    val ringColor = MaterialTheme.colorScheme.primary
    val latestOnAnimationEnd by rememberUpdatedState(onAnimationEnd)
    LaunchedEffect(visible, liked) {
        heartScale.snapTo(0f)
        heartAlpha.snapTo(1f)
        heartLift.snapTo(0f)
        if (!liked) {
            ringAlpha.snapTo(0f)
            heartScale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 700f))
            kotlinx.coroutines.delay(160)
            launch { heartLift.animateTo(44f, tween(320, easing = Motion.EmphasizedAccelerate)) }
            launch { heartScale.animateTo(0.7f, tween(320, easing = Motion.EmphasizedAccelerate)) }
            heartAlpha.animateTo(0f, tween(320, easing = Motion.EmphasizedAccelerate))
            latestOnAnimationEnd()
            return@LaunchedEffect
        }
        ringScale.snapTo(0.5f)
        ringAlpha.snapTo(0.55f)
        launch {
            ringScale.animateTo(1.9f, tween(420, easing = Motion.EmphasizedDecelerate))
        }
        launch {
            ringAlpha.animateTo(0f, tween(420, easing = LinearOutSlowInEasing))
        }
        heartScale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 520f))
        kotlinx.coroutines.delay(140)
        launch { heartLift.animateTo(-36f, tween(300, easing = Motion.EmphasizedAccelerate)) }
        launch { heartScale.animateTo(1.18f, tween(300, easing = Motion.EmphasizedAccelerate)) }
        heartAlpha.animateTo(0f, tween(300, easing = Motion.EmphasizedAccelerate))
        latestOnAnimationEnd()
    }
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .graphicsLayer {
                    scaleX = ringScale.value
                    scaleY = ringScale.value
                    alpha = ringAlpha.value
                }
                .border(3.dp, ringColor, CircleShape)
        )
        Icon(
            imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.HeartBroken,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(76.dp)
                .graphicsLayer {
                    scaleX = heartScale.value
                    scaleY = heartScale.value
                    alpha = heartAlpha.value
                    rotationZ = tilt * (1f - heartScale.value.coerceIn(0f, 1f) * 0.6f)
                    translationY = heartLift.value.dp.toPx()
                }
        )
    }
}
