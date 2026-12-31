@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.booru.app.feature.offline

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.booru.app.core.cache.BooruCacheManager
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.ui.components.edgeReveal
import com.booru.app.core.ui.components.groupPosition
import com.booru.app.core.ui.components.readableContentWidth
import com.booru.app.core.ui.components.toggleShapes
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.core.ui.theme.ToggleGroupColors
import com.booru.app.feature.shell.GalleryViewModel

private enum class OfflineFilter { ALL, IMAGES, GIFS, VIDEOS }

@Composable
fun OfflinePostsScreen(vm: GalleryViewModel, lang: AppLanguage, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val scheme = MaterialTheme.colorScheme
    var filter by rememberSaveable { mutableStateOf(OfflineFilter.ALL) }
    val all = OfflineStore.posts
    val visibleAll = remember(all, vm.tagBlacklist) {
        all.filterNot { vm.isBlacklisted(it) }
    }
    val items = remember(visibleAll, filter) {
        visibleAll.filter { media ->
            when (filter) {
                OfflineFilter.ALL -> true
                OfflineFilter.IMAGES -> !media.isVideo && !media.isGif
                OfflineFilter.GIFS -> media.isGif
                OfflineFilter.VIDEOS -> media.isVideo
            }
        }
    }
    val gridState = rememberLazyStaggeredGridState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        containerColor = scheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        offlineTitle(lang),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = Strings.tr(lang, "Back", "Назад", "戻る", "返回", "뒤로", "رجوع"))
                    }
                },
                actions = {
                    Surface(
                        shape = CircleShape,
                        color = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                            Icon(Icons.Rounded.OfflinePin, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                            Spacer(Modifier.width(8.dp))
                            Text(BooruCacheManager.formatBytes(OfflineStore.sizeBytes), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.surface,
                    scrolledContainerColor = scheme.surfaceContainer
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val counts = remember(visibleAll) {
                mapOf(
                    OfflineFilter.ALL to visibleAll.size,
                    OfflineFilter.IMAGES to visibleAll.count { !it.isVideo && !it.isGif },
                    OfflineFilter.GIFS to visibleAll.count { it.isGif },
                    OfflineFilter.VIDEOS to visibleAll.count { it.isVideo }
                )
            }
            val options = listOf(
                OfflineFilter.ALL to Strings.tr(lang, "All", "Все", "すべて", "全部", "전체", "الكل"),
                OfflineFilter.IMAGES to Strings.tr(lang, "Images", "Фото", "画像", "图片", "이미지", "صور"),
                OfflineFilter.GIFS to "GIF",
                OfflineFilter.VIDEOS to Strings.tr(lang, "Videos", "Видео", "動画", "视频", "동영상", "فيديو")
            )
            ToggleGroupColors {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .readableContentWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    options.forEachIndexed { index, (value, label) ->
                        val selected = filter == value
                        ToggleButton(
                            checked = selected,
                            onCheckedChange = { filter = value },
                            shapes = groupPosition(index, options.size).toggleShapes(),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = ButtonDefaults.MediumContainerHeight)
                                .semantics { role = Role.Tab }
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                                Text(
                                    "${counts[value] ?: 0}",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            if (items.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(horizontal = 32.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(shape = CircleShape, color = scheme.surfaceContainerHigh, modifier = Modifier.size(72.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(32.dp))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        Strings.tr(lang, "Nothing saved here yet", "Здесь пока ничего нет", "まだ何も保存されていません", "这里还没有内容", "아직 저장된 게시물이 없습니다", "لا يوجد شيء محفوظ هنا بعد"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(minSize = 160.dp),
                    state = gridState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp + navBottom),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalItemSpacing = 8.dp,
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(items, key = { _, m -> m.mediaKey }) { index, media ->
                        OfflineCard(
                            media = media,
                            modifier = Modifier.edgeReveal(gridState, media.mediaKey),
                            onClick = { vm.openFullscreen(items, index) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineCard(media: RemoteMedia, modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val ratio = remember(media.mediaKey) {
        if (media.width > 0 && media.height > 0) (media.width.toFloat() / media.height).coerceIn(0.55f, 1.6f) else 0.75f
    }
    val url = remember(media.mediaKey) {
        if (media.isVideo) media.preview.ifBlank { media.sample.ifBlank { media.url } } else media.sample.ifBlank { media.url.ifBlank { media.preview } }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(ShapeTokens.LargeIncreased)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = remember(url) { ImageRequest.Builder(context).data(url).crossfade(180).build() },
            contentDescription = media.tagList.take(4).joinToString(", "),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (media.isVideo || media.isGif) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.55f),
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
            ) {
                Icon(
                    if (media.isVideo) Icons.Rounded.PlayArrow else Icons.Rounded.Gif,
                    contentDescription = null,
                    modifier = Modifier.padding(4.dp).size(16.dp)
                )
            }
        }
    }
}
