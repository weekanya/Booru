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
import com.booru.app.R
import com.booru.app.core.cache.BooruVideoCache
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.tags.TagCategory
import com.booru.app.core.tags.TagClassifier
import com.booru.app.core.ui.theme.ExpressiveSlider
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.feature.offline.OfflineStore
import com.booru.app.feature.shell.GalleryViewModel
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class VideoPlaybackHandoff(
    val positionMs: Long,
    val isMuted: Boolean,
    val playbackSpeed: Float,
    val userPaused: Boolean
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BooruVideoPlayer(
    videoUrl: String,
    modifier: Modifier = Modifier,
    previewUrl: String = "",
    lang: AppLanguage = AppLanguage.ENGLISH,
    isActive: Boolean = true,
    isExternalControls: Boolean = false,
    externalShowControls: Boolean = true,
    onToggleControls: (() -> Unit)? = null,
    onFullscreen: (() -> Unit)? = null,
    allowPrefetch: Boolean = true,
    onUserInteraction: (() -> Unit)? = null,
    onSeekingChanged: ((Boolean) -> Unit)? = null,
    onPausedChanged: ((Boolean) -> Unit)? = null,
    playbackHandoff: MutableMap<String, VideoPlaybackHandoff>? = null
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val activeState = rememberUpdatedState(isActive)
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val lifecycleOwnerState = rememberUpdatedState(lifecycleOwner)
    val initialHandoff = remember(videoUrl) { playbackHandoff?.get(videoUrl) }
    var playbackError by remember(videoUrl) { mutableStateOf(false) }
    var isPlaying by remember(videoUrl) { mutableStateOf(false) }
    var userPaused by remember(videoUrl) { mutableStateOf(initialHandoff?.userPaused ?: false) }
    var isMuted by remember(videoUrl) { mutableStateOf(initialHandoff?.isMuted ?: false) }
    var isReady by remember(videoUrl) { mutableStateOf(false) }
    var internalShowControls by remember(videoUrl) { mutableStateOf(true) }
    val effectiveShowControls = if (isExternalControls) externalShowControls else internalShowControls
    var currentPosMs by remember(videoUrl) { mutableLongStateOf(initialHandoff?.positionMs ?: 0L) }
    var durationMs by remember(videoUrl) { mutableLongStateOf(0L) }
    var isSeeking by remember(videoUrl) { mutableStateOf(false) }
    var seekRatio by remember(videoUrl) { mutableFloatStateOf(0f) }
    var playbackSpeed by remember(videoUrl) { mutableFloatStateOf(initialHandoff?.playbackSpeed ?: 1f) }
    var interactionTick by remember(videoUrl) { mutableIntStateOf(0) }

    val latestOnToggleControls by rememberUpdatedState(onToggleControls)
    val latestIsExternalControls by rememberUpdatedState(isExternalControls)
    val latestOnPausedChanged by rememberUpdatedState(onPausedChanged)

    fun toggleControls() {
        if (latestIsExternalControls) {
            latestOnToggleControls?.invoke()
        } else {
            internalShowControls = !internalShowControls
        }
    }
    val latestToggleControls by rememberUpdatedState(::toggleControls)

    fun saveHandoff(player: ExoPlayer?) {
        val pos = player?.currentPosition?.coerceAtLeast(0L) ?: currentPosMs
        playbackHandoff?.set(
            videoUrl,
            VideoPlaybackHandoff(
                positionMs = pos,
                isMuted = isMuted,
                playbackSpeed = playbackSpeed,
                userPaused = userPaused
            )
        )
    }

    fun noteInteraction() {
        interactionTick++
        onUserInteraction?.invoke()
    }

    fun canPlay(): Boolean = activeState.value &&
        lifecycleOwnerState.value.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)

    val playerHolder = remember(videoUrl) { java.util.concurrent.atomic.AtomicReference<ExoPlayer?>(null) }
    val playerDisposed = remember(videoUrl) { java.util.concurrent.atomic.AtomicBoolean(false) }
    val playerViewHolder = remember(videoUrl) { java.util.concurrent.atomic.AtomicReference<PlayerView?>(null) }
    var playerState by remember(videoUrl) { mutableStateOf<ExoPlayer?>(null) }
    val exoPlayer = playerState

    LaunchedEffect(isPlaying, userPaused, isReady) {
        latestOnPausedChanged?.invoke(userPaused || (isReady && !isPlaying))
    }

    LaunchedEffect(videoUrl, isActive) {
        if (!isActive) {
            val existing = playerHolder.getAndSet(null)
            playerState = null
            playerViewHolder.get()?.player = null
            playbackError = false
            if (existing != null) {
                saveHandoff(existing)
                existing.release()
                isReady = false
                isPlaying = false
            }
            return@LaunchedEffect
        }
        if (playerHolder.get() != null || playerDisposed.get()) return@LaunchedEffect
        withFrameNanos { }
        val (offlineFile, mediaSourceFactory) = withContext(Dispatchers.IO) {
            val file = com.booru.app.feature.offline.OfflineStore.fileForUrl(videoUrl)
            val factory = if (file != null) {
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(appContext)
            } else {
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(appContext)
                    .setDataSourceFactory(
                        com.booru.app.core.cache.BooruVideoCache.playerDataSourceFactory(
                            appContext,
                            videoUrl,
                            allowCacheWrite = !allowPrefetch
                        )
                    )
            }
            file to factory
        }
        if (playerDisposed.get() || !activeState.value || playerHolder.get() != null) return@LaunchedEffect

        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                 3_000,
                 20_000,
                 250,
                 750
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val handoff = playbackHandoff?.remove(videoUrl)
        if (handoff != null) {
            isMuted = handoff.isMuted
            playbackSpeed = handoff.playbackSpeed
            userPaused = handoff.userPaused
        }
        val created = ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                val mediaItem = if (offlineFile != null) MediaItem.fromUri(android.net.Uri.fromFile(offlineFile)) else MediaItem.fromUri(videoUrl)
                setMediaItem(mediaItem)
                repeatMode = Player.REPEAT_MODE_ALL
                volume = if (isMuted) 0f else 1f
                setPlaybackSpeed(playbackSpeed)
                playWhenReady = canPlay() && !userPaused
                setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
                val resumeAt = handoff?.positionMs ?: 0L
                if (resumeAt > 0L) {
                    seekTo(resumeAt)
                    currentPosMs = resumeAt
                }
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY) {
                            isReady = true
                            playbackError = false
                            if (duration > 0L) durationMs = duration
                            if (canPlay() && !userPaused && !this@apply.isPlaying) {
                                play()
                            } else if (!canPlay() && this@apply.isPlaying) {
                                pause()
                            }
                        }
                    }
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (!playWhenReady && (
                            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY ||
                            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                        )) {
                            userPaused = true
                        }
                    }
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        playbackError = true
                        isPlaying = false
                    }
                    override fun onRenderedFirstFrame() {
                        isReady = true
                    }
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }
                })
            }
        if (playerDisposed.get() || !activeState.value || !playerHolder.compareAndSet(null, created)) {
            created.release()
            return@LaunchedEffect
        }
        playerState = created
        created.prepare()
    }

    DisposableEffect(playerHolder) {
        onDispose {
            playerDisposed.set(true)
            val player = playerHolder.getAndSet(null)
            playerState = null
            playerViewHolder.getAndSet(null)?.apply {
                this.player = null
                setOnClickListener(null)
            }
            if (player != null) {
                saveHandoff(player)
                player.release()
            }
        }
    }

    LaunchedEffect(videoUrl, isActive, allowPrefetch) {
        if (isActive && allowPrefetch &&
            withContext(Dispatchers.IO) { com.booru.app.feature.offline.OfflineStore.fileForUrl(videoUrl) } == null
        ) com.booru.app.core.cache.BooruVideoCache.prefetchParallel(appContext, videoUrl)
    }

    LaunchedEffect(playbackSpeed, exoPlayer) {
        val active = exoPlayer?.takeIf { playerHolder.get() === it } ?: return@LaunchedEffect
        active.setPlaybackSpeed(playbackSpeed)
    }

    LaunchedEffect(exoPlayer, isPlaying, isActive) {
        if (exoPlayer == null) return@LaunchedEffect
        while (isActive && isPlaying && playerHolder.get() === exoPlayer) {
            if (!isSeeking) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration
                if (dur > 0L) durationMs = dur
            }
            delay(200)
        }
        if (isActive && !isSeeking && playerHolder.get() === exoPlayer) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        }
    }

    LaunchedEffect(internalShowControls, isPlaying, isSeeking, isExternalControls, interactionTick) {
        if (!isExternalControls && internalShowControls && isPlaying && !isSeeking) {
            delay(4000)
            internalShowControls = false
        }
    }

    val latestOnSeekingChanged by rememberUpdatedState(onSeekingChanged)
    DisposableEffect(isSeeking) {
        val seeking = isSeeking
        if (seeking) latestOnSeekingChanged?.invoke(true)
        onDispose { if (seeking) latestOnSeekingChanged?.invoke(false) }
    }

    LaunchedEffect(isActive, exoPlayer, userPaused) {
        if (!isActive) return@LaunchedEffect
        val active = exoPlayer?.takeIf { playerHolder.get() === it } ?: return@LaunchedEffect
        playbackHandoff?.remove(videoUrl)?.let { handoff ->
            isMuted = handoff.isMuted
            active.volume = if (handoff.isMuted) 0f else 1f
            playbackSpeed = handoff.playbackSpeed
            active.setPlaybackSpeed(handoff.playbackSpeed)
            userPaused = handoff.userPaused
            if (abs(handoff.positionMs - active.currentPosition) > 500L) {
                active.seekTo(handoff.positionMs)
                currentPosMs = handoff.positionMs
            }
        }
        if (!userPaused && canPlay()) {
            active.playWhenReady = true
            if (active.playbackState == Player.STATE_ENDED) {
                active.seekTo(0L)
            }
            active.play()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        if (exoPlayer == null) return@DisposableEffect onDispose { }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (playerHolder.get() !== exoPlayer) return@LifecycleEventObserver
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE,
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> exoPlayer.pause()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    if (activeState.value && !userPaused) {
                        if (exoPlayer.playbackState == Player.STATE_ENDED) {
                            exoPlayer.seekTo(0L)
                        }
                        exoPlayer.play()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (previewUrl.isNotBlank() && !isReady) {
            AsyncImage(
                model = remember(previewUrl) {
                    ImageRequest.Builder(context)
                        .data(previewUrl)
                        .crossfade(200)
                        .build()
                },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }

        if (exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    val parent = android.widget.FrameLayout(ctx)
                    (android.view.LayoutInflater.from(ctx).inflate(com.booru.app.R.layout.booru_player_view, parent, false) as PlayerView).apply {
                        playerViewHolder.set(this)
                        player = playerHolder.get()
                        useController = false
                        setOnClickListener { latestToggleControls() }
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    playerViewHolder.set(view)
                    val active = playerHolder.get()
                    if (view.player !== active) view.player = active
                },
                onRelease = { view ->
                    playerViewHolder.compareAndSet(view, null)
                    view.player = null
                    view.setOnClickListener(null)
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { latestToggleControls() }
                    )
                }
        )

        if (playbackError) {
            Surface(
                shape = ShapeTokens.ExtraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                modifier = Modifier.padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = Strings.playbackError(lang),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    FilledTonalIconButton(
                        onClick = {
                            playerHolder.get()?.let { active ->
                                playbackError = false
                                active.prepare()
                                active.playWhenReady = canPlay() && !userPaused
                            }
                        },
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = Strings.tr(lang, "Retry", "Повторить", "再試行", "重试", "다시 시도", "إعادة المحاولة"))
                    }
                }
            }
        } else if (!isReady) {
            LoadingIndicator(modifier = Modifier.size(44.dp), color = MaterialTheme.colorScheme.primary)
        }

        AnimatedVisibility(
            visible = !playbackError && isReady && (effectiveShowControls || !isPlaying),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                FilledTonalIconButton(
                    onClick = {
                        noteInteraction()
                        playerHolder.get()?.let { active ->
                            val target = (active.currentPosition - 10000L).coerceAtLeast(0L)
                            active.seekTo(target)
                            currentPosMs = target
                        }
                    },
                    modifier = Modifier
                        .size(48.dp),
                    shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.6f)
                    )
                ) {
                    Icon(
                        Icons.Rounded.Replay10,
                        contentDescription = Strings.tr(lang, "Rewind 10 seconds", "Назад на 10 секунд", "10秒戻る", "后退 10 秒", "10초 뒤로", "رجوع 10 ثوانٍ"),
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }

                FilledTonalIconButton(
                    onClick = {
                        noteInteraction()
                        playerHolder.get()?.let { active ->
                            if (active.isPlaying || active.playWhenReady) {
                                userPaused = true
                                active.pause()
                                isPlaying = false
                            } else {
                                userPaused = false
                                active.playWhenReady = true
                                if (active.playbackState == Player.STATE_ENDED) {
                                    active.seekTo(0L)
                                }
                                active.play()
                                isPlaying = true
                            }
                        }
                    },
                    modifier = Modifier
                        .size(64.dp),
                    shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) Strings.tr(lang, "Pause", "Пауза", "一時停止", "暂停", "일시정지", "إيقاف مؤقت") else Strings.tr(lang, "Play", "Воспроизвести", "再生", "播放", "재생", "تشغيل"),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(36.dp)
                    )
                }

                FilledTonalIconButton(
                    onClick = {
                        noteInteraction()
                        playerHolder.get()?.let { active ->
                            val dur = if (durationMs > 0) durationMs else Long.MAX_VALUE
                            val target = (active.currentPosition + 10000L).coerceAtMost(dur)
                            active.seekTo(target)
                            currentPosMs = target
                        }
                    },
                    modifier = Modifier
                        .size(48.dp),
                    shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.6f)
                    )
                ) {
                    Icon(
                        Icons.Rounded.Forward10,
                        contentDescription = Strings.tr(lang, "Forward 10 seconds", "Вперёд на 10 секунд", "10秒進む", "前进 10 秒", "10초 앞으로", "تقديم 10 ثوانٍ"),
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = effectiveShowControls || !isPlaying,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
                    .then(
                        if (isExternalControls) {
                            Modifier.windowInsetsPadding(
                                WindowInsets.navigationBarsIgnoringVisibility
                                    .union(WindowInsets.displayCutout)
                                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                            )
                        } else {
                            Modifier
                        }
                    )
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = if (isExternalControls) 16.dp else 8.dp
                    )
            ) {
                val sliderPosition = when {
                    isSeeking -> seekRatio
                    durationMs > 0L -> (currentPosMs.toFloat() / durationMs).coerceIn(0f, 1f)
                    else -> 0f
                }

                DisposableEffect(Unit) {
                    onDispose {
                        if (isSeeking) isSeeking = false
                    }
                }

                ExpressiveSlider(
                    value = sliderPosition,
                    onValueChange = {
                        if (!isSeeking) noteInteraction()
                        isSeeking = true
                        seekRatio = it
                    },
                    onValueChangeFinished = {
                        isSeeking = false
                        noteInteraction()
                        val active = playerHolder.get()
                        if (durationMs > 0L && active != null) {
                            val target = (seekRatio * durationMs).toLong()
                            active.seekTo(target)
                            currentPosMs = target
                        }
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val displayPos = if (isSeeking && durationMs > 0L) (seekRatio * durationMs).toLong() else currentPosMs
                    val timeText = "${formatVideoTime(displayPos)} / ${formatVideoTime(durationMs)}"

                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val speedOptions = listOf(1f, 1.25f, 1.5f, 2f, 0.5f)
                        FilledTonalIconButton(
                            onClick = {
                                noteInteraction()
                                val idx = speedOptions.indexOf(playbackSpeed)
                                val nextIdx = if (idx in 0 until speedOptions.size - 1) idx + 1 else 0
                                playbackSpeed = speedOptions[nextIdx]
                            },
                            shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .size(40.dp)
                                .semantics { contentDescription = Strings.tr(lang, "Playback speed", "Скорость воспроизведения", "再生速度", "播放速度", "재생 속도", "سرعة التشغيل") }
                        ) {
                            val text = if (playbackSpeed == 1f) "1x" else if (playbackSpeed == 2f) "2x" else "${playbackSpeed}x"
                            Text(
                                text = text,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        FilledTonalIconButton(
                            onClick = {
                                noteInteraction()
                                isMuted = !isMuted
                                playerHolder.get()?.volume = if (isMuted) 0f else 1f
                            },
                            shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isMuted) Strings.tr(lang, "Unmute", "Включить звук", "ミュート解除", "取消静音", "음소거 해제", "إلغاء الكتم") else Strings.tr(lang, "Mute", "Выключить звук", "ミュート", "静音", "음소거", "كتم"),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (onFullscreen != null) {
                            FilledTonalIconButton(
                                onClick = {
                                    saveHandoff(playerHolder.get())
                                    onFullscreen()
                                },
                                shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = IconButtonDefaults.smallPressedShape),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Fullscreen,
                                    contentDescription = Strings.fullscreen(lang),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatVideoTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}
