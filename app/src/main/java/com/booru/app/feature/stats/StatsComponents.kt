@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.booru.app.feature.stats

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import com.booru.app.core.database.AppDatabase
import com.booru.app.core.database.FavoriteEntity
import com.booru.app.core.database.HistoryEntity
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.tags.TagCategory
import com.booru.app.core.tags.TagCategoryCache
import com.booru.app.core.ui.components.ExpressiveSheetHeader
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.SheetMotion
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.core.ui.theme.rememberExpandedSheetState
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SummaryCard(stats: FavoriteStats, period: StatsPeriod, lang: AppLanguage) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = ShapeTokens.ExtraLarge,
        color = scheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = periodLabel(period, lang),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = stats.viewed.toString(),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = Strings.tr(lang, "posts viewed", "постов просмотрено", "件閲覧", "个帖子已浏览", "개 게시물 봄", "منشور تمت مشاهدته"),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            stats.prevViewed?.let { prev ->
                TrendChip(current = stats.viewed, previous = prev, period = period, lang = lang)
                Spacer(Modifier.height(6.dp))
            }
            stats.likeRate?.let { rate ->
                Text(
                    text = Strings.tr(lang, "You save $rate% of what you open", "Вы сохраняете $rate% того, что открываете", "開いた投稿の $rate% を保存", "你收藏了打开内容的 $rate%", "연 게시물의 $rate%를 저장", "تحفظ $rate% مما تفتحه"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                val items = listOf(
                    Triple(Icons.Rounded.Favorite, stats.favorited, Strings.tr(lang, "Favorited", "В избранное", "お気に入り", "收藏", "즐겨찾기", "مفضلة")),
                    Triple(Icons.Rounded.Download, stats.downloaded, Strings.tr(lang, "Downloaded", "Скачано", "保存", "下载", "다운로드", "تنزيل")),
                    Triple(Icons.Rounded.Search, stats.searches, Strings.tr(lang, "Searches", "Поисков", "検索", "搜索", "검색", "عمليات بحث"))
                )
                items.forEachIndexed { index, (icon, count, label) ->
                    val outer = 16.dp
                    val inner = 4.dp
                    val shape = when (index) {
                        0 -> RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
                        items.lastIndex -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
                        else -> RoundedCornerShape(inner)
                    }
                    Surface(shape = shape, color = scheme.surfaceContainerHighest, modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.height(4.dp))
                            Text(count.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = scheme.onSurface)
                            Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrendChip(current: Int, previous: Int, period: StatsPeriod, lang: AppLanguage) {
    val scheme = MaterialTheme.colorScheme
    val versus = when (period) {
        StatsPeriod.DAY -> Strings.tr(lang, "vs yesterday", "к вчера", "昨日比", "较昨天", "어제 대비", "مقارنة بالأمس")
        StatsPeriod.WEEK -> Strings.tr(lang, "vs previous week", "к прошлой неделе", "前週比", "较上周", "지난주 대비", "مقارنة بالأسبوع السابق")
        else -> Strings.tr(lang, "vs previous 30 days", "к прошлым 30 дням", "前の30日比", "较前 30 天", "이전 30일 대비", "مقارنة بالثلاثين يومًا السابقة")
    }
    val (icon, text, container, content) = when {
        previous == 0 && current == 0 -> Quad(Icons.AutoMirrored.Rounded.TrendingFlat, "0", scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
        previous == 0 -> Quad(Icons.AutoMirrored.Rounded.TrendingUp, Strings.tr(lang, "new", "новое", "新規", "新增", "신규", "جديد"), scheme.primaryContainer, scheme.onPrimaryContainer)
        else -> {
            val delta = Math.round((current - previous) * 100f / previous)
            when {
                delta > 0 -> Quad(Icons.AutoMirrored.Rounded.TrendingUp, "+$delta%", scheme.primaryContainer, scheme.onPrimaryContainer)
                delta < 0 -> Quad(Icons.AutoMirrored.Rounded.TrendingDown, "$delta%", scheme.tertiaryContainer, scheme.onTertiaryContainer)
                else -> Quad(Icons.AutoMirrored.Rounded.TrendingFlat, "0%", scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
            }
        }
    }
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("$text $versus", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

internal data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

internal fun segmentShape(index: Int, count: Int): RoundedCornerShape {
    val outer = 24.dp
    val inner = 6.dp
    return when {
        count == 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

@Composable
internal fun SpotlightRow(category: TagCategory, title: String, entry: CountEntry, lang: AppLanguage, shape: RoundedCornerShape) {
    val tint = categoryTint(category)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Thumbnail(entry.sample, Modifier.size(72.dp).clip(ShapeTokens.Large))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 4.dp, y = 4.dp)
                        .size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(category.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(15.dp))
                    }
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = prettyTag(entry.label),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = Strings.tr(lang, "${entry.count} posts", "Постов: ${entry.count}", "${entry.count} 件", "${entry.count} 个帖子", "게시물 ${entry.count}개", "${entry.count} منشور"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tint
                )
            }
        }
    }
}

@Composable
internal fun Thumbnail(post: PostRef?, modifier: Modifier) {
    val context = LocalContext.current
    val url = post?.let { it.preview.ifBlank { it.url } }
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = remember(url) {
                    ImageRequest.Builder(context)
                        .data(url)
                        .crossfade(180)
                        .allowHardware(false)
                        .build()
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
internal fun StatsCard(icon: ImageVector, title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = ShapeTokens.ExtraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 14.dp)) {
                Surface(shape = ShapeTokens.Medium, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(32.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
internal fun ClearHistorySheet(entries: Int, lang: AppLanguage, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberExpandedSheetState()
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val close: (() -> Unit) -> Unit = { after ->
        if (!closing) {
            closing = true
            scope.launch { sheetState.hide() }.invokeOnCompletion { cause ->
                if (cause == null) after()
                onDismiss()
            }
        }
    }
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
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp)
            ) {
                ExpressiveSheetHeader(
                    icon = Icons.Rounded.DeleteSweep,
                    title = Strings.tr(lang, "Clear history?", "Очистить историю?", "履歴を消去しますか？", "清除历史？", "기록을 지울까요?", "مسح السجل؟"),
                    subtitle = Strings.tr(lang, "Entries: $entries", "Записей: $entries", "記録: $entries", "记录：$entries", "기록 ${entries}개", "السجلات: $entries"),
                    polygon = MaterialShapes.Burst,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = Strings.tr(
                        lang,
                        "Views, downloads and searches will be removed from stats. Favorites stay.",
                        "Просмотры, скачивания и поиски пропадут из статистики. Избранное останется.",
                        "閲覧・保存・検索の記録を統計から削除します。お気に入りは残ります。",
                        "浏览、下载和搜索记录将从统计中删除，收藏会保留。",
                        "보기, 다운로드, 검색 기록이 통계에서 지워집니다. 즐겨찾기는 유지됩니다.",
                        "ستُحذف المشاهدات والتنزيلات وعمليات البحث من الإحصائيات. تبقى المفضلة."
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(24.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { close {} },
                        shapes = ButtonDefaults.shapes(shape = ShapeTokens.Large, pressedShape = ButtonDefaults.pressedShape),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(Strings.tr(lang, "Cancel", "Отмена", "キャンセル", "取消", "취소", "إلغاء"))
                    }
                    Button(
                        onClick = { close(onConfirm) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shapes = ButtonDefaults.shapes(shape = ShapeTokens.Large, pressedShape = ButtonDefaults.pressedShape),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(Strings.tr(lang, "Clear", "Очистить", "消去", "清除", "지우기", "مسح"))
                    }
                }
            }
        }
    }
}

@Composable
internal fun FactTile(icon: ImageVector, value: String, label: String, modifier: Modifier = Modifier) {
    Surface(
        shape = ShapeTokens.ExtraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(10.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun RankedBars(entries: List<CountEntry>, accent: Color, startRank: Int = 1, prettify: Boolean = true, suffix: String = "") {
    val max = entries.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        entries.forEachIndexed { index, entry ->
            val fraction by animateFloatAsState((entry.count.toFloat() / max).coerceIn(0f, 1f), Motion.effectsDefault(), label = "rankBar")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${index + startRank}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(22.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(ShapeTokens.Small)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(accent.copy(alpha = 0.28f))
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (prettify) prettyTag(entry.label) else entry.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${entry.count}$suffix",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagCloud(entries: List<CountEntry>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        entries.forEachIndexed { index, entry ->
            val highlight = index < 3
            Surface(
                shape = CircleShape,
                color = if (highlight) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = prettyTag(entry.label),
                        style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
                        fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
                        color = if (highlight) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = CircleShape,
                        color = if (highlight) MaterialTheme.colorScheme.surface.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = entry.count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (highlight) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ActivityChart(stats: FavoriteStats, locale: Locale, lang: AppLanguage) {
    val scheme = MaterialTheme.colorScheme
    val buckets = stats.buckets
    val max = buckets.maxOfOrNull { maxOf(it.views, it.favorites) }?.coerceAtLeast(1) ?: 1
    val peak = buckets.maxByOrNull { it.views + it.favorites }?.takeIf { it.views + it.favorites > 0 }
    val daily = stats.bucketSize != BucketSize.MONTH
    val weekly = stats.bucketSize == BucketSize.DAY && buckets.size <= 7
    fun bucketName(time: java.time.LocalDateTime, style: TextStyle) = when {
        stats.bucketSize == BucketSize.HOUR -> String.format(Locale.US, "%02d", time.hour)
        weekly -> time.dayOfWeek.getDisplayName(if (style == TextStyle.FULL_STANDALONE) TextStyle.FULL_STANDALONE else TextStyle.SHORT_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }
        stats.bucketSize == BucketSize.DAY -> time.dayOfMonth.toString()
        else -> time.month.getDisplayName(style, locale).replaceFirstChar { it.titlecase(locale) }
    }
    if (peak != null) {
        val name = bucketName(peak.start, TextStyle.FULL_STANDALONE)
        val total = peak.views + peak.favorites
        Text(
            text = Strings.tr(lang, "Peak: $name · $total", "Пик: $name · $total", "ピーク：$name · $total", "高峰：$name · $total", "최고: $name · $total", "الذروة: $name · $total"),
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp)
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp),
        horizontalArrangement = Arrangement.spacedBy(if (daily) 2.dp else 6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        buckets.forEachIndexed { index, bucket ->
            val viewFraction by animateFloatAsState((bucket.views.toFloat() / max).coerceIn(0f, 1f), Motion.effectsDefault(), label = "viewBar")
            val favFraction by animateFloatAsState((bucket.favorites.toFloat() / max).coerceIn(0f, 1f), Motion.effectsDefault(), label = "favBar")
            val showLabel = when {
                stats.bucketSize == BucketSize.HOUR -> index % 6 == 0
                weekly || buckets.size <= 14 -> true
                else -> index == 0 || ((index + 1) % 5 == 0 && index <= buckets.lastIndex - 3) || index == buckets.lastIndex
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(viewFraction.coerceAtLeast(0.03f))
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                            .background(if (bucket.views > 0) scheme.primary.copy(alpha = 0.35f) else scheme.surfaceContainerHighest)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(favFraction.coerceAtLeast(0.03f))
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                            .background(if (bucket.favorites > 0) scheme.primary else scheme.surfaceContainerHighest)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (showLabel) bucketName(bucket.start, TextStyle.NARROW_STANDALONE) else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LegendDot(scheme.primary.copy(alpha = 0.35f), Strings.tr(lang, "Viewed", "Просмотрено", "閲覧", "浏览", "봄", "مشاهدة"))
        LegendDot(scheme.primary, Strings.tr(lang, "Favorited", "В избранное", "お気に入り", "收藏", "즐겨찾기", "مفضلة"))
    }
}

@Composable
internal fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun HourChart(hours: List<Int>, lang: AppLanguage) {
    val scheme = MaterialTheme.colorScheme
    val max = hours.maxOrNull()?.coerceAtLeast(1) ?: 1
    val peakHour = hours.indices.maxByOrNull { hours[it] } ?: 0
    val part = when (peakHour) {
        in 5..11 -> Strings.tr(lang, "Mostly in the morning", "Чаще всего утром", "主に朝", "多在早上", "주로 아침", "غالباً في الصباح")
        in 12..17 -> Strings.tr(lang, "Mostly in the afternoon", "Чаще всего днём", "主に昼", "多在下午", "주로 낮", "غالباً بعد الظهر")
        in 18..22 -> Strings.tr(lang, "Mostly in the evening", "Чаще всего вечером", "主に夜", "多在晚上", "주로 저녁", "غالباً في المساء")
        else -> Strings.tr(lang, "Mostly at night", "Чаще всего ночью", "主に深夜", "多在深夜", "주로 밤", "غالباً في الليل")
    }
    Text(
        text = "$part · ${String.format(Locale.US, "%02d", peakHour)}:00",
        style = MaterialTheme.typography.labelLarge,
        color = scheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 12.dp)
    )
    Row(
        modifier = Modifier.fillMaxWidth().height(72.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        hours.forEachIndexed { hour, count ->
            val fraction by animateFloatAsState((count.toFloat() / max).coerceIn(0f, 1f), Motion.effectsDefault(), label = "hourBar")
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(fraction.coerceAtLeast(0.05f))
                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                    .background(
                        when {
                            hour == peakHour && count > 0 -> scheme.primary
                            count > 0 -> scheme.primary.copy(alpha = 0.4f)
                            else -> scheme.surfaceContainerHighest
                        }
                    )
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(modifier = Modifier.fillMaxWidth()) {
        listOf("00", "06", "12", "18").forEach { label ->
            Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
internal fun InterestBars(interests: List<Pair<String, Float>>) {
    val max = interests.maxOfOrNull { it.second }?.takeIf { it > 0f } ?: 1f
    RankedBars(
        entries = interests.map { (tag, weight) -> CountEntry(tag, Math.round(weight * 100f / max)) },
        accent = MaterialTheme.colorScheme.tertiary,
        suffix = "%"
    )
}

@Composable
internal fun SplitBar(parts: List<Triple<String, Int, Color>>) {
    val visible = parts.filter { it.second > 0 }
    if (visible.isEmpty()) return
    val total = visible.sumOf { it.second }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp)
            .clip(CircleShape),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        visible.forEach { (_, count, color) ->
            Box(
                modifier = Modifier
                    .weight(count.toFloat())
                    .fillMaxHeight()
                    .background(color)
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        visible.forEach { (label, count, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(color)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "$label ${(count * 100f / total).let { if (it < 1f) "<1" else Math.round(it).toString() }}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun TopScoredRow(top: PostRef) {
    val media = remember(top) { top.toRemoteMedia() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Thumbnail(top, Modifier.size(88.dp).clip(ShapeTokens.Large))
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = top.score.toString(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = media.tagList.take(4).joinToString(", ") { prettyTag(it) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = top.source,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
internal fun EmptyStats(lang: AppLanguage) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(72.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.QueryStats, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = Strings.tr(
                lang,
                "Nothing here for this period yet",
                "За этот период пока ничего нет",
                "この期間のデータはまだありません",
                "此期间暂无数据",
                "이 기간에는 아직 데이터가 없습니다",
                "لا يوجد شيء في هذه الفترة بعد"
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun categoryTint(@Suppress("UNUSED_PARAMETER") category: TagCategory): Color = MaterialTheme.colorScheme.primary

internal fun prettyTag(tag: String) = tag.replace('_', ' ')

fun statsTitle(lang: AppLanguage) =
    Strings.tr(lang, "Your stats", "Ваша статистика", "あなたの統計", "你的统计", "내 통계", "إحصائياتك")

internal fun periodShortLabel(period: StatsPeriod, lang: AppLanguage) = when (period) {
    StatsPeriod.DAY -> Strings.tr(lang, "Day", "День", "日", "日", "일", "يوم")
    StatsPeriod.WEEK -> Strings.tr(lang, "Week", "Неделя", "週", "周", "주", "أسبوع")
    StatsPeriod.MONTH -> Strings.tr(lang, "Month", "Месяц", "月", "月", "월", "شهر")
    StatsPeriod.ALL_TIME -> Strings.tr(lang, "All", "Всё", "全期間", "全部", "전체", "الكل")
}

internal fun periodLabel(period: StatsPeriod, lang: AppLanguage) = when (period) {
    StatsPeriod.ALL_TIME -> Strings.tr(lang, "All time", "Всё время", "全期間", "全部", "전체 기간", "كل الوقت")
    StatsPeriod.DAY -> Strings.tr(lang, "Today", "Сегодня", "今日", "今天", "오늘", "اليوم")
    StatsPeriod.WEEK -> Strings.tr(lang, "Last 7 days", "Последние 7 дней", "過去7日間", "最近 7 天", "최근 7일", "آخر 7 أيام")
    StatsPeriod.MONTH -> Strings.tr(lang, "Last 30 days", "Последние 30 дней", "過去30日間", "最近 30 天", "최근 30일", "آخر 30 يومًا")
}

internal fun daysLabel(days: Int, lang: AppLanguage) =
    Strings.tr(lang, "$days days", "$days дн.", "${days}日", "$days 天", "${days}일", "$days يوم")

@Composable
internal fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, top = 8.dp)
    )
}
