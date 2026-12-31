@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.feature.settings

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.booru.app.R
import com.booru.app.appVersionName
import com.booru.app.core.booru.BooruRepository
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.model.BooruEngine
import com.booru.app.core.model.CustomBooruSource
import com.booru.app.core.model.isBuiltInSourceName
import com.booru.app.core.model.isHttpsBooruUrl
import com.booru.app.core.model.sanitizeBooruBaseUrl
import com.booru.app.core.preferences.ImageQuality
import com.booru.app.core.ui.components.AnimatedConfirmDeleteButton
import com.booru.app.core.ui.components.ExpressiveSheetHeader
import com.booru.app.core.ui.components.KeyboardSheetEffects
import com.booru.app.core.ui.components.LocalShowMessage
import com.booru.app.core.ui.components.MD3SegmentedChoiceRow
import com.booru.app.core.ui.components.Motion
import com.booru.app.core.ui.components.SegmentedOptionItem
import com.booru.app.core.ui.components.SheetMotion
import com.booru.app.core.ui.components.SheetSnackbarHost
import com.booru.app.core.ui.components.readableContentWidth
import com.booru.app.core.ui.components.rememberKeyboardSheetState
import com.booru.app.core.ui.components.rememberTabPagerController
import com.booru.app.core.ui.components.tabTransition
import com.booru.app.core.ui.theme.AppPalette
import com.booru.app.core.ui.theme.LocalIsDarkTheme
import com.booru.app.core.ui.theme.ShapeTokens
import com.booru.app.core.ui.theme.ThemeMode
import com.booru.app.core.ui.theme.localizedTitle
import com.booru.app.core.ui.theme.rememberExpandedSheetState
import com.booru.app.core.ui.theme.segmentedListShape
import com.booru.app.feature.offline.OfflineSheet
import com.booru.app.feature.offline.OfflineStore
import com.booru.app.feature.offline.offlineSubtitle
import com.booru.app.feature.offline.offlineTitle
import com.booru.app.feature.shell.GalleryViewModel
import com.booru.app.feature.stats.FavoriteStatsScreen
import com.booru.app.feature.stats.statsTitle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SettingsCategory { APPEARANCE, SOURCES, CONTENT, SYSTEM }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: GalleryViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val showMessage = LocalShowMessage.current
    val lang = vm.language
    val scope = rememberCoroutineScope()

    var showRule34Dialog by remember { mutableStateOf(false) }
    var showGelbooruDialog by remember { mutableStateOf(false) }
    var showBlacklistDialog by remember { mutableStateOf(false) }
    var showPaletteDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showAddCustomSourceDialog by remember { mutableStateOf(false) }

    var showLanguageBottomSheet by remember { mutableStateOf(false) }
    var showStatsScreen by rememberSaveable { mutableStateOf(false) }
    var showOfflineSheet by rememberSaveable { mutableStateOf(false) }
    var showFeedSourcesSheet by remember { mutableStateOf(false) }
    var editingCustomSource by remember { mutableStateOf<CustomBooruSource?>(null) }

    if (showFeedSourcesSheet) {
        FeedSourcesBottomSheet(vm = vm, lang = lang, onDismiss = { showFeedSourcesSheet = false })
    }
    if (showRule34Dialog) {
        Rule34ApiBottomSheet(vm = vm, lang = lang, onDismiss = { showRule34Dialog = false })
    }
    if (showGelbooruDialog) {
        GelbooruApiBottomSheet(vm = vm, lang = lang, onDismiss = { showGelbooruDialog = false })
    }
    if (showQualityDialog) {
        ImageQualityBottomSheet(vm = vm, lang = lang, onDismiss = { showQualityDialog = false })
    }
    if (showAddCustomSourceDialog) {
        CustomSourceBottomSheet(
            vm = vm,
            lang = lang,
            editingCustomSource = editingCustomSource,
            onDismiss = {
                editingCustomSource = null
                showAddCustomSourceDialog = false
            }
        )
    }
    if (showBlacklistDialog) {
        TagBlacklistBottomSheet(vm = vm, lang = lang, onDismiss = { showBlacklistDialog = false })
    }
    if (showPaletteDialog) {
        ColorPaletteBottomSheet(vm = vm, lang = lang, onDismiss = { showPaletteDialog = false })
    }

    if (showOfflineSheet) {
        OfflineSheet(vm = vm, lang = lang, onDismiss = { showOfflineSheet = false })
    }

    if (showStatsScreen) {
        var statsInterests by remember { mutableStateOf<List<Pair<String, Float>>>(emptyList()) }
        LaunchedEffect(vm.recommendationScores, vm.favoritesList, vm.tagBlacklist) {
            statsInterests = vm.topInterests()
        }
        FavoriteStatsScreen(
            lang = lang,
            allowTagLookup = !vm.isIncognito,
            interests = statsInterests,
            onClearHistory = vm::clearUsageHistory,
            onDismiss = { showStatsScreen = false }
        )
    }

    if (showLanguageBottomSheet) {
        LanguageSelectionBottomSheet(
            currentLanguage = vm.language,
            onLanguageSelected = { vm.updateLanguage(it) },
            onDismiss = { showLanguageBottomSheet = false }
        )
    }

    val categories = remember { SettingsCategory.entries }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { categories.size })

    Column(
        modifier = modifier.fillMaxSize()
    ) {
        Text(
            text = Strings.navSettings(lang),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .readableContentWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        )

        val tabController = rememberTabPagerController(pagerState)
        SettingsTabBar(
            titles = categories.map { cat ->
                when (cat) {
                    SettingsCategory.APPEARANCE -> Strings.tr(lang, "Style", "Вид", "スタイル", "样式", "스타일", "المظهر")
                    SettingsCategory.SOURCES -> Strings.tr(lang, "Sources", "Источники", "ソース", "来源", "소스", "المصادر")
                    SettingsCategory.CONTENT -> Strings.tr(lang, "Content", "Контент", "コンテンツ", "内容", "콘텐츠", "المحتوى")
                    SettingsCategory.SYSTEM -> Strings.tr(lang, "System", "Система", "システム", "系统", "시스템", "النظام")
                }
            },
            icons = categories.map { cat ->
                when (cat) {
                    SettingsCategory.APPEARANCE -> Icons.Rounded.Palette
                    SettingsCategory.SOURCES -> Icons.Rounded.Public
                    SettingsCategory.CONTENT -> Icons.Rounded.Tune
                    SettingsCategory.SYSTEM -> Icons.Rounded.Settings
                }
            },
            controller = tabController
        )

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = categories.size - 1,
            modifier = Modifier.fillMaxSize().tabTransition(tabController)
        ) { page ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer()
                    .background(MaterialTheme.colorScheme.surface)
                    .verticalScroll(rememberScrollState())
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .readableContentWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = 88.dp)
            ) {
                when (categories[page]) {
                    SettingsCategory.APPEARANCE -> {
                        SectionLabel(Strings.appearanceSection(lang))

                        SettingsGroupCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 16.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SettingIconBadge(
                                        icon = when (vm.themeMode) {
                                            ThemeMode.DARK -> Icons.Rounded.DarkMode
                                            ThemeMode.LIGHT -> Icons.Rounded.LightMode
                                            ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                        },
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Spacer(Modifier.width(16.dp))
                                    Column {
                                        Text(
                                            text = Strings.darkThemeTitle(lang),
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = when (vm.themeMode) {
                                                ThemeMode.SYSTEM -> Strings.themeModeSystem(lang)
                                                ThemeMode.DARK -> Strings.themeModeDark(lang)
                                                ThemeMode.LIGHT -> Strings.themeModeLight(lang)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Spacer(Modifier.height(14.dp))

                                MD3SegmentedChoiceRow(
                                    options = ThemeMode.entries,
                                    selectedOption = vm.themeMode,
                                    onOptionSelected = { vm.updateThemeMode(it) },
                                    iconProvider = { mode ->
                                        when (mode) {
                                            ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                            ThemeMode.DARK -> Icons.Rounded.DarkMode
                                            ThemeMode.LIGHT -> Icons.Rounded.LightMode
                                        }
                                    },
                                    labelProvider = { mode ->
                                        when (mode) {
                                            ThemeMode.SYSTEM -> Strings.tr(lang, "Auto", "Авто", "自動", "自动", "자동", "تلقائي")
                                            ThemeMode.DARK -> Strings.tr(lang, "Dark", "Тёмная", "ダーク", "深色", "다크", "داكن")
                                            ThemeMode.LIGHT -> Strings.tr(lang, "Light", "Светлая", "ライト", "浅色", "라이트", "فاتح")
                                        }
                                    }
                                )
                            }

                            SettingsDivider()

                            SettingRowItem(
                                title = Strings.colorPaletteTitle(lang),
                                subtitle = vm.palette.localizedTitle(lang),
                                icon = Icons.Rounded.Palette,
                                onClick = { showPaletteDialog = true },
                                trailing = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ThemeSwatch(
                                            primary = MaterialTheme.colorScheme.primary,
                                            secondary = MaterialTheme.colorScheme.secondary,
                                            tertiary = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            )

                            SettingsDivider()

                            SettingRowItem(
                                title = Strings.languageTitle(lang),
                                subtitle = "${lang.displayName} (${lang.englishName})",
                                icon = Icons.Rounded.Translate,
                                onClick = { showLanguageBottomSheet = true }
                            )
                        }
                    }

                    SettingsCategory.SOURCES -> {
                        SectionLabel(Strings.authSection(lang))

                        SettingsGroupCard {
                            SettingRowItem(
                                title = "Rule34.xxx API",
                                subtitle = if (vm.rule34ApiKey.isNotBlank() && vm.rule34UserId.isNotBlank()) (Strings.tr(lang, "Connected · ID ${vm.rule34UserId}", "Подключено · ID ${vm.rule34UserId}", "接続済み · ID ${vm.rule34UserId}", "已连接 · ID ${vm.rule34UserId}", "연결됨 · ID ${vm.rule34UserId}", "متصل · ID ${vm.rule34UserId}")) else Strings.tapToEnterKeys(lang),
                                icon = Icons.Rounded.Key,
                                onClick = { showRule34Dialog = true }
                            )

                            SettingsDivider()

                            SettingRowItem(
                                title = "Gelbooru API",
                                subtitle = if (vm.gelbooruApiKey.isNotBlank() && vm.gelbooruUserId.isNotBlank()) (Strings.tr(lang, "Connected · ID ${vm.gelbooruUserId}", "Подключено · ID ${vm.gelbooruUserId}", "接続済み · ID ${vm.gelbooruUserId}", "已连接 · ID ${vm.gelbooruUserId}", "연결됨 · ID ${vm.gelbooruUserId}", "متصل · ID ${vm.gelbooruUserId}")) else Strings.tapToEnterKeys(lang),
                                icon = Icons.Rounded.VpnKey,
                                onClick = { showGelbooruDialog = true }
                            )
                        }

                        Spacer(Modifier.height(20.dp))

                        SectionLabel(Strings.customSourcesTitle(lang))

                        SettingsGroupCard {
                            SettingRowItem(
                                title = Strings.addSourceTitle(lang),
                                subtitle = if (vm.customSources.isEmpty()) Strings.noCustomSources(lang) else Strings.tr(lang, "${vm.customSources.size} custom sources", "Своих источников: ${vm.customSources.size}", "カスタムソース: ${vm.customSources.size}", "自定义来源：${vm.customSources.size}", "사용자 소스: ${vm.customSources.size}", "مصادر مخصصة: ${vm.customSources.size}"),
                                icon = Icons.Rounded.AddCircleOutline,
                                onClick = {
                                    editingCustomSource = null
                                    showAddCustomSourceDialog = true
                                }
                            )

                            if (vm.customSources.isNotEmpty()) {
                                vm.customSources.forEach { customSource ->
                                    key(customSource.id) {
                                        SettingsDivider()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    editingCustomSource = customSource
                                                    showAddCustomSourceDialog = true
                                                }
                                                .heightIn(min = 76.dp)
                                                .padding(horizontal = 20.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        customSource.name,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = MaterialTheme.colorScheme.primaryContainer
                                                    ) {
                                                        Text(
                                                            text = customSource.engine.name,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    customSource.baseUrl,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    editingCustomSource = customSource
                                                    showAddCustomSourceDialog = true
                                                }
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Edit,
                                                    contentDescription = Strings.tr(lang, "Edit", "Изменить", "編集", "编辑", "편집", "تعديل"),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            AnimatedConfirmDeleteButton(
                                                onConfirmed = {
                                                    vm.removeCustomSource(customSource.id)
                                                },
                                                lang = lang,
                                                initialIcon = Icons.Rounded.DeleteOutline,
                                                confirmText = Strings.confirmDeleteAction(lang),
                                                compact = true
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(20.dp))

                        SectionLabel(Strings.feedSourcesTitle(lang))

                        SettingsGroupCard {
                            val toggleable = vm.toggleableSources
                            SettingRowItem(
                                title = Strings.feedSourcesTitle(lang),
                                subtitle = Strings.feedSourcesCount(toggleable.count { vm.isSourceEnabled(it) }, toggleable.size, lang),
                                icon = Icons.Rounded.Public,
                                onClick = { showFeedSourcesSheet = true }
                            )
                        }
                    }

                    SettingsCategory.CONTENT -> {
                        SectionLabel(Strings.tr(lang, "Insights", "Аналитика", "分析", "洞察", "인사이트", "رؤى"))

                        SettingsGroupCard {
                            SettingRowItem(
                                title = statsTitle(lang),
                                subtitle = null,
                                icon = Icons.Rounded.Insights,
                                onClick = { showStatsScreen = true }
                            )
                        }

                        Spacer(Modifier.height(20.dp))

                        SectionLabel(Strings.contentSection(lang))

                        SettingsGroupCard {
                            SettingRowItem(
                                title = Strings.imageQualityTitle(lang),
                                subtitle = if (vm.dataSaverOnMobile) qualityAutoLabel(lang) else when (vm.imageQuality) {
                                    ImageQuality.ORIGINAL -> Strings.qualityOriginal(lang)
                                    ImageQuality.SAVER    -> Strings.qualitySaver(lang)
                                    ImageQuality.SAMPLE   -> Strings.qualitySample(lang)
                                },
                                icon = Icons.Rounded.HighQuality,
                                onClick = { showQualityDialog = true }
                            )

                            SettingsDivider()

                            SettingRowItem(
                                title = offlineTitle(lang),
                                subtitle = if (vm.offlineDownloading) {
                                    Strings.tr(lang, "Downloading ${com.booru.app.feature.offline.OfflineStore.posts.size} / ${vm.offlineGoal}", "Скачивается ${com.booru.app.feature.offline.OfflineStore.posts.size} / ${vm.offlineGoal}", "ダウンロード中 ${com.booru.app.feature.offline.OfflineStore.posts.size} / ${vm.offlineGoal}", "下载中 ${com.booru.app.feature.offline.OfflineStore.posts.size} / ${vm.offlineGoal}", "다운로드 중 ${com.booru.app.feature.offline.OfflineStore.posts.size} / ${vm.offlineGoal}", "جارٍ التنزيل ${com.booru.app.feature.offline.OfflineStore.posts.size} / ${vm.offlineGoal}")
                                } else offlineSubtitle(lang),
                                icon = Icons.Rounded.DownloadForOffline,
                                onClick = { showOfflineSheet = true }
                            )

                            SettingsDivider()

                            SettingRowItem(
                                title = Strings.tagBlacklistTitle(lang),
                                subtitle = if (vm.tagBlacklist.isEmpty()) Strings.noBlacklistedTags(lang) else Strings.tr(lang, "${vm.tagBlacklist.size} tags blocked", "Заблокировано тегов: ${vm.tagBlacklist.size}", "ブロック中のタグ: ${vm.tagBlacklist.size}", "已屏蔽标签：${vm.tagBlacklist.size}", "차단된 태그: ${vm.tagBlacklist.size}", "وسوم محظورة: ${vm.tagBlacklist.size}"),
                                icon = Icons.Rounded.Block,
                                onClick = { showBlacklistDialog = true }
                            )

                            SettingsDivider()

                            SettingRowItem(
                                title = Strings.clearRecommendationsTitle(lang),
                                subtitle = null,
                                icon = Icons.Rounded.AutoAwesome,
                                trailing = {
                                    AnimatedConfirmDeleteButton(
                                        onConfirmed = { vm.clearRecommendationMemory {} },
                                        lang = lang,
                                        initialIcon = Icons.Rounded.RestartAlt,
                                        initialText = Strings.resetFilters(lang),
                                        confirmText = Strings.confirmDeleteAction(lang),
                                        idleContainerColor = MaterialTheme.colorScheme.errorContainer,
                                        idleContentColor = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            )
                        }
                    }

                    SettingsCategory.SYSTEM -> {
                        SectionLabel(Strings.securitySection(lang))

                        SettingsGroupCard {
                            SettingSwitchItem(
                                title = Strings.biometricLockTitle(lang),
                                subtitle = null,
                                icon = Icons.Rounded.Fingerprint,
                                checked = vm.biometricLockEnabled,
                                onCheckedChange = { vm.setBiometricLock(it) }
                            )

                            AnimatedVisibility(visible = vm.biometricLockEnabled) {
                                Column {
                                    SettingsDivider()
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 12.dp)
                                    ) {
                                        val timeoutOptions = listOf(0, 1, 5, 15)
                                        MD3SegmentedChoiceRow(
                                            options = timeoutOptions,
                                            selectedOption = vm.biometricLockTimeoutMin,
                                            onOptionSelected = { vm.setBiometricLockTimeout(it) },
                                            labelProvider = { min ->
                                                if (min == 0) Strings.lockTimeoutImmediately(lang)
                                                else Strings.lockTimeoutMinutes(min, lang)
                                            }
                                        )
                                    }
                                }
                            }

                            SettingsDivider()

                            SettingSwitchItem(
                                title = Strings.tr(lang, "Clear cache on launch", "Очищать кеш при запуске", "起動時にキャッシュを消去", "启动时清除缓存", "시작 시 캐시 삭제", "مسح ذاكرة التخزين عند التشغيل"),
                                subtitle = null,
                                icon = Icons.Rounded.CleaningServices,
                                checked = vm.clearCacheOnLaunch,
                                onCheckedChange = { vm.updateClearCacheOnLaunch(it) }
                            )
                        }

                        Spacer(Modifier.height(20.dp))

                        SectionLabel(Strings.dataSection(lang))

                        val appVersion = remember(context) {
                            context.appVersionName() ?: "7.0"
                        }
                        SettingsGroupCard {
                            SettingRowItem(
                                title = Strings.aboutAppTitle(lang),
                                subtitle = Strings.aboutAppDesc(lang, appVersion),
                                icon = Icons.Rounded.Info,
                                trailing = {
                                    FilledTonalButton(
                                        onClick = {
                                            context.openUrlSafely("https://github.com/weekanya/Booru", lang, showMessage)
                                        },
                                        shapes = ButtonDefaults.shapes(shape = ShapeTokens.Large, pressedShape = ButtonDefaults.pressedShape),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                        modifier = Modifier
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_github),
                                            contentDescription = "GitHub",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = Strings.tr(lang, "Source code", "Исходный код", "ソースコード", "源代码", "소스 코드", "الشيفرة المصدرية"),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            )

                            SettingsDivider()

                            SettingRowItem(
                                title = Strings.tr(lang, "Website", "Сайт", "ウェブサイト", "网站", "웹사이트", "الموقع"),
                                subtitle = null,
                                icon = Icons.Rounded.Language,
                                trailing = {
                                    FilledTonalButton(
                                        onClick = {
                                            context.openUrlSafely("https://booru.weebio.ru", lang, showMessage)
                                        },
                                        shapes = ButtonDefaults.shapes(shape = ShapeTokens.Large, pressedShape = ButtonDefaults.pressedShape),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                        modifier = Modifier
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = Strings.tr(lang, "Open", "Открыть", "開く", "打开", "열기", "فتح"),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            )

                            SettingsDivider()

                            SettingRowItem(
                                title = Strings.checkUpdatesTitle(lang),
                                subtitle = null,
                                icon = Icons.Rounded.SystemUpdate,
                                trailing = {
                                    FilledTonalButton(
                                        onClick = { vm.checkForUpdates(isAutoCheck = false) },
                                        enabled = !vm.isCheckingUpdate,
                                        shapes = ButtonDefaults.shapes(shape = ShapeTokens.Large, pressedShape = ButtonDefaults.pressedShape),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                        modifier = Modifier
                                            .height(36.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = Strings.checkUpdatesTitle(lang),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.graphicsLayer {
                                                    alpha = if (vm.isCheckingUpdate) 0f else 1f
                                                }
                                            )
                                            if (vm.isCheckingUpdate) {
                                                LoadingIndicator(
                                                    modifier = Modifier.size(24.dp),
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

