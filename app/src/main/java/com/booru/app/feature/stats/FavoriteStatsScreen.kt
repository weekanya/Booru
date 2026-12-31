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
import com.booru.app.core.ui.components.FloatingTab
import com.booru.app.core.ui.components.FloatingTabToolbar
import com.booru.app.core.ui.components.groupPosition
import com.booru.app.core.ui.components.readableContentWidth
import com.booru.app.core.ui.components.rememberTabPagerController
import com.booru.app.core.ui.components.tabTransition
import com.booru.app.core.ui.components.toggleShapes
import com.booru.app.core.ui.theme.ToggleGroupColors
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun FavoriteStatsScreen(
    lang: AppLanguage,
    allowTagLookup: Boolean,
    interests: List<Pair<String, Float>>,
    onClearHistory: ((Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        var backProgress by remember { mutableFloatStateOf(0f) }
        PredictiveBackHandler { events ->
            try {
                events.collect { backProgress = it.progress }
                onDismiss()
            } catch (e: kotlinx.coroutines.CancellationException) {
                backProgress = 0f
                throw e
            }
        }
        Box(
            modifier = Modifier.graphicsLayer {
                val scale = 1f - 0.08f * backProgress
                scaleX = scale
                scaleY = scale
                shape = RoundedCornerShape((32 * backProgress).dp)
                clip = backProgress > 0f
            }
        ) {
            FavoriteStatsContent(lang, allowTagLookup, interests, onClearHistory, onDismiss)
        }
    }
}

@Composable
private fun FavoriteStatsContent(lang: AppLanguage, allowTagLookup: Boolean, interests: List<Pair<String, Float>>, onClearHistory: ((Boolean) -> Unit) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val locale = remember(lang) { Locale.forLanguageTag(lang.code) }

    var favorites by remember { mutableStateOf<List<FavoriteEntity>?>(null) }
    var history by remember { mutableStateOf<List<HistoryEntity>>(emptyList()) }
    var historyCount by remember { mutableIntStateOf(0) }
    var period by rememberSaveable { mutableStateOf(StatsPeriod.WEEK) }
    var lookupProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    var lookupAttempt by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var clearError by remember { mutableStateOf(false) }

    if (confirmClear) {
        ClearHistorySheet(
            entries = historyCount,
            lang = lang,
            onConfirm = {
                onClearHistory { cleared ->
                    clearError = !cleared
                    if (cleared) {
                        history = emptyList()
                        historyCount = 0
                    }
                }
            },
            onDismiss = { confirmClear = false }
        )
    }

    if (clearError) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            android.widget.Toast.makeText(
                context,
                Strings.tr(lang, "Could not clear history", "Не удалось очистить историю", "履歴を消去できませんでした", "无法清除历史", "기록을 지우지 못했습니다", "تعذر مسح السجل"),
                android.widget.Toast.LENGTH_LONG,
            ).show()
            clearError = false
        }
    }

    LaunchedEffect(Unit) {
        val db = AppDatabase.getDatabase(context)
        val (favs, events) = withContext(Dispatchers.IO) {
            db.favoriteDao().getAllFavoritesList() to runCatching { db.historyDao().recent() }.getOrDefault(emptyList())
        }
        historyCount = withContext(Dispatchers.IO) { runCatching { db.historyDao().count() }.getOrDefault(events.size) }
        TagCategoryCache.ensureLoaded()
        history = events
        favorites = favs
    }

    LaunchedEffect(favorites, lookupAttempt) {
        val list = favorites ?: return@LaunchedEffect
        val events = history
        val tags = withContext(Dispatchers.Default) { FavoriteStats.allTags(list, events) }
        if (!allowTagLookup || tags.isEmpty()) return@LaunchedEffect
        lookupProgress = 0 to 1
        try {
            TagCategoryCache.resolve(tags) { done, total ->
                lookupProgress = done to total
            }
        } finally {
            lookupProgress = null
        }
    }

    val cacheVersion = TagCategoryCache.version
    val stats by produceState<FavoriteStats?>(null, favorites, history, period, cacheVersion) {
        val list = favorites ?: return@produceState
        value = withContext(Dispatchers.Default) { FavoriteStats.compute(list, history, period) }
    }
    val tabs = listOf(
        Strings.tr(lang, "Overview", "Обзор", "概要", "概览", "개요", "نظرة عامة") to Icons.Rounded.Insights,
        Strings.tr(lang, "Interests", "Интересы", "好み", "兴趣", "관심사", "الاهتمامات") to Icons.Rounded.FavoriteBorder,
        Strings.tr(lang, "Activity", "Активность", "アクティビティ", "活跃度", "활동", "النشاط") to Icons.Rounded.BarChart
    )
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val tabController = rememberTabPagerController(pagerState)

    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = Strings.tr(lang, "Back", "Назад", "戻る", "返回", "뒤로", "رجوع")
                    )
                }
                Text(
                    text = statsTitle(lang),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp)
                )
                IconButton(onClick = { confirmClear = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        Icons.Rounded.DeleteSweep,
                        contentDescription = Strings.tr(lang, "Clear history", "Очистить историю", "履歴を消去", "清除历史", "기록 지우기", "مسح السجل")
                    )
                }
            }

            ToggleGroupColors {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .readableContentWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    val periods = StatsPeriod.entries
                    periods.forEachIndexed { index, item ->
                        ToggleButton(
                            checked = period == item,
                            onCheckedChange = { period = item },
                            shapes = groupPosition(index, periods.size).toggleShapes(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .semantics { role = Role.RadioButton }
                        ) {
                            Text(
                                periodShortLabel(item, lang),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (period == item) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = lookupProgress != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val (done, total) = lookupProgress ?: (0 to 1)
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Text(
                        text = Strings.tr(
                            lang,
                            "Sorting tags into characters, artists and series…",
                            "Распознаём персонажей, авторов и франшизы…",
                            "キャラクター・作者・作品を判別中…",
                            "正在识别角色、画师和作品…",
                            "캐릭터, 작가, 작품을 분류하는 중…",
                            "جارٍ تصنيف الشخصيات والفنانين والأعمال…"
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearWavyProgressIndicator(
                        progress = { done.toFloat() / total.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            AnimatedVisibility(
                visible = allowTagLookup && lookupProgress == null && TagCategoryCache.lookupFailed,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                    ) {
                        Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = Strings.tr(
                                lang,
                                "Couldn't load tag categories, so characters, artists and series may be missing.",
                                "Не удалось загрузить категории тегов, поэтому персонажи, авторы и франшизы могут не отображаться.",
                                "タグの分類を読み込めませんでした。キャラクター・作者・作品が表示されない場合があります。",
                                "无法加载标签分类，角色、画师和作品可能无法显示。",
                                "태그 분류를 불러오지 못해 캐릭터, 작가, 작품이 표시되지 않을 수 있습니다.",
                                "تعذّر تحميل تصنيفات الوسوم، لذا قد لا تظهر الشخصيات والفنانون والأعمال."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            TagCategoryCache.clearBackoff()
                            lookupAttempt++
                        }) {
                            Text(Strings.tr(lang, "Retry", "Повторить", "再試行", "重试", "다시 시도", "إعادة المحاولة"))
                        }
                    }
                }
            }

            val current = stats
            when {
                current == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                current.isEmpty -> EmptyStats(lang)
                else -> Box(modifier = Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = tabs.size - 1,
                        modifier = Modifier.fillMaxSize().tabTransition(tabController)
                    ) { page ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer()
                                .verticalScroll(rememberScrollState())
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .wrapContentWidth(Alignment.CenterHorizontally)
                                    .readableContentWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 8.dp, bottom = 112.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                when (page) {
                                    0 -> OverviewPage(current, period, lang, locale)
                                    1 -> InterestsPage(current, interests, lang)
                                    else -> ActivityPage(current, lang, locale)
                                }
                            }
                        }
                    }
                    FloatingTabToolbar(
                        tabs = tabs.map { FloatingTab(it.first, it.second) },
                        selected = tabController.selectedPage,
                        onSelect = { index -> tabController.select(index) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .zIndex(1f)
                            .padding(bottom = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewPage(stats: FavoriteStats, period: StatsPeriod, lang: AppLanguage, locale: Locale) {
    SummaryCard(stats, period, lang)

    val spotlights = listOfNotNull(
        stats.topCharacters.firstOrNull()?.let { Triple(TagCategory.CHARACTER, Strings.tr(lang, "Favorite character", "Любимый персонаж", "推しキャラ", "最爱角色", "최애 캐릭터", "الشخصية المفضلة"), it) },
        stats.topArtists.firstOrNull()?.let { Triple(TagCategory.ARTIST, Strings.tr(lang, "Favorite artist", "Любимый автор", "推し絵師", "最爱画师", "최애 작가", "الفنان المفضل"), it) },
        stats.topCopyrights.firstOrNull()?.let { Triple(TagCategory.COPYRIGHT, Strings.tr(lang, "Favorite series", "Любимая франшиза", "推し作品", "最爱作品", "최애 작품", "العمل المفضل"), it) }
    )
    if (spotlights.isNotEmpty()) {
        SectionHeader(Strings.tr(lang, "Your top picks", "Ваши любимчики", "あなたの推し", "你的最爱", "나의 최애", "مفضلاتك"))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            spotlights.forEachIndexed { index, (category, title, entry) ->
                SpotlightRow(category, title, entry, lang, segmentShape(index, spotlights.size))
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        FactTile(
            icon = Icons.Rounded.LocalFireDepartment,
            value = daysLabel(stats.longestStreak, lang),
            label = Strings.tr(lang, "Longest streak of days in a row", "Лучшая серия дней подряд", "最長連続日数", "最长连续天数", "최장 연속 일수", "أطول سلسلة أيام متتالية"),
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
        FactTile(
            icon = Icons.Rounded.CalendarMonth,
            value = stats.busiestDay?.getDisplayName(TextStyle.FULL_STANDALONE, locale)?.replaceFirstChar { it.titlecase(locale) }
                ?: daysLabel(stats.activeDays, lang),
            label = if (stats.busiestDay != null) {
                Strings.tr(lang, "Most active day", "Самый активный день", "最も活発な曜日", "最活跃的日子", "가장 활발한 요일", "أكثر يوم نشاطاً")
            } else {
                Strings.tr(lang, "Active days", "Активных дней", "活動日数", "活跃天数", "활동한 날", "أيام النشاط")
            },
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
    }
}

@Composable
private fun InterestsPage(stats: FavoriteStats, interests: List<Pair<String, Float>>, lang: AppLanguage) {
    val groups = listOf(
        Triple(TagCategory.CHARACTER, Strings.tr(lang, "Characters", "Персонажи", "キャラクター", "角色", "캐릭터", "الشخصيات"), stats.topCharacters),
        Triple(TagCategory.ARTIST, Strings.tr(lang, "Artists", "Авторы", "絵師", "画师", "작가", "الفنانون"), stats.topArtists),
        Triple(TagCategory.COPYRIGHT, Strings.tr(lang, "Series", "Франшизы", "作品", "作品", "작품", "الأعمال"), stats.topCopyrights)
    ).filter { it.third.isNotEmpty() }

    if (interests.isNotEmpty()) {
        StatsCard(
            Icons.Rounded.AutoAwesome,
            Strings.tr(lang, "Shaping your feed", "Сейчас влияет на ленту", "フィードに影響中", "正在影响推荐", "피드에 반영 중", "يشكّل خلاصتك")
        ) {
            InterestBars(interests.take(8))
        }
    }
    if (stats.topTags.isNotEmpty()) {
        StatsCard(
            Icons.Rounded.Tag,
            Strings.tr(lang, "Your vibe", "Ваш вайб", "あなたの好み", "你的口味", "나의 취향", "ذوقك")
        ) {
            TagCloud(stats.topTags)
        }
    }
    groups.forEach { (category, title, entries) ->
        StatsCard(
            category.icon,
            title
        ) {
            RankedBars(entries.take(8), MaterialTheme.colorScheme.primary)
        }
    }
    if (stats.topSearches.isNotEmpty()) {
        StatsCard(
            Icons.Rounded.Search,
            Strings.tr(lang, "Top searches", "Частые запросы", "よく使う検索", "常用搜索", "자주 찾은 검색어", "عمليات البحث الأكثر")
        ) {
            RankedBars(stats.topSearches.take(8), MaterialTheme.colorScheme.tertiary)
        }
    }
    if (stats.topSources.size > 1) {
        StatsCard(
            Icons.Rounded.Public,
            Strings.tr(lang, "Sources", "Источники", "ソース", "来源", "소스", "المصادر")
        ) {
            RankedBars(stats.topSources.take(5), MaterialTheme.colorScheme.primary, prettify = false)
        }
    }
    if (groups.isEmpty() && stats.topTags.isEmpty() && interests.isEmpty() && stats.topSearches.isEmpty() && stats.topSources.size <= 1) EmptyStats(lang)
}

@Composable
private fun ActivityPage(stats: FavoriteStats, lang: AppLanguage, locale: Locale) {
    if (stats.buckets.size > 1) {
        StatsCard(
            Icons.Rounded.BarChart,
            when (stats.bucketSize) {
                BucketSize.HOUR -> Strings.tr(lang, "By hour", "По часам", "時間別", "按小时", "시간별", "حسب الساعة")
                BucketSize.DAY -> Strings.tr(lang, "By day", "По дням", "日別", "按天", "일별", "حسب اليوم")
                BucketSize.MONTH -> Strings.tr(lang, "By month", "По месяцам", "月別", "按月", "월별", "حسب الشهر")
            }
        ) {
            ActivityChart(stats, locale, lang)
        }
    }

    if (stats.bucketSize != BucketSize.HOUR && stats.hours.any { it > 0 }) {
        StatsCard(
            Icons.Rounded.Schedule,
            Strings.tr(lang, "Time of day", "Время суток", "時間帯", "时段", "시간대", "وقت اليوم")
        ) {
            HourChart(stats.hours, lang)
        }
    }

    if (stats.images + stats.gifs + stats.videos > 0) {
        StatsCard(
            Icons.Rounded.PieChart,
            Strings.tr(lang, "Mix", "Состав", "内訳", "构成", "구성", "التركيبة")
        ) {
            val primary = MaterialTheme.colorScheme.primary
            val tertiary = MaterialTheme.colorScheme.tertiary
            val secondary = MaterialTheme.colorScheme.secondary
            SplitBar(
                listOf(
                    Triple(Strings.tr(lang, "Images", "Картинки", "画像", "图片", "이미지", "صور"), stats.images, primary),
                    Triple("GIF", stats.gifs, tertiary),
                    Triple(Strings.tr(lang, "Videos", "Видео", "動画", "视频", "동영상", "فيديو"), stats.videos, secondary)
                )
            )
            if (stats.safe + stats.questionable + stats.explicit > 0) {
                Spacer(Modifier.height(16.dp))
                SplitBar(
                    listOf(
                        Triple(Strings.tr(lang, "Safe", "Безопасно", "全年齢", "安全", "안전", "آمن"), stats.safe, tertiary),
                        Triple(Strings.tr(lang, "Questionable", "Сомнительно", "センシティブ", "可疑", "민감", "مشكوك"), stats.questionable, secondary),
                        Triple(Strings.tr(lang, "Explicit", "Откровенно", "成人向け", "露骨", "성인", "صريح"), stats.explicit, primary)
                    )
                )
            }
        }
    }

    stats.topScored?.let { top ->
        StatsCard(
            Icons.Rounded.EmojiEvents,
            Strings.tr(lang, "Highest score", "Самый высокий рейтинг", "最高スコア", "最高评分", "최고 점수", "أعلى تقييم")
        ) {
            TopScoredRow(top)
        }
    }
}
