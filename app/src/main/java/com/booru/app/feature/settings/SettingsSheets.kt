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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LanguageSelectionBottomSheet(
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


@Composable
internal fun ApiKeyForm(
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedSourcesBottomSheet(
    vm: GalleryViewModel,
    lang: AppLanguage,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    SheetMotion {
        ModalBottomSheet(
            onDismissRequest = { onDismiss() },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Rule34ApiBottomSheet(
    vm: GalleryViewModel,
    lang: AppLanguage,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val showMessage = LocalShowMessage.current
    val scope = rememberCoroutineScope()
    val keyboardSheet = rememberKeyboardSheetState()
    val sheetState = keyboardSheet.state
    val sheetScope = rememberCoroutineScope()
    var rule34User by remember { mutableStateOf(vm.rule34UserId) }
    var rule34Key by remember { mutableStateOf(vm.rule34ApiKey) }
    var closing by remember { mutableStateOf(false) }
    SheetMotion {
        ModalBottomSheet(
            onDismissRequest = { onDismiss() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = ShapeTokens.ExtraLargeTop
        ) {
            KeyboardSheetEffects(keyboardSheet, onDismiss = { onDismiss() })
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
                        sheetScope.launch { keyboardSheet.hide() }.invokeOnCompletion { onDismiss() }
                    },
                    onRemove = {
                        if (closing) return@ApiKeyForm
                        closing = true
                        vm.saveRule34Keys("", "")
                        sheetScope.launch { keyboardSheet.hide() }.invokeOnCompletion { onDismiss() }
                    }
                )
                SheetSnackbarHost(Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GelbooruApiBottomSheet(
    vm: GalleryViewModel,
    lang: AppLanguage,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val showMessage = LocalShowMessage.current
    val scope = rememberCoroutineScope()
    val keyboardSheet = rememberKeyboardSheetState()
    val sheetState = keyboardSheet.state
    val sheetScope = rememberCoroutineScope()
    var gelbooruUser by remember { mutableStateOf(vm.gelbooruUserId) }
    var gelbooruKey by remember { mutableStateOf(vm.gelbooruApiKey) }
    var closing by remember { mutableStateOf(false) }
    SheetMotion {
        ModalBottomSheet(
            onDismissRequest = { onDismiss() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = ShapeTokens.ExtraLargeTop
        ) {
            KeyboardSheetEffects(keyboardSheet, onDismiss = { onDismiss() })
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
                        sheetScope.launch { keyboardSheet.hide() }.invokeOnCompletion { onDismiss() }
                    },
                    onRemove = {
                        if (closing) return@ApiKeyForm
                        closing = true
                        vm.saveGelbooruKeys("", "")
                        sheetScope.launch { keyboardSheet.hide() }.invokeOnCompletion { onDismiss() }
                    }
                )
                SheetSnackbarHost(Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImageQualityBottomSheet(
    vm: GalleryViewModel,
    lang: AppLanguage,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sheetState = rememberExpandedSheetState()
    var closing by remember { mutableStateOf(false) }
    SheetMotion {
        ModalBottomSheet(
            onDismissRequest = { onDismiss() },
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
                                        onDismiss()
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomSourceBottomSheet(
    vm: GalleryViewModel,
    lang: AppLanguage,
    editingCustomSource: CustomBooruSource?,
    onDismiss: () -> Unit
) {
    val showMessage = LocalShowMessage.current
    var customName by remember(editingCustomSource) { mutableStateOf(editingCustomSource?.name ?: "") }
    var customUrl by remember(editingCustomSource) { mutableStateOf(editingCustomSource?.baseUrl ?: "") }
    var customNameError by remember(editingCustomSource) { mutableStateOf<String?>(null) }
    var customUrlError by remember(editingCustomSource) { mutableStateOf<String?>(null) }
    var customAccessError by remember(editingCustomSource) { mutableStateOf<String?>(null) }
    var customEngine by remember(editingCustomSource) { mutableStateOf(editingCustomSource?.engine ?: BooruEngine.GELBOORU) }
    var customApiKey by remember(editingCustomSource) { mutableStateOf(editingCustomSource?.let { vm.getCustomSourceApiKey(it.id) } ?: "") }
    var customUserId by remember(editingCustomSource) { mutableStateOf(editingCustomSource?.let { vm.getCustomSourceUserId(it.id) } ?: "") }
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
        onDismiss()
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
                            com.booru.app.core.model.isBuiltInSourceName(cleanName) -> Strings.customSourceNameError(lang)
                            else -> null
                        }
                        customUrlError = if (!com.booru.app.core.model.isHttpsBooruUrl(rawUrl)) Strings.customSourceUrlError(lang) else null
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagBlacklistBottomSheet(
    vm: GalleryViewModel,
    lang: AppLanguage,
    onDismiss: () -> Unit
) {
    val showMessage = LocalShowMessage.current
    val scope = rememberCoroutineScope()
    val newBlacklistTagState = rememberTextFieldState()
    val blacklistFilterState = rememberTextFieldState()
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
                onDismiss()
                blacklistFilterState.clearText()
                newBlacklistTagState.clearText()
            },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = ShapeTokens.ExtraLargeTop
        ) {
            KeyboardSheetEffects(keyboardSheet, onDismiss = {
                onDismiss()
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
                                    onDismiss()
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ColorPaletteBottomSheet(
    vm: GalleryViewModel,
    lang: AppLanguage,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current
    val sheetState = rememberExpandedSheetState()
    var closingPalette by remember { mutableStateOf(false) }
    SheetMotion {
        ModalBottomSheet(
            onDismissRequest = { onDismiss() },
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
                                    onDismiss()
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
