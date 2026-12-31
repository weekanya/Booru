@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.feature.viewer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.network.await
import com.booru.app.core.tags.TagCategory
import com.booru.app.core.tags.TagClassifier
import com.booru.app.feature.shell.GalleryViewModel
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun rememberViewerList(source: List<RemoteMedia>): androidx.compose.runtime.snapshots.SnapshotStateList<RemoteMedia> {
    val list = remember { mutableStateListOf<RemoteMedia>().apply { addAll(source.distinctBy { it.mediaKey }) } }
    LaunchedEffect(source) {
        val known = list.mapTo(HashSet()) { it.mediaKey }
        val sameFeed = source.any { it.mediaKey in known }
        if (sameFeed) {
            val added = source.filter { known.add(it.mediaKey) }
            if (added.isNotEmpty()) list.addAll(added)
        }
    }
    return list
}

@Composable
internal fun rememberRestingPage(state: androidx.compose.foundation.pager.PagerState): Int {
    var resting by remember(state) { mutableIntStateOf(state.currentPage) }
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow {
            if (!state.isScrollInProgress && abs(state.currentPageOffsetFraction) < 0.001f) state.currentPage else null
        }.collect { page -> if (page != null) resting = page }
    }
    return resting
}

@Composable
internal fun rememberPageReady(state: androidx.compose.foundation.pager.PagerState, page: Int): Boolean {
    var ready by remember(state, page) {
        mutableStateOf(androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { !state.isScrollInProgress })
    }
    if (!ready) {
        LaunchedEffect(state, page) {
            androidx.compose.runtime.snapshotFlow {
                !state.isScrollInProgress || abs(state.currentPage + state.currentPageOffsetFraction - page) < 1f
            }.first { it }
            ready = true
        }
    }
    return ready
}

@Composable
internal fun Modifier.viewerSwipe(state: androidx.compose.foundation.pager.PagerState, enabled: Boolean): Modifier {
    val scope = rememberCoroutineScope()
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val flingThreshold = with(androidx.compose.ui.platform.LocalDensity.current) { 400.dp.toPx() }
    val view = androidx.compose.ui.platform.LocalView.current
    val frameNanos = remember(view) { (1_000_000_000f / (view.display?.refreshRate?.takeIf { it > 0f } ?: 60f)).toLong() }
    val latestEnabled by rememberUpdatedState(enabled)
    return pointerInput(state, rtl, flingThreshold, frameNanos) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!latestEnabled) return@awaitEachGesture
            var overSlop = 0f
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                if (latestEnabled) {
                    change.consume()
                    overSlop = over
                }
            } ?: return@awaitEachGesture
            if (!latestEnabled) return@awaitEachGesture
            val direction = if (rtl) 1f else -1f
            val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            tracker.addPosition(start.uptimeMillis, start.position)
            val deltas = kotlinx.coroutines.channels.Channel<Float>(kotlinx.coroutines.channels.Channel.UNLIMITED)
            val release = kotlinx.coroutines.CompletableDeferred<Float>()
            val startPage = state.currentPage
            scope.launch(Dispatchers.Main.immediate) {
                state.scroll(androidx.compose.foundation.MutatePriority.UserInput) {
                    for (delta in deltas) scrollBy(delta)
                    val velocity = release.await()
                    val position = state.currentPage + state.currentPageOffsetFraction
                    val target = when {
                        velocity > flingThreshold -> kotlin.math.floor(position).toInt() + 1
                        velocity < -flingThreshold -> kotlin.math.ceil(position).toInt() - 1
                        position - startPage > 0.2f -> startPage + 1
                        position - startPage < -0.2f -> startPage - 1
                        else -> startPage
                    }.coerceIn(startPage - 1, startPage + 1).coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
                    val pageExtent = (state.layoutInfo.pageSize + state.layoutInfo.pageSpacing).toFloat()
                    val distance = (target - position) * pageExtent
                    if (abs(distance) < 0.5f) {
                        scrollBy(distance)
                        return@scroll
                    }
                    var travelled = 0f
                    androidx.compose.animation.core.AnimationState(
                        initialValue = 0f,
                        initialVelocity = velocity,
                        lastFrameTimeNanos = System.nanoTime() - frameNanos
                    ).animateTo(
                        targetValue = distance,
                        animationSpec = spring(
                            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium,
                            visibilityThreshold = 1f
                        ),
                        sequentialAnimation = true
                    ) {
                        val next = if (distance > 0f) value.coerceAtMost(distance) else value.coerceAtLeast(distance)
                        this@scroll.scrollBy(next - travelled)
                        travelled = next
                        if (next == distance) cancelAnimation()
                    }
                    if (travelled != distance) scrollBy(distance - travelled)
                }
            }
            var finalVelocity = 0f
            try {
                if (overSlop != 0f) deltas.trySend(direction * overSlop)
                val completed = horizontalDrag(start.id) { change ->
                    if (!latestEnabled) return@horizontalDrag
                    tracker.addPosition(change.uptimeMillis, change.position)
                    val dx = change.position.x - change.previousPosition.x
                    if (dx != 0f) deltas.trySend(direction * dx)
                    change.consume()
                }
                finalVelocity = if (completed && latestEnabled) direction * tracker.calculateVelocity().x else 0f
            } finally {
                release.complete(finalVelocity)
                deltas.close()
            }
        }
    }
}
