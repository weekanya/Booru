@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.booru.app.core.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import com.booru.app.core.tags.TagCategory




enum class ThemeMode(val code: String) {
    SYSTEM("system"),
    DARK("dark"),
    LIGHT("light")
}

enum class AppPalette(val code: String) {
    MONET("monet"),
    VIOLET("violet"),
    SAKURA("sakura"),
    OCEAN("ocean"),
    EMERALD("emerald"),
    SUNSET("sunset"),
    GRAPHITE("graphite"),
    AMOLED("amoled")
}

private val VioletLight = lightColorScheme(
    primary = Color(0xFF6750A4), onPrimary = Color.White, primaryContainer = Color(0xFFEADDFF), onPrimaryContainer = Color(0xFF21005D),
    secondary = Color(0xFF625B71), onSecondary = Color.White, secondaryContainer = Color(0xFFE8DEF8), onSecondaryContainer = Color(0xFF1D192B),
    tertiary = Color(0xFF7E5260), onTertiary = Color.White, tertiaryContainer = Color(0xFFFFD8E4), onTertiaryContainer = Color(0xFF31111D),
    background = Color(0xFFFEF7FF), onBackground = Color(0xFF1D1B20),
    surface = Color(0xFFFEF7FF), onSurface = Color(0xFF1D1B20),
    surfaceContainer = Color(0xFFF3EDF7), surfaceContainerHigh = Color(0xFFECE6F0), surfaceContainerHighest = Color(0xFFE6E0E9),
    surfaceContainerLow = Color(0xFFF7F2FA), surfaceContainerLowest = Color.White,
    outline = Color(0xFF79747E), outlineVariant = Color(0xFFCAC4D0),
    surfaceVariant = Color(0xFFE6E0E9), onSurfaceVariant = Color(0xFF49454F)
)
private val VioletDark = darkColorScheme(
    primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF381E72), primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC), onSecondary = Color(0xFF332D41), secondaryContainer = Color(0xFF4A4458), onSecondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFFEFB8C8), onTertiary = Color(0xFF492532), tertiaryContainer = Color(0xFF633B48), onTertiaryContainer = Color(0xFFFFD8E4),
    background = Color(0xFF141218), onBackground = Color(0xFFE6E0E9),
    surface = Color(0xFF141218), onSurface = Color(0xFFE6E0E9),
    surfaceContainer = Color(0xFF211F26), surfaceContainerHigh = Color(0xFF2B2930), surfaceContainerHighest = Color(0xFF36343B),
    surfaceContainerLow = Color(0xFF1D1B20), surfaceContainerLowest = Color(0xFF0F0D13),
    outline = Color(0xFF938F99), outlineVariant = Color(0xFF49454F),
    surfaceVariant = Color(0xFF49454F), onSurfaceVariant = Color(0xFFCAC4D0)
)

private val SakuraLight = lightColorScheme(
    primary = Color(0xFFBC004B), onPrimary = Color.White, primaryContainer = Color(0xFFFFD9DF), onPrimaryContainer = Color(0xFF3F0013),
    secondary = Color(0xFF75565B), onSecondary = Color.White, secondaryContainer = Color(0xFFFFD9DF), onSecondaryContainer = Color(0xFF2B1519),
    tertiary = Color(0xFF795831), onTertiary = Color.White, tertiaryContainer = Color(0xFFFFDDBA), onTertiaryContainer = Color(0xFF2B1700),
    background = Color(0xFFFFF8F8), onBackground = Color(0xFF22191B),
    surface = Color(0xFFFFF8F8), onSurface = Color(0xFF22191B),
    surfaceContainer = Color(0xFFF9EBEC), surfaceContainerHigh = Color(0xFFF3E5E6), surfaceContainerHighest = Color(0xFFEDDFE0),
    surfaceContainerLow = Color(0xFFFFF0F1), surfaceContainerLowest = Color.White,
    outline = Color(0xFF837375), outlineVariant = Color(0xFFD6C2C3),
    surfaceVariant = Color(0xFFEDDFE0), onSurfaceVariant = Color(0xFF514345)
)
private val SakuraDark = darkColorScheme(
    primary = Color(0xFFFFB1C1), onPrimary = Color(0xFF650024), primaryContainer = Color(0xFF8F0037), onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = Color(0xFFE5BDC2), onSecondary = Color(0xFF43292D), secondaryContainer = Color(0xFF5C3F43), onSecondaryContainer = Color(0xFFFFD9DF),
    tertiary = Color(0xFFEBBF90), onTertiary = Color(0xFF452B07), tertiaryContainer = Color(0xFF5E411C), onTertiaryContainer = Color(0xFFFFDDBA),
    background = Color(0xFF191113), onBackground = Color(0xFFF0DEE0),
    surface = Color(0xFF191113), onSurface = Color(0xFFF0DEE0),
    surfaceContainer = Color(0xFF261D1F), surfaceContainerHigh = Color(0xFF312829), surfaceContainerHighest = Color(0xFF3C3234),
    surfaceContainerLow = Color(0xFF22191B), surfaceContainerLowest = Color(0xFF140C0E),
    outline = Color(0xFF9E8C8E), outlineVariant = Color(0xFF514345),
    surfaceVariant = Color(0xFF514345), onSurfaceVariant = Color(0xFFD6C2C3)
)

private val OceanLight = lightColorScheme(
    primary = Color(0xFF00668B), onPrimary = Color.White, primaryContainer = Color(0xFFC3E8FF), onPrimaryContainer = Color(0xFF001E2C),
    secondary = Color(0xFF4E616D), onSecondary = Color.White, secondaryContainer = Color(0xFFD1E5F3), onSecondaryContainer = Color(0xFF0A1E28),
    tertiary = Color(0xFF605A7D), onTertiary = Color.White, tertiaryContainer = Color(0xFFE6DEFF), onTertiaryContainer = Color(0xFF1C1736),
    background = Color(0xFFFBFCFE), onBackground = Color(0xFF191C1E),
    surface = Color(0xFFFBFCFE), onSurface = Color(0xFF191C1E),
    surfaceContainer = Color(0xFFEDF1F5), surfaceContainerHigh = Color(0xFFE7EBF0), surfaceContainerHighest = Color(0xFFE1E6EA),
    surfaceContainerLow = Color(0xFFF3F7FB), surfaceContainerLowest = Color.White,
    outline = Color(0xFF71787E), outlineVariant = Color(0xFFC1C7CE),
    surfaceVariant = Color(0xFFE1E6EA), onSurfaceVariant = Color(0xFF41474D)
)
private val OceanDark = darkColorScheme(
    primary = Color(0xFF7BD0FF), onPrimary = Color(0xFF00354A), primaryContainer = Color(0xFF004D6A), onPrimaryContainer = Color(0xFFC3E8FF),
    secondary = Color(0xFFB5C9D7), onSecondary = Color(0xFF20333E), secondaryContainer = Color(0xFF364955), onSecondaryContainer = Color(0xFFD1E5F3),
    tertiary = Color(0xFFCAC1EA), onTertiary = Color(0xFF312C4C), tertiaryContainer = Color(0xFF484264), onTertiaryContainer = Color(0xFFE6DEFF),
    background = Color(0xFF111416), onBackground = Color(0xFFE1E6EA),
    surface = Color(0xFF111416), onSurface = Color(0xFFE1E6EA),
    surfaceContainer = Color(0xFF1D2023), surfaceContainerHigh = Color(0xFF272B2E), surfaceContainerHighest = Color(0xFF323639),
    surfaceContainerLow = Color(0xFF191C1E), surfaceContainerLowest = Color(0xFF0C0F11),
    outline = Color(0xFF8B9297), outlineVariant = Color(0xFF41474D),
    surfaceVariant = Color(0xFF41474D), onSurfaceVariant = Color(0xFFC1C7CE)
)

private val EmeraldLight = lightColorScheme(
    primary = Color(0xFF006D44), onPrimary = Color.White, primaryContainer = Color(0xFF91F7BE), onPrimaryContainer = Color(0xFF002111),
    secondary = Color(0xFF4E6354), onSecondary = Color.White, secondaryContainer = Color(0xFFD1E8D5), onSecondaryContainer = Color(0xFF0C1F13),
    tertiary = Color(0xFF3C6473), onTertiary = Color.White, tertiaryContainer = Color(0xFFC0E9FB), onTertiaryContainer = Color(0xFF001F29),
    background = Color(0xFFF6FBF3), onBackground = Color(0xFF181D19),
    surface = Color(0xFFF6FBF3), onSurface = Color(0xFF181D19),
    surfaceContainer = Color(0xFFEAEFE7), surfaceContainerHigh = Color(0xFFE4EAE1), surfaceContainerHighest = Color(0xFFDFE4DC),
    surfaceContainerLow = Color(0xFFF0F5ED), surfaceContainerLowest = Color.White,
    outline = Color(0xFF717971), outlineVariant = Color(0xFFC0C9BE),
    surfaceVariant = Color(0xFFDFE4DC), onSurfaceVariant = Color(0xFF414941)
)
private val EmeraldDark = darkColorScheme(
    primary = Color(0xFF74DAA3), onPrimary = Color(0xFF003920), primaryContainer = Color(0xFF005232), onPrimaryContainer = Color(0xFF91F7BE),
    secondary = Color(0xFFB5CCBA), onSecondary = Color(0xFF213527), secondaryContainer = Color(0xFF374C3D), onSecondaryContainer = Color(0xFFD1E8D5),
    tertiary = Color(0xFFA4CDDE), onTertiary = Color(0xFF063543), tertiaryContainer = Color(0xFF234C5A), onTertiaryContainer = Color(0xFFC0E9FB),
    background = Color(0xFF101511), onBackground = Color(0xFFDFE4DC),
    surface = Color(0xFF101511), onSurface = Color(0xFFDFE4DC),
    surfaceContainer = Color(0xFF1C211D), surfaceContainerHigh = Color(0xFF262C27), surfaceContainerHighest = Color(0xFF313732),
    surfaceContainerLow = Color(0xFF181D19), surfaceContainerLowest = Color(0xFF0B100C),
    outline = Color(0xFF8A9388), outlineVariant = Color(0xFF414941),
    surfaceVariant = Color(0xFF414941), onSurfaceVariant = Color(0xFFC0C9BE)
)

private val SunsetLight = lightColorScheme(
    primary = Color(0xFF944A00), onPrimary = Color.White, primaryContainer = Color(0xFFFFDCC4), onPrimaryContainer = Color(0xFF301400),
    secondary = Color(0xFF755845), onSecondary = Color.White, secondaryContainer = Color(0xFFFFDCC4), onSecondaryContainer = Color(0xFF2B1708),
    tertiary = Color(0xFF616032), onTertiary = Color.White, tertiaryContainer = Color(0xFFE8E5AB), onTertiaryContainer = Color(0xFF1D1D00),
    background = Color(0xFFFFF8F5), onBackground = Color(0xFF221A14),
    surface = Color(0xFFFFF8F5), onSurface = Color(0xFF221A14),
    surfaceContainer = Color(0xFFF9ECE3), surfaceContainerHigh = Color(0xFFF3E6DE), surfaceContainerHighest = Color(0xFFEDE0D8),
    surfaceContainerLow = Color(0xFFFFF1E9), surfaceContainerLowest = Color.White,
    outline = Color(0xFF847469), outlineVariant = Color(0xFFD6C3B6),
    surfaceVariant = Color(0xFFEDE0D8), onSurfaceVariant = Color(0xFF52443B)
)
private val SunsetDark = darkColorScheme(
    primary = Color(0xFFFFB782), onPrimary = Color(0xFF4F2500), primaryContainer = Color(0xFF703700), onPrimaryContainer = Color(0xFFFFDCC4),
    secondary = Color(0xFFE5BEA8), onSecondary = Color(0xFF422B1B), secondaryContainer = Color(0xFF5B4130), onSecondaryContainer = Color(0xFFFFDCC4),
    tertiary = Color(0xFFCBC991), onTertiary = Color(0xFF333208), tertiaryContainer = Color(0xFF49481D), onTertiaryContainer = Color(0xFFE8E5AB),
    background = Color(0xFF1A120C), onBackground = Color(0xFFEDE0D8),
    surface = Color(0xFF1A120C), onSurface = Color(0xFFEDE0D8),
    surfaceContainer = Color(0xFF281E18), surfaceContainerHigh = Color(0xFF332922), surfaceContainerHighest = Color(0xFF3E342C),
    surfaceContainerLow = Color(0xFF221A14), surfaceContainerLowest = Color(0xFF140D08),
    outline = Color(0xFFA08D82), outlineVariant = Color(0xFF52443B),
    surfaceVariant = Color(0xFF52443B), onSurfaceVariant = Color(0xFFD6C3B6)
)

private val GraphiteLight = lightColorScheme(
    primary = Color(0xFF303034), onPrimary = Color.White, primaryContainer = Color(0xFFDCDCE0), onPrimaryContainer = Color(0xFF1A1B1E),
    secondary = Color(0xFF5D5E63), onSecondary = Color.White, secondaryContainer = Color(0xFFD8D8DD), onSecondaryContainer = Color(0xFF1A1B1E),
    tertiary = Color(0xFF56595F), onTertiary = Color.White, tertiaryContainer = Color(0xFFD9DCE3), onTertiaryContainer = Color(0xFF16191E),
    background = Color(0xFFFAF9FB), onBackground = Color(0xFF1B1B1D),
    surface = Color(0xFFFAF9FB), onSurface = Color(0xFF1B1B1D),
    surfaceContainer = Color(0xFFEEEDF0), surfaceContainerHigh = Color(0xFFE8E7EA), surfaceContainerHighest = Color(0xFFE2E2E5),
    surfaceContainerLow = Color(0xFFF4F3F6), surfaceContainerLowest = Color.White,
    outline = Color(0xFF77767B), outlineVariant = Color(0xFFC7C6CB),
    surfaceVariant = Color(0xFFE2E2E5), onSurfaceVariant = Color(0xFF46464B)
)
private val GraphiteDark = darkColorScheme(
    primary = Color(0xFFE3E2E6), onPrimary = Color(0xFF2F3033), primaryContainer = Color(0xFF46474B), onPrimaryContainer = Color(0xFFE3E2E6),
    secondary = Color(0xFFC6C6CB), onSecondary = Color(0xFF2F3034), secondaryContainer = Color(0xFF45464B), onSecondaryContainer = Color(0xFFE2E2E7),
    tertiary = Color(0xFFC3C7CF), onTertiary = Color(0xFF2C3137), tertiaryContainer = Color(0xFF43474E), onTertiaryContainer = Color(0xFFDFE2EA),
    background = Color(0xFF131315), onBackground = Color(0xFFE4E2E5),
    surface = Color(0xFF131315), onSurface = Color(0xFFE4E2E5),
    surfaceContainer = Color(0xFF1F1F21), surfaceContainerHigh = Color(0xFF2A2A2C), surfaceContainerHighest = Color(0xFF353437),
    surfaceContainerLow = Color(0xFF1B1B1D), surfaceContainerLowest = Color(0xFF0E0E10),
    outline = Color(0xFF919095), outlineVariant = Color(0xFF46464B),
    surfaceVariant = Color(0xFF46464B), onSurfaceVariant = Color(0xFFC7C6CB)
)

private val AmoledDark = darkColorScheme(
    primary = Color(0xFFBB86FC), onPrimary = Color(0xFF280058), primaryContainer = Color(0xFF4B0099), onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFF03DAC6), onSecondary = Color(0xFF003731), secondaryContainer = Color(0xFF005047), onSecondaryContainer = Color(0xFF70F6E6),
    tertiary = Color(0xFFFF4081), onTertiary = Color(0xFF5C0020), tertiaryContainer = Color(0xFF860032), onTertiaryContainer = Color(0xFFFFD9E2),
    background = Color(0xFF000000), onBackground = Color(0xFFE6E0E9),
    surface = Color(0xFF000000), onSurface = Color(0xFFE6E0E9),
    surfaceContainer = Color(0xFF101012), surfaceContainerHigh = Color(0xFF18181C), surfaceContainerHighest = Color(0xFF222228),
    surfaceContainerLow = Color(0xFF08080A), surfaceContainerLowest = Color(0xFF000000),
    outline = Color(0xFF938F99), outlineVariant = Color(0xFF3E3C44),
    surfaceVariant = Color(0xFF2A2830), onSurfaceVariant = Color(0xFFCAC4D0)
)

object ShapeTokens {
    val ExtraSmall = RoundedCornerShape(4.dp)
    val Small = RoundedCornerShape(8.dp)
    val Medium = RoundedCornerShape(12.dp)
    val Large = RoundedCornerShape(16.dp)
    val LargeIncreased = RoundedCornerShape(20.dp)
    val ExtraLarge = RoundedCornerShape(28.dp)
    val ExtraLargeTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val ExtraLargeIncreasedTop = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    val ConnectedStart = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 8.dp, bottomEnd = 8.dp)
    val ConnectedEnd = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp)
}

fun segmentedListShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) 20.dp else 4.dp
    val bottom = if (index == count - 1) 20.dp else 4.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun ToggleGroupColors(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val adjusted = androidx.compose.runtime.remember(scheme) {
        scheme.copy(
            surfaceContainer = scheme.secondaryContainer,
            onSurfaceVariant = scheme.onSecondaryContainer
        )
    }
    MaterialExpressiveTheme(colorScheme = adjusted, motionScheme = MotionScheme.standard(), content = content)
}

val BooruShapes = Shapes(
    extraSmall = ShapeTokens.ExtraSmall,
    small = ShapeTokens.Small,
    medium = ShapeTokens.Medium,
    large = ShapeTokens.Large,
    extraLarge = ShapeTokens.ExtraLarge
)

val BooruTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.25).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 40.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 36.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
)

@Composable
fun BooruTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    palette: AppPalette = AppPalette.MONET,
    content: @Composable () -> Unit
) {
    val isSystemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val context = LocalContext.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val colorScheme = androidx.compose.runtime.remember(context, palette, isDark, configuration) {
        paletteColorScheme(context, palette, isDark)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            var ctx = view.context
            while (ctx is android.content.ContextWrapper && ctx !is Activity) {
                ctx = ctx.baseContext
            }
            val window = (ctx as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = BooruShapes,
        typography = BooruTypography
    ) {
        CompositionLocalProvider(
            LocalContentColor provides colorScheme.onSurface,
            LocalIsDarkTheme provides isDark,
            content = content
        )
    }
}

val LocalIsDarkTheme = staticCompositionLocalOf { false }

fun paletteColorScheme(
    context: android.content.Context,
    palette: AppPalette,
    isDark: Boolean
): ColorScheme {
    if (palette == AppPalette.MONET && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    val (light, dark) = when (palette) {
        AppPalette.AMOLED -> VioletLight to AmoledDark
        AppPalette.SAKURA -> SakuraLight to SakuraDark
        AppPalette.OCEAN -> OceanLight to OceanDark
        AppPalette.EMERALD -> EmeraldLight to EmeraldDark
        AppPalette.SUNSET -> SunsetLight to SunsetDark
        AppPalette.GRAPHITE -> GraphiteLight to GraphiteDark
        else -> VioletLight to VioletDark
    }
    return if (isDark) dark.completedWith(light, isDark = true) else light.completedWith(dark, isDark = false)
}

private fun ColorScheme.completedWith(opposite: ColorScheme, isDark: Boolean): ColorScheme = copy(
    surfaceTint = primary,
    inversePrimary = opposite.primary,
    inverseSurface = opposite.surfaceContainerHighest,
    inverseOnSurface = if (isDark) surfaceContainerHigh else surfaceContainer,
    surfaceDim = if (isDark) surface else surfaceContainerHighest,
    surfaceBright = if (isDark) surfaceContainerHighest else surface
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberExpandedSheetState(
    confirmValueChange: (SheetValue) -> Boolean = { true }
): SheetState = rememberBottomSheetState(
    initialValue = SheetValue.Hidden,
    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    confirmValueChange = confirmValueChange
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors()
) {
    val state = androidx.compose.runtime.remember { SliderState(value = value) }
    SideEffect {
        if (state.value != value) state.value = value
    }
    Slider(
        state = state,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        colors = colors,
        modifier = modifier
    )
}

fun AppPalette.localizedTitle(lang: com.booru.app.core.i18n.AppLanguage): String = when (this) {
    AppPalette.MONET -> com.booru.app.core.i18n.Strings.tr(lang, "Monet", "Моне", "モネ", "莫奈", "모네", "مونيه")
    AppPalette.VIOLET -> com.booru.app.core.i18n.Strings.tr(lang, "Violet Dream", "Фиолетовый сон", "バイオレット", "紫梦", "바이올렛 드림", "حلم بنفسجي")
    AppPalette.SAKURA -> com.booru.app.core.i18n.Strings.tr(lang, "Sakura Pink", "Розовая сакура", "サクラピンク", "樱花粉", "사쿠라 핑크", "وردي ساكورا")
    AppPalette.OCEAN -> com.booru.app.core.i18n.Strings.tr(lang, "Ocean Blue", "Синий океан", "オーシャンブルー", "海洋蓝", "오션 블루", "أزرق المحيط")
    AppPalette.EMERALD -> com.booru.app.core.i18n.Strings.tr(lang, "Emerald Green", "Изумрудный", "エメラルド", "翡翠绿", "에메랄드 그린", "أخضر زمردي")
    AppPalette.SUNSET -> com.booru.app.core.i18n.Strings.tr(lang, "Sunset Amber", "Янтарный закат", "サンセット", "日落琥珀", "선셋 앰버", "كهرماني الغروب")
    AppPalette.GRAPHITE -> com.booru.app.core.i18n.Strings.tr(lang, "Graphite Mono", "Графит", "グラファイト", "石墨", "그래파이트", "جرافيت")
    AppPalette.AMOLED -> com.booru.app.core.i18n.Strings.tr(lang, "Midnight AMOLED", "Полночь AMOLED", "ミッドナイト AMOLED", "午夜 AMOLED", "미드나잇 AMOLED", "منتصف الليل AMOLED")
}

@androidx.compose.runtime.Immutable
data class TagRoles(val accent: Color, val container: Color, val onContainer: Color)

@Composable
fun com.booru.app.core.tags.TagCategory.roles(): TagRoles {
    val primary = MaterialTheme.colorScheme.primary
    val isDark = LocalIsDarkTheme.current
    return androidx.compose.runtime.remember(this, primary, isDark) {
        val harmonized = com.google.android.material.color.MaterialColors.harmonize(seed.toArgb(), primary.toArgb())
        val r = com.google.android.material.color.MaterialColors.getColorRoles(harmonized, !isDark)
        TagRoles(Color(r.accent), Color(r.accentContainer), Color(r.onAccentContainer))
    }
}
