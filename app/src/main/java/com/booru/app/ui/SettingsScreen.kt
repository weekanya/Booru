@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.ui

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import android.content.Intent
import androidx.core.net.toUri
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
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.delay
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.booru.app.BooruRepository
import com.booru.app.GalleryViewModel
import com.booru.app.appVersionName
import com.booru.app.data.ImageQuality
import com.booru.app.data.CustomBooruSource
import com.booru.app.data.BooruEngine
import com.booru.app.data.sanitizeBooruBaseUrl
import com.booru.app.R
import com.booru.app.data.AppLanguage
import com.booru.app.data.Strings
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

    var customName by remember { mutableStateOf("") }
    var customUrl by remember { mutableStateOf("") }
    var customNameError by remember { mutableStateOf<String?>(null) }
    var customUrlError by remember { mutableStateOf<String?>(null) }
    var customAccessError by remember { mutableStateOf<String?>(null) }
    var customEngine by remember { mutableStateOf(BooruEngine.GELBOORU) }
    var customApiKey by remember { mutableStateOf("") }
    var customUserId by remember { mutableStateOf("") }
    val newBlacklistTagState = rememberTextFieldState()
    var showLanguageBottomSheet by remember { mutableStateOf(false) }
    var showStatsScreen by rememberSaveable { mutableStateOf(false) }
    var showOfflineSheet by rememberSaveable { mutableStateOf(false) }
    var showFeedSourcesSheet by remember { mutableStateOf(false) }
    val blacklistFilterState = rememberTextFieldState()
    var editingCustomSource by remember { mutableStateOf<CustomBooruSource?>(null) }

    if (showFeedSourcesSheet) {
        val sheetState = rememberExpandedSheetState()
        SheetMotion {
            ModalBottomSheet(
                onDismissRequest = { showFeedSourcesSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = ShapeTokens.ExtraLargeTop
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 32.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    val toggleableSources = vm.toggleableSources
                    ExpressiveSheetHeader(
                        icon = Icons.Rounded.Public,
                        title = Strings.feedSourcesTitle(lang),
                        subtitle = Strings.feedSourcesCount(toggleableSources.count { vm.isSourceEnabled(it) }, toggleableSources.size, lang),
                        polygon = MaterialShapes.Sunny,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    ChoiceGrid(count = toggleableSources.size) { index, corners, modifier ->
                        val src = toggleableSources[index]
                        ChoiceGridTile(
                            title = BooruRepository.getSourceDisplayName(src),
                            supporting = null,
                            selected = vm.isSourceEnabled(src),
                            corners = corners,
                            onClick = { vm.setSourceEnabled(src, !vm.isSourceEnabled(src)) },
                            modifier = modifier
                        ) { selected ->
                            Icon(
                                imageVector = feedSourceIcon(src),
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRule34Dialog) {
        val keyboardSheet = rememberKeyboardSheetState()
        val sheetState = keyboardSheet.state
        val sheetScope = rememberCoroutineScope()
        var rule34User by remember { mutableStateOf(vm.rule34UserId) }
        var rule34Key by remember { mutableStateOf(vm.rule34ApiKey) }
        var closing by remember { mutableStateOf(false) }
        SheetMotion {
            ModalBottomSheet(
                onDismissRequest = { showRule34Dialog = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = ShapeTokens.ExtraLargeTop
            ) {
                KeyboardSheetEffects(keyboardSheet, onDismiss = { showRule34Dialog = false })
                Box(modifier = Modifier.fillMaxWidth()) {
                    ApiKeyForm(
                        title = "Rule34 API",
                        description = null,
                        user = rule34User,
                        onUserChange = { rule34User = it },
                        key = rule34Key,
                        onKeyChange = { rule34Key = it },
                        lang = lang,
                        hasSavedKeys = vm.rule34ApiKey.isNotBlank() || vm.rule34UserId.isNotBlank(),
                        onGetKey = { context.openUrlSafely("https://rule34.xxx/index.php?page=account&s=options", lang, showMessage) },
                        onSave = {
                            if (closing) return@ApiKeyForm
                            closing = true
                            vm.saveRule34Keys(rule34User.trim(), rule34Key.trim())
                            sheetScope.launch { keyboardSheet.hide() }.invokeOnCompletion { showRule34Dialog = false }
                        },
                        onRemove = {
                            if (closing) return@ApiKeyForm
                            closing = true
                            vm.saveRule34Keys("", "")
                            sheetScope.launch { keyboardSheet.hide() }.invokeOnCompletion { showRule34Dialog = false }
                        }
                    )
                    SheetSnackbarHost(Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
                }
            }
        }
    }

    if (showGelbooruDialog) {
        val keyboardSheet = rememberKeyboardSheetState()
        val sheetState = keyboardSheet.state
        val sheetScope = rememberCoroutineScope()
        var gelbooruUser by remember { mutableStateOf(vm.gelbooruUserId) }
        var gelbooruKey by remember { mutableStateOf(vm.gelbooruApiKey) }
        var closing by remember { mutableStateOf(false) }
        SheetMotion {
            ModalBottomSheet(
                onDismissRequest = { showGelbooruDialog = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = ShapeTokens.ExtraLargeTop
            ) {
                KeyboardSheetEffects(keyboardSheet, onDismiss = { showGelbooruDialog = false })
                Box(modifier = Modifier.fillMaxWidth()) {
                    ApiKeyForm(
                        title = "Gelbooru API",
                        description = null,
                        user = gelbooruUser,
                        onUserChange = { gelbooruUser = it },
                        key = gelbooruKey,
                        onKeyChange = { gelbooruKey = it },
                        lang = lang,
                        hasSavedKeys = vm.gelbooruApiKey.isNotBlank() || vm.gelbooruUserId.isNotBlank(),
                        onGetKey = { context.openUrlSafely("https://gelbooru.com/index.php?page=account&s=options", lang, showMessage) },
                        onSave = {
                            if (closing) return@ApiKeyForm
                            closing = true
                            vm.saveGelbooruKeys(gelbooruUser.trim(), gelbooruKey.trim())
                            sheetScope.launch { keyboardSheet.hide() }.invokeOnCompletion { showGelbooruDialog = false }
                        },
                        onRemove = {
                            if (closing) return@ApiKeyForm
                            closing = true
                            vm.saveGelbooruKeys("", "")
                            sheetScope.launch { keyboardSheet.hide() }.invokeOnCompletion { showGelbooruDialog = false }
                        }
                    )
                    SheetSnackbarHost(Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
                }
            }
        }
    }

    if (showQualityDialog) {
        val sheetState = rememberExpandedSheetState()
        var closing by remember { mutableStateOf(false) }
        SheetMotion {
            ModalBottomSheet(
                onDismissRequest = { showQualityDialog = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = ShapeTokens.ExtraLargeTop
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                ) {
                    ExpressiveSheetHeader(
                        icon = Icons.Rounded.HighQuality,
                        title = Strings.imageQualityTitle(lang),
                        polygon = MaterialShapes.Cookie6Sided,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
    
                    val autoSelected = vm.dataSaverOnMobile
                    data class QualityOption(val quality: ImageQuality?, val title: String, val hint: String, val icon: ImageVector)
                    val options = listOf(
                        QualityOption(
                            null, qualityAutoLabel(lang),
                            Strings.tr(lang, "Original on Wi-Fi, light images on mobile data", "Оригинал по Wi-Fi, лёгкие картинки в мобильной сети", "Wi-Fiでは原寸、モバイルでは軽量", "Wi-Fi 原图，移动网络轻量图", "Wi-Fi는 원본, 모바일은 가벼운 이미지", "الأصلي عبر Wi-Fi وصور خفيفة على الجوال"),
                            Icons.Rounded.NetworkCheck
                        ),
                        QualityOption(
                            ImageQuality.ORIGINAL, Strings.qualityOriginal(lang),
                            Strings.tr(lang, "Full resolution everywhere", "Полное разрешение всегда", "常にフル解像度", "始终全分辨率", "항상 최대 해상도", "الدقة الكاملة دائماً"),
                            Icons.Rounded.HighQuality
                        ),
                        QualityOption(
                            ImageQuality.SAMPLE, Strings.qualitySample(lang),
                            Strings.tr(lang, "Sharp enough, loads faster", "Достаточно чётко и быстрее грузится", "十分な画質で高速", "清晰且加载更快", "충분히 선명하고 빠름", "واضحة وأسرع تحميلاً"),
                            Icons.Rounded.Speed
                        ),
                        QualityOption(
                            ImageQuality.SAVER, Strings.qualitySaver(lang),
                            Strings.tr(lang, "Smallest previews, least traffic", "Маленькие превью, минимум трафика", "最小プレビュー、通信量最少", "最小预览，最省流量", "가장 작은 미리보기, 최소 데이터", "أصغر معاينات وأقل استهلاك"),
                            Icons.Rounded.DataSaverOn
                        )
                    )

                    options.forEachIndexed { index, option ->
                        val q = option.quality
                        SegmentedOptionItem(
                            title = option.title,
                            supporting = option.hint,
                            selected = if (q == null) autoSelected else !autoSelected && vm.imageQuality == q,
                            index = index,
                            count = options.size,
                            icon = option.icon,
                            onClick = {
                                if (!closing) {
                                    closing = true
                                    if (q == null) {
                                        vm.updateImageQuality(ImageQuality.ORIGINAL)
                                        vm.updateDataSaverOnMobile(true)
                                    } else {
                                        vm.updateImageQuality(q)
                                        vm.updateDataSaverOnMobile(false)
                                    }
                                    scope.launch {
                                        try {
                                            sheetState.hide()
                                        } finally {
                                            showQualityDialog = false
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

    if (showAddCustomSourceDialog) {
        val isEditing = editingCustomSource != null
        val keyboardSheet = rememberKeyboardSheetState()
        val sheetState = keyboardSheet.state
        val sheetScope = rememberCoroutineScope()
        var closing by remember { mutableStateOf(false) }
        fun clearAndDismissCustomSource() {
            customName = ""
            customUrl = ""
            customApiKey = ""
            customUserId = ""
            customNameError = null
            customUrlError = null
            customAccessError = null
            editingCustomSource = null
            showAddCustomSourceDialog = false
        }
        SheetMotion {
            ModalBottomSheet(
                onDismissRequest = { clearAndDismissCustomSource() },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = ShapeTokens.ExtraLargeTop
            ) {
                KeyboardSheetEffects(keyboardSheet, onDismiss = { clearAndDismissCustomSource() })
                Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SheetHeader(
                        icon = if (isEditing) Icons.Rounded.Edit else Icons.Rounded.AddLink,
                        title = if (isEditing) Strings.editSourceTitle(lang) else Strings.addSourceTitle(lang),
                        subtitle = Strings.tr(lang, "HTTPS only", "Только HTTPS", "HTTPSのみ", "仅限 HTTPS", "HTTPS만", "HTTPS فقط"),
                        polygon = MaterialShapes.Clover4Leaf
                    )

                    Column {
                        GroupedField(
                            lang = lang,
                            value = customName,
                            onValueChange = { customName = it; customNameError = null },
                            label = Strings.sourceNameHint(lang),
                            icon = Icons.Rounded.Badge,
                            shape = segmentedListShape(0, 2),
                            error = customNameError
                        )
                        GroupedField(
                            lang = lang,
                            value = customUrl,
                            onValueChange = { customUrl = it; customUrlError = null },
                            label = Strings.sourceUrlHint(lang),
                            icon = Icons.Rounded.Link,
                            shape = segmentedListShape(1, 2),
                            placeholder = "https://example.booru.org",
                            error = customUrlError,
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = Strings.sourceEngineLabel(lang),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        MD3SegmentedChoiceRow(
                            options = BooruEngine.entries,
                            selectedOption = customEngine,
                            onOptionSelected = {
                                customEngine = it
                                if (it == BooruEngine.MOEBOORU) customAccessError = null
                            },
                            labelProvider = { engine ->
                                when (engine) {
                                    BooruEngine.GELBOORU -> "Gelbooru"
                                    BooruEngine.MOEBOORU -> "Moebooru"
                                    BooruEngine.DANBOORU -> "Danbooru"
                                }
                            }
                        )
                    }

                    if (customEngine != BooruEngine.MOEBOORU) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = Strings.tr(lang, "Access (optional)", "Доступ (необязательно)", "アクセス（任意）", "访问（可选）", "접근 (선택)", "الوصول (اختياري)"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                            Column {
                                GroupedField(
                                    lang = lang,
                                    value = customUserId,
                                    onValueChange = { customUserId = it; customAccessError = null },
                                    label = Strings.tr(lang, "User ID / Login", "ID / Логин", "ユーザーID / ログイン", "用户 ID / 登录名", "사용자 ID / 로그인", "المعرّف / اسم الدخول"),
                                    icon = Icons.Rounded.Person,
                                    shape = segmentedListShape(0, 2)
                                )
                                GroupedField(
                                    lang = lang,
                                    value = customApiKey,
                                    onValueChange = { customApiKey = it; customAccessError = null },
                                    label = Strings.tr(lang, "API key", "API-ключ", "APIキー", "API 密钥", "API 키", "مفتاح API"),
                                    icon = Icons.Rounded.Key,
                                    shape = segmentedListShape(1, 2),
                                    secret = true,
                                    error = customAccessError
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (closing) return@Button
                            val cleanName = customName.trim()
                            val rawUrl = customUrl.trim()
                            val cleanUrl = sanitizeBooruBaseUrl(rawUrl)
                            customNameError = when {
                                cleanName.isBlank() -> Strings.emptySourceNameError(lang)
                                com.booru.app.data.isBuiltInSourceName(cleanName) -> Strings.customSourceNameError(lang)
                                else -> null
                            }
                            customUrlError = if (!com.booru.app.data.isHttpsBooruUrl(rawUrl)) Strings.customSourceUrlError(lang) else null
                            val supportsAuth = customEngine != BooruEngine.MOEBOORU
                            customAccessError = if (supportsAuth && customUserId.isBlank() != customApiKey.isBlank()) {
                                Strings.tr(lang, "Fill in both login and key, or leave both empty", "Укажите и логин, и ключ, или оставьте оба пустыми", "ログインとキーの両方を入力するか、両方を空にしてください", "请同时填写登录名和密钥，或都留空", "로그인과 키를 모두 입력하거나 둘 다 비워 두세요", "املأ اسم الدخول والمفتاح معًا أو اتركهما فارغين")
                            } else null
                            if (customNameError != null || customUrlError != null || customAccessError != null) return@Button
                            val targetId = editingCustomSource?.id ?: java.util.UUID.randomUUID().toString()
                            val newSource = CustomBooruSource(
                                id = targetId,
                                name = cleanName,
                                baseUrl = cleanUrl,
                                engine = customEngine,
                                enabled = editingCustomSource?.enabled ?: true
                            )
                            val success = vm.addCustomSource(
                                newSource,
                                if (supportsAuth) customApiKey.trim() else "",
                                if (supportsAuth) customUserId.trim() else ""
                            )
                            if (success) {
                                closing = true
                                sheetScope.launch {
                                    try {
                                        keyboardSheet.hide()
                                    } finally {
                                        clearAndDismissCustomSource()
                                    }
                                }
                            }
                        },
                        shapes = ButtonDefaults.shapes(shape = CircleShape, pressedShape = ButtonDefaults.pressedShape),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                    ) {
                        Icon(Icons.Rounded.Done, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(Strings.saveBtn(lang), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                    }
                }
                SheetSnackbarHost(Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
                }
            }
        }
    }

    if (showBlacklistDialog) {
        val initialBlacklistTags = remember { vm.tagBlacklist.toSet() }
        val newBlacklistTag = newBlacklistTagState.text.toString()
        val blacklistFilterQuery = blacklistFilterState.text.toString()
        val addTagAction = {
            if (newBlacklistTag.isNotBlank()) {
                val tagsToAdd = newBlacklistTag
                    .split(BLACKLIST_SPLIT_REGEX)
                    .map { it.trim().removePrefix("#").replace(' ', '_').lowercase() }
                    .filter { it.isNotBlank() }
                    .distinct()
                tagsToAdd.forEach { tag ->
                    vm.addBlacklistedTag(tag)
                }
                newBlacklistTagState.clearText()
            }
        }

        val filteredBlacklist = remember(vm.tagBlacklist, blacklistFilterQuery) {
            val q = blacklistFilterQuery.trim()
            if (q.isEmpty()) {
                vm.tagBlacklist.toList().sorted()
            } else {
                vm.tagBlacklist.filter { it.contains(q, ignoreCase = true) }.sorted()
            }
        }

        val keyboardSheet = rememberKeyboardSheetState()
        val sheetState = keyboardSheet.state
        var closingBlacklist by remember { mutableStateOf(false) }

        SheetMotion {
            ModalBottomSheet(
                onDismissRequest = {
                    showBlacklistDialog = false
                    blacklistFilterState.clearText()
                    newBlacklistTagState.clearText()
                },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = ShapeTokens.ExtraLargeTop
            ) {
                KeyboardSheetEffects(keyboardSheet, onDismiss = {
                    showBlacklistDialog = false
                    blacklistFilterState.clearText()
                    newBlacklistTagState.clearText()
                })
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SheetHeader(
                        icon = Icons.Rounded.Block,
                        title = Strings.tagBlacklistTitle(lang),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        polygon = MaterialShapes.Burst
                    )

                    val addInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    val addFocused by addInteraction.collectIsFocusedAsState()
                    val isAddActive = newBlacklistTag.isNotBlank()
                    val hasList = vm.tagBlacklist.isNotEmpty()
                    val joinCorner by androidx.compose.animation.core.animateDpAsState(
                        targetValue = if (hasList) 8.dp else 28.dp,
                        animationSpec = Motion.spatialDefault(),
                        label = "blacklistJoin"
                    )
                    val addContainer by animateColorAsState(
                        targetValue = if (addFocused) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh,
                        animationSpec = Motion.effectsDefault(),
                        label = "addContainer"
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Surface(
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = joinCorner, bottomEnd = joinCorner),
                            color = addContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = 20.dp, end = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Tag,
                                    contentDescription = null,
                                    tint = if (addFocused || isAddActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(14.dp))
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (newBlacklistTag.isEmpty()) {
                                        Text(
                                            text = Strings.addTagPlaceholder(lang),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        state = newBlacklistTagState,
                                        lineLimits = TextFieldLineLimits.SingleLine,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        onKeyboardAction = { addTagAction() },
                                        interactionSource = addInteraction,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                AnimatedVisibility(
                                    visible = isAddActive,
                                    enter = fadeIn(Motion.effectsDefault()) + scaleIn(Motion.spatialDefault(), initialScale = 0.4f),
                                    exit = fadeOut(Motion.effectsFast()) + scaleOut(Motion.effectsFast(), targetScale = 0.4f)
                                ) {
                                    val addSpin = remember { androidx.compose.animation.core.Animatable(-90f) }
                                    LaunchedEffect(Unit) { addSpin.animateTo(0f, Motion.spatialDefault()) }
                                    val addSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                                    val addPressed by addSource.collectIsPressedAsState()
                                    val addScale by androidx.compose.animation.core.animateFloatAsState(
                                        targetValue = if (addPressed) 0.88f else 1f,
                                        animationSpec = Motion.spatialFast(),
                                        label = "addPress"
                                    )
                                    Surface(
                                        onClick = addTagAction,
                                        shape = MaterialShapes.Cookie9Sided.toShape(),
                                        color = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                        interactionSource = addSource,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .graphicsLayer {
                                                rotationZ = addSpin.value
                                                scaleX = addScale
                                                scaleY = addScale
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Rounded.Add,
                                                contentDescription = Strings.addTagBtn(lang),
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .graphicsLayer { rotationZ = -addSpin.value }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = hasList,
                            enter = fadeIn(Motion.effectsDefault()) + expandVertically(Motion.spatialDefault()),
                            exit = fadeOut(Motion.effectsFast()) + shrinkVertically(Motion.spatialDefault())
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                val searching = blacklistFilterQuery.isNotEmpty()
                                Surface(
                                    shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 28.dp, bottomEnd = 8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(56.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(start = 20.dp, end = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = if (searching) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                            if (!searching) {
                                                Text(
                                                    text = Strings.searchBlacklistPlaceholder(lang),
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            BasicTextField(
                                                state = blacklistFilterState,
                                                lineLimits = TextFieldLineLimits.SingleLine,
                                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        if (searching) {
                                            IconButton(onClick = { blacklistFilterState.clearText() }, modifier = Modifier.size(48.dp)) {
                                                Icon(Icons.Rounded.Close, contentDescription = Strings.tr(lang, "Clear", "Очистить", "クリア", "清除", "지우기", "مسح"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                            }
                                        } else {
                                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
                                                Text(
                                                    text = "${vm.tagBlacklist.size}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                            Spacer(Modifier.width(6.dp))
                                        }
                                    }
                                }
                                AnimatedConfirmDeleteButton(
                                    onConfirmed = {
                                        vm.clearBlacklist()
                                        blacklistFilterState.clearText()
                                    },
                                    lang = lang,
                                    initialIcon = Icons.Rounded.DeleteSweep,
                                    initialText = Strings.tr(lang, "Clear all", "Очистить", "すべて消去", "全部清除", "모두 지우기", "مسح الكل"),
                                    confirmText = Strings.confirmDeleteAction(lang),
                                    height = 56.dp,
                                    contentPadding = 16.dp,
                                    idleContainerColor = MaterialTheme.colorScheme.errorContainer,
                                    idleContentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 28.dp)
                                )
                            }
                        }
                    }

                    if (vm.tagBlacklist.isNotEmpty()) Surface(
                        shape = ShapeTokens.LargeIncreased,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        run {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
                                ) {
                                    Text(
                                        text = Strings.tr(lang, "Hidden tags", "Скрытые теги", "非表示タグ", "隐藏的标签", "숨긴 태그", "الوسوم المخفية"),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                                    ) {
                                        Text(
                                            text = vm.tagBlacklist.size.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 40.dp, max = 220.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    if (filteredBlacklist.isEmpty()) {
                                        Text(
                                            text = Strings.tr(lang, "No matching tags", "Ничего не найдено", "一致するタグはありません", "没有匹配的标签", "일치하는 태그 없음", "لا توجد وسوم مطابقة"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .padding(vertical = 12.dp)
                                        )
                                    } else {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            filteredBlacklist.forEach { tag ->
                                                key(tag) {
                                                    BlacklistTagChip(
                                                        lang = lang,
                                                        tag = tag,
                                                        animateEnter = tag !in initialBlacklistTags,
                                                        onRemove = { vm.removeBlacklistedTag(tag) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (!closingBlacklist) {
                                closingBlacklist = true
                                scope.launch {
                                    try {
                                        keyboardSheet.hide()
                                    } finally {
                                        showBlacklistDialog = false
                                        blacklistFilterState.clearText()
                                        newBlacklistTagState.clearText()
                                    }
                                }
                            }
                        },
                        shapes = ButtonDefaults.shapes(shape = CircleShape, pressedShape = ButtonDefaults.pressedShape),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                    ) {
                        Text(
                            text = Strings.tr(lang, "Done", "Готово", "完了", "完成", "완료", "تم"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    if (showPaletteDialog) {
        val isDark = LocalIsDarkTheme.current
        val sheetState = rememberExpandedSheetState()
        var closingPalette by remember { mutableStateOf(false) }
        SheetMotion {
            ModalBottomSheet(
                onDismissRequest = { showPaletteDialog = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = ShapeTokens.ExtraLargeTop
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp)
                ) {
                    ExpressiveSheetHeader(
                        icon = Icons.Rounded.Palette,
                        title = Strings.colorPaletteTitle(lang),
                        subtitle = vm.palette.localizedTitle(lang),
                        polygon = MaterialShapes.Flower,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )

                    Surface(
                        shape = ShapeTokens.ExtraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val columns = 4
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AppPalette.entries.chunked(columns).forEach { rowItems ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    rowItems.forEach { pal ->
                                        PaletteTile(
                                            palette = pal,
                                            lang = lang,
                                            isDark = isDark,
                                            selected = vm.palette == pal,
                                            onClick = { vm.updatePalette(pal) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(columns - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            if (!closingPalette) {
                                closingPalette = true
                                scope.launch {
                                    try {
                                        sheetState.hide()
                                    } finally {
                                        showPaletteDialog = false
                                    }
                                }
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Text(
                            text = Strings.tr(lang, "Done", "Готово", "完了", "完成", "완료", "تم"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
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
                                    customName = ""
                                    customUrl = ""
                                    customEngine = BooruEngine.GELBOORU
                                    customApiKey = ""
                                    customUserId = ""
                                    customNameError = null; customUrlError = null; customAccessError = null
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
                                                    customName = customSource.name
                                                    customUrl = customSource.baseUrl
                                                    customEngine = customSource.engine
                                                    customApiKey = vm.getCustomSourceApiKey(customSource.id)
                                                    customUserId = vm.getCustomSourceUserId(customSource.id)
                                                    customNameError = null; customUrlError = null; customAccessError = null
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
                                                    customName = customSource.name
                                                    customUrl = customSource.baseUrl
                                                    customEngine = customSource.engine
                                                    customApiKey = vm.getCustomSourceApiKey(customSource.id)
                                                    customUserId = vm.getCustomSourceUserId(customSource.id)
                                                    customNameError = null; customUrlError = null; customAccessError = null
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
                                    Strings.tr(lang, "Downloading ${com.booru.app.data.OfflineStore.posts.size} / ${vm.offlineGoal}", "Скачивается ${com.booru.app.data.OfflineStore.posts.size} / ${vm.offlineGoal}", "ダウンロード中 ${com.booru.app.data.OfflineStore.posts.size} / ${vm.offlineGoal}", "下载中 ${com.booru.app.data.OfflineStore.posts.size} / ${vm.offlineGoal}", "다운로드 중 ${com.booru.app.data.OfflineStore.posts.size} / ${vm.offlineGoal}", "جارٍ التنزيل ${com.booru.app.data.OfflineStore.posts.size} / ${vm.offlineGoal}")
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

@Composable
internal fun SettingsTabBar(
    titles: List<String>,
    icons: List<ImageVector>,
    controller: TabPagerController
) {
    val selectedIndex = controller.selectedPage
    ToggleGroupColors {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .readableContentWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            titles.forEachIndexed { index, title ->
                val selected = selectedIndex == index
                ToggleButton(
                    checked = selected,
                    onCheckedChange = { controller.select(index) },
                    shapes = groupPosition(index, titles.size).toggleShapes(),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .semantics { role = Role.Tab }
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = icons[index],
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteTile(
    palette: AppPalette,
    lang: AppLanguage,
    isDark: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scheme = remember(palette, isDark) { paletteColorScheme(context, palette, isDark) }
    val corner by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (selected) 20.dp else 32.dp,
        animationSpec = Motion.spatialDefault(),
        label = "paletteCorner"
    )
    val ringColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = Motion.effectsDefault(),
        label = "paletteRing"
    )
    val checkScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = Motion.spatialFast(),
        label = "paletteCheck"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(ShapeTokens.Large)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(64.dp)
                .border(BorderStroke(2.dp, ringColor), RoundedCornerShape(corner))
                .padding(5.dp)
                .clip(RoundedCornerShape(corner - 3.dp))
                .background(scheme.surfaceContainerHighest)
        ) {
            ThemeSwatch(
                primary = scheme.primary,
                secondary = scheme.secondary,
                tertiary = scheme.tertiary,
                modifier = Modifier.size(40.dp)
            )
            Surface(
                shape = CircleShape,
                color = scheme.primary,
                contentColor = scheme.onPrimary,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = checkScale
                        scaleY = checkScale
                        alpha = checkScale.coerceIn(0f, 1f)
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = palette.localizedTitle(lang),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

@Composable
private fun ThemeSwatch(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(modifier = modifier.clip(CircleShape)) {
        drawArc(color = primary, startAngle = 180f, sweepAngle = 180f, useCenter = true)
        drawArc(color = secondary, startAngle = 90f, sweepAngle = 90f, useCenter = true)
        drawArc(color = tertiary, startAngle = 0f, sweepAngle = 90f, useCenter = true)
    }
}

private fun feedSourceIcon(source: String): ImageVector = when (source) {
    BooruRepository.SOURCE_RULE34 -> Icons.Rounded.Explicit
    BooruRepository.SOURCE_GELBOORU -> Icons.Rounded.Image
    BooruRepository.SOURCE_SANKAKU -> Icons.Rounded.PhotoLibrary
    BooruRepository.SOURCE_REALBOORU -> Icons.Rounded.VideoLibrary
    BooruRepository.SOURCE_TBIB -> Icons.Rounded.Public
    BooruRepository.SOURCE_YANDE -> Icons.Rounded.Collections
    BooruRepository.SOURCE_KONACHAN -> Icons.Rounded.Wallpaper
    BooruRepository.SOURCE_SAFEBOORU -> Icons.Rounded.Shield
    else -> Icons.Rounded.Language
}

@Composable
private fun SettingIconBadge(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = ShapeTokens.Medium,
        color = containerColor,
        modifier = Modifier.size(40.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 10.dp)
    )
}

@Composable
private fun SettingsGroupCard(
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = ShapeTokens.ExtraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier.fillMaxWidth(),
        content = content
    )
}

@Composable
private fun SettingRowItem(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .heightIn(min = 76.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            SettingIconBadge(
                icon = icon,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        } else if (onClick != null) {
            Spacer(Modifier.width(12.dp))
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun SettingSwitchItem(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isDangerous: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = {
                    haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onCheckedChange(it)
                }
            )
            .heightIn(min = 76.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            SettingIconBadge(
                icon = icon,
                containerColor = if (isDangerous && checked) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (isDangerous && checked) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Switch(
            checked = checked,
            onCheckedChange = null,
            thumbContent = if (checked) {
                {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize)
                    )
                }
            } else null,
            colors = if (isDangerous) {
                SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onError,
                    checkedTrackColor = MaterialTheme.colorScheme.error
                )
            } else {
                SwitchDefaults.colors()
            }
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 76.dp, end = 20.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    )
}

@Composable
fun <T> MD3SegmentedChoiceRow(
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    iconProvider: (T) -> ImageVector? = { null },
    labelProvider: (T) -> String
) {
    ToggleGroupColors {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            options.forEachIndexed { index, option ->
                val isSelected = option == selectedOption
                ToggleButton(
                    checked = isSelected,
                    onCheckedChange = { onOptionSelected(option) },
                    shapes = groupPosition(index, options.size).toggleShapes(),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .semantics { role = Role.RadioButton }
                ) {
                    val icon = iconProvider(option)
                    if (icon != null) {
                        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = labelProvider(option),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageSelectionBottomSheet(
    currentLanguage: AppLanguage,
    onLanguageSelected: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }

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
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                ExpressiveSheetHeader(
                    icon = Icons.Rounded.Translate,
                    title = Strings.chooseLanguageTitle(currentLanguage),
                    subtitle = Strings.languageTitle(currentLanguage),
                    polygon = MaterialShapes.SoftBurst,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
    
                ChoiceGrid(count = AppLanguage.entries.size) { index, corners, modifier ->
                    val langOption = AppLanguage.entries[index]
                    ChoiceGridTile(
                        title = langOption.displayName,
                        supporting = null,
                        selected = langOption == currentLanguage,
                        corners = corners,
                        onClick = {
                            if (!closing) {
                                closing = true
                                onLanguageSelected(langOption)
                                scope.launch {
                                    try {
                                        sheetState.hide()
                                    } finally {
                                        onDismiss()
                                    }
                                }
                            }
                        },
                        modifier = modifier
                    ) { selected ->
                        Text(
                            text = langOption.code.uppercase(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun gridCorners(index: Int, count: Int): BooleanArray {
    val rows = (count + 1) / 2
    val row = index / 2
    val col = index % 2
    val rowSize = minOf(2, count - row * 2)
    return booleanArrayOf(
        row == 0 && col == 0,
        row == 0 && col == rowSize - 1,
        row == rows - 1 && col == 0,
        row == rows - 1 && col == rowSize - 1
    )
}

@Composable
private fun ChoiceGrid(
    count: Int,
    content: @Composable (index: Int, corners: BooleanArray, modifier: Modifier) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        (0 until count).chunked(2).forEach { rowIndices ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                rowIndices.forEach { i -> content(i, gridCorners(i, count), Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ChoiceGridTile(
    title: String,
    supporting: String?,
    selected: Boolean,
    corners: BooleanArray,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: @Composable (selected: Boolean) -> Unit
) {
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = Motion.effectsDefault(),
        label = "gridTileColor"
    )
    val badgeColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        animationSpec = Motion.effectsDefault(),
        label = "gridTileBadge"
    )
    @Composable
    fun corner(outer: Boolean, label: String): androidx.compose.ui.unit.Dp {
        val v by androidx.compose.animation.core.animateDpAsState(
            targetValue = if (selected) 28.dp else if (outer) 24.dp else 6.dp,
            animationSpec = Motion.spatialDefault(),
            label = label
        )
        return v
    }
    val shape = RoundedCornerShape(
        topStart = corner(corners[0], "gTS"),
        topEnd = corner(corners[1], "gTE"),
        bottomStart = corner(corners[2], "gBS"),
        bottomEnd = corner(corners[3], "gBE")
    )
    Surface(onClick = onClick, shape = shape, color = container, modifier = modifier.height(60.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp, end = 12.dp)) {
            Surface(shape = CircleShape, color = badgeColor, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) { badge(selected) }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (supporting != null) {
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(Motion.effectsDefault()) + scaleIn(Motion.spatialFast(), initialScale = 0.5f),
                exit = fadeOut(Motion.effectsFast()) + scaleOut(Motion.effectsFast(), targetScale = 0.5f)
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun BlacklistTagChip(
    tag: String,
    lang: AppLanguage,
    animateEnter: Boolean = false,
    onRemove: () -> Unit
) {
    val visibleState = remember {
        MutableTransitionState(!animateEnter).apply {
            targetState = true
        }
    }
    val coroutineScope = rememberCoroutineScope()
    var removalPending by remember { mutableStateOf(false) }
    val latestOnRemove by rememberUpdatedState(onRemove)
    DisposableEffect(Unit) {
        onDispose {
            if (removalPending) {
                removalPending = false
                latestOnRemove()
            }
        }
    }

    AnimatedVisibility(
        visibleState = visibleState,
        enter = fadeIn(Motion.effectsDefault()) + scaleIn(
            initialScale = 0.85f,
            animationSpec = Motion.effectsDefault()
        ),
        exit = fadeOut(Motion.effectsFast()) + scaleOut(
            targetScale = 0.8f,
            animationSpec = Motion.effectsDefault()
        ) + shrinkHorizontally(
            animationSpec = Motion.effectsDefault()
        )
    ) {
        Surface(
            shape = ShapeTokens.Small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "#",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = tag,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (visibleState.targetState && !removalPending) {
                                removalPending = true
                                visibleState.targetState = false
                                coroutineScope.launch {
                                    delay(180)
                                    if (removalPending) {
                                        removalPending = false
                                        latestOnRemove()
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = Strings.tr(lang, "Remove", "Удалить", "削除", "移除", "삭제", "إزالة"),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private val BLACKLIST_SPLIT_REGEX = Regex("[\\s,]+")

private fun android.content.Context.openUrlSafely(url: String, lang: AppLanguage, showMessage: (String) -> Unit) {
    val opened = runCatching {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
    }.isSuccess
    if (!opened) showMessage(Strings.noBrowserFound(lang))
}

@Composable
private fun SheetHeader(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    polygon: androidx.graphics.shapes.RoundedPolygon = MaterialShapes.Cookie9Sided
) {
    ExpressiveSheetHeader(
        icon = icon,
        title = title,
        subtitle = subtitle,
        polygon = polygon,
        containerColor = containerColor,
        contentColor = contentColor
    )
}

@Composable
private fun GroupedField(
    lang: AppLanguage,
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    shape: androidx.compose.ui.graphics.Shape,
    placeholder: String? = null,
    error: String? = null,
    secret: Boolean = false,
    keyboardType: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text
) {
    var reveal by remember { mutableStateOf(false) }
    val colors = TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        errorContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        errorIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        focusedLeadingIconColor = MaterialTheme.colorScheme.primary,
        unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (secret) {
        val secretState = rememberTextFieldState(value)
        val currentValue by rememberUpdatedState(value)
        val currentOnValueChange by rememberUpdatedState(onValueChange)
        LaunchedEffect(value) {
            if (secretState.text.toString() != value) {
                secretState.setTextAndPlaceCursorAtEnd(value)
            }
        }
        LaunchedEffect(secretState) {
            snapshotFlow { secretState.text.toString() }.collect { text ->
                if (text != currentValue) currentOnValueChange(text)
            }
        }
        SecureTextField(
            state = secretState,
            label = { Text(label) },
            placeholder = placeholder?.let { p -> { Text(p) } },
            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                IconButton(onClick = { reveal = !reveal }) {
                    Icon(
                        if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (reveal) {
                            Strings.tr(lang, "Hide", "Скрыть", "隠す", "隐藏", "숨기기", "إخفاء")
                        } else {
                            Strings.tr(lang, "Show", "Показать", "表示", "显示", "표시", "إظهار")
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            },
            isError = error != null,
            supportingText = error?.let { msg -> { Text(msg) } },
            textObfuscationMode = if (reveal) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            keyboardOptions = KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                autoCorrectEnabled = false
            ),
            shape = shape,
            colors = colors,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp)
        )
    } else {
        TextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = placeholder?.let { p -> { Text(p) } },
            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = if (value.isNotEmpty()) {
                {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = Strings.tr(lang, "Clear", "Очистить", "クリア", "清除", "지우기", "مسح"), modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                null
            },
            isError = error != null,
            supportingText = error?.let { msg -> { Text(msg) } },
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                autoCorrectEnabled = if (keyboardType == androidx.compose.ui.text.input.KeyboardType.Uri) false else null
            ),
            singleLine = true,
            shape = shape,
            colors = colors,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp)
        )
    }
}

@Composable
private fun ApiKeyForm(
    title: String,
    description: String?,
    user: String,
    onUserChange: (String) -> Unit,
    key: String,
    onKeyChange: (String) -> Unit,
    lang: AppLanguage,
    hasSavedKeys: Boolean,
    onGetKey: () -> Unit,
    onSave: () -> Unit,
    onRemove: () -> Unit
) {
    val userTrim = user.trim()
    val keyTrim = key.trim()
    val bothEmpty = userTrim.isEmpty() && keyTrim.isEmpty()
    val userError = when {
        userTrim.isNotEmpty() && !userTrim.all { it.isDigit() } -> Strings.tr(lang, "Digits only", "Только цифры", "数字のみ", "仅限数字", "숫자만", "أرقام فقط")
        userTrim.isEmpty() && keyTrim.isNotEmpty() -> Strings.tr(lang, "Enter your User ID", "Введите User ID", "ユーザーIDを入力", "请输入用户 ID", "사용자 ID를 입력하세요", "أدخل معرّف المستخدم")
        else -> null
    }
    val keyError = when {
        keyTrim.isEmpty() && userTrim.isNotEmpty() -> Strings.tr(lang, "Enter your API key", "Введите API-ключ", "APIキーを入力", "请输入 API 密钥", "API 키를 입력하세요", "أدخل مفتاح API")
        keyTrim.isNotEmpty() && keyTrim.length < 16 -> Strings.tr(lang, "Key looks too short", "Ключ слишком короткий", "キーが短すぎます", "密钥太短", "키가 너무 짧습니다", "المفتاح قصير جدًا")
        keyTrim.any { it.isWhitespace() } -> Strings.tr(lang, "Key can't contain spaces", "Ключ без пробелов", "キーにスペースは使えません", "密钥不能包含空格", "키에 공백을 넣을 수 없습니다", "لا يمكن أن يحتوي المفتاح على مسافات")
        else -> null
    }
    val canSave = !bothEmpty && userError == null && keyError == null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SheetHeader(icon = Icons.Rounded.Key, title = title, subtitle = description, polygon = MaterialShapes.Gem)
        Column {
            GroupedField(
                lang = lang,
                value = user,
                onValueChange = { onUserChange(it.trim()) },
                label = Strings.tr(lang, "User ID", "ID пользователя", "ユーザーID", "用户 ID", "사용자 ID", "معرّف المستخدم"),
                icon = Icons.Rounded.Person,
                shape = segmentedListShape(0, 2),
                error = userError,
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
            )
            GroupedField(
                lang = lang,
                value = key,
                onValueChange = { onKeyChange(it.trim()) },
                label = Strings.tr(lang, "API key", "API-ключ", "APIキー", "API 密钥", "API 키", "مفتاح API"),
                icon = Icons.Rounded.VpnKey,
                shape = segmentedListShape(1, 2),
                error = keyError,
                secret = true
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(
                onClick = onGetKey,
                shape = ShapeTokens.ConnectedStart,
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(Strings.getKeyFromSite(lang), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
                onClick = onSave,
                enabled = canSave,
                shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = if (hasSavedKeys) 8.dp else 28.dp, bottomEnd = if (hasSavedKeys) 8.dp else 28.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp)
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(Strings.saveBtn(lang), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            if (hasSavedKeys) {
                AnimatedConfirmDeleteButton(
                    onConfirmed = onRemove,
                    lang = lang,
                    initialIcon = Icons.Rounded.DeleteOutline,
                    confirmText = Strings.confirmDeleteAction(lang),
                    height = 56.dp,
                    contentPadding = 16.dp,
                    idleContainerColor = MaterialTheme.colorScheme.errorContainer,
                    idleContentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = ShapeTokens.ConnectedEnd
                )
            }
        }
    }
}

private fun qualityAutoLabel(lang: AppLanguage) =
    Strings.tr(lang, "Auto", "Авто", "自動", "自动", "자동", "تلقائي")
