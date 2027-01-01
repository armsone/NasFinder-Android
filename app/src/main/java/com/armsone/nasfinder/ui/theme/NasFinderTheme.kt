package com.armsone.nasfinder.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.armsone.nasfinder.R
import com.armsone.nasfinder.model.AppTheme
import com.armsone.nasfinder.model.InterfaceIconPack
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import kotlin.math.pow

val BrowserOrange = Color(0xFFFF9500)

/**
 * One theme's semantic colours (HOME-VISUAL-EXECUTION-2232 §4, opaque sRGB, identical on Apple). [solidAction] is the
 * filled-CTA background carrying [onAccent]. [secondaryAlt] is the quieter secondary used for playground/detail
 * surfaces; it defaults to [secondary] so themes without a separate muted step keep one value.
 */
@Immutable
data class ThemePalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val elevated: Color,
    val border: Color,
    val text: Color,
    val secondary: Color,
    val accent: Color,
    val selected: Color,
    val danger: Color,
    val pressed: Color,
    val onAccent: Color,
    val solidAction: Color = accent,
    /** Caution text/icon colour (always paired with a symbol and words, never colour alone); readable on `surface`. */
    val warn: Color = Color(0xFF8A5A00),
    val secondaryAlt: Color = secondary,
) {
    /** The second surface step (the theme's pressed/raised panel tone). */
    val surface2: Color get() = pressed

    /** The inset panel tone distinct from the page surface. */
    val panel: Color get() = elevated
}

private fun palette(
    isDark: Boolean, background: Long, surface: Long, elevated: Long, border: Long, text: Long, secondary: Long,
    accent: Long, selected: Long, danger: Long, pressed: Long, onAccent: Long, solidAction: Long = accent,
    warn: Long = if (isDark) 0xFFE5B85C else 0xFF8A5A00, secondaryAlt: Long = secondary,
) = ThemePalette(
    isDark, Color(background), Color(surface), Color(elevated), Color(border), Color(text), Color(secondary),
    Color(accent), Color(selected), Color(danger), Color(pressed), Color(onAccent), Color(solidAction), Color(warn),
    Color(secondaryAlt),
)

// 라이트·나이트 값은 놀이터(병기스타일) 팔레트와 같다.
private val LightPalette = palette(
    isDark = false,
    background = 0xFFF7EFE3,
    surface = 0xFFFFFDF8,
    elevated = 0xFFFFFAF1,
    border = 0xFFE8D8C0,
    text = 0xFF2A1F16,
    secondary = 0xFF55422F,
    accent = 0xFF9A4A12,
    selected = 0xFFF6DFC0,
    danger = 0xFFA3204A,
    pressed = 0xFFF0E2CC,
    onAccent = 0xFFFFFFFF,
)

private val NightPalette = palette(
    isDark = true,
    background = 0xFF0C1420,
    surface = 0xFF162337,
    elevated = 0xFF121C2B,
    border = 0xFF20324A,
    text = 0xFFE3EDF7,
    secondary = 0xFFB3C4D6,
    accent = 0xFF4CC2E6,
    selected = 0xFF12324A,
    danger = 0xFFF28B82,
    pressed = 0xFF1C2D44,
    onAccent = 0xFF04202B,
    warn = 0xFFF0B45C,
)

private val UltronPalette = palette(
    isDark = true,
    background = 0xFF121316,
    surface = 0xFF202328,
    elevated = 0xFF1A1C20,
    border = 0xFF2B2E34,
    text = 0xFFE6E7EA,
    secondary = 0xFF8E929B,
    secondaryAlt = 0xFFB8BBC2,
    accent = 0xFFF2566A,
    selected = 0xFF3A1A20,
    danger = 0xFFFF9A9A,
    pressed = 0xFF272A30,
    onAccent = 0xFF1A0508,
    solidAction = 0xFFF2566A,
    warn = 0xFFE8A24F,
)

/** Snapshot state: everything that resolved the automatic palette redraws when the device OS mode changes. */
private var systemIsDark by mutableStateOf(false)

fun paletteFor(theme: AppTheme): ThemePalette = paletteFor(theme, systemIsDark)

/** Automatic mode follows the device OS light/dark setting; the other themes ignore it. */
fun paletteFor(theme: AppTheme, systemDark: Boolean): ThemePalette = when (theme) {
    AppTheme.AUTOMATIC -> if (systemDark) NightPalette else LightPalette
    AppTheme.LIGHT -> LightPalette
    AppTheme.NIGHT -> NightPalette
    AppTheme.ULTRON -> UltronPalette
}

object ThemeVectors {
    val Light: ImageVector by lazy {
        ImageVector.Builder(
            name = "ThemeLight",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            // <circle cx="12" cy="12" r="3.8"/>
            addPath(
                pathData = addPathNodes("M 12 8.2 a 3.8 3.8 0 1 0 0.001 0 Z"),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            // <path d="M12 3.5v2.2M12 18.3v2.2M3.5 12h2.2M18.3 12h2.2M6 6l1.6 1.6M16.4 16.4L18 18M6 18l1.6-1.6M16.4 7.6L18 6"/>
            addPath(
                pathData = addPathNodes("M 12 3.5 v 2.2 M 12 18.3 v 2.2 M 3.5 12 h 2.2 M 18.3 12 h 2.2 M 6 6 l 1.6 1.6 M 16.4 16.4 L 18 18 M 6 18 l 1.6 -1.6 M 16.4 7.6 L 18 6"),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    val Dark: ImageVector by lazy {
        ImageVector.Builder(
            name = "ThemeDark",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            // <path d="M19.5 14.6A8 8 0 0 1 9.4 4.5a8 8 0 1 0 10.1 10.1z"/>
            addPath(
                pathData = addPathNodes("M 19.5 14.6 A 8 8 0 0 1 9.4 4.5 a 8 8 0 1 0 10.1 10.1 Z"),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    val Ultron: ImageVector by lazy {
        ImageVector.Builder(
            name = "ThemeUltron",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            // <path d="M6 4h12l2.5 5v6l-4 5h-9l-4-5V9z"/>
            addPath(
                pathData = addPathNodes("M 6 4 h 12 l 2.5 5 v 6 l -4 5 h -9 l -4 -5 V 9 Z"),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            // <path d="M7.4 10.4l3.6 1.3-.3 1.4-3.3-.9zM16.6 10.4L13 11.7l.3 1.4 3.3-.9z" fill="currentColor" stroke="none"/>
            addPath(
                pathData = addPathNodes("M 7.4 10.4 l 3.6 1.3 l -0.3 1.4 l -3.3 -0.9 Z M 16.6 10.4 L 13 11.7 l 0.3 1.4 l 3.3 -0.9 Z"),
                fill = SolidColor(Color.White),
            )
            // <path d="M9.5 16.5h5" stroke-width="1.4"/>
            addPath(
                pathData = addPathNodes("M 9.5 16.5 h 5"),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }

    fun vectorFor(theme: AppTheme): ImageVector = when (theme) {
        AppTheme.AUTOMATIC -> Light
        AppTheme.LIGHT -> Light
        AppTheme.NIGHT -> Dark
        AppTheme.ULTRON -> Ultron
    }
}

val LocalNasFinderTheme = staticCompositionLocalOf { AppTheme.LIGHT }
val LocalThemePalette = staticCompositionLocalOf { LightPalette }
val LocalInterfaceIconPack = staticCompositionLocalOf { InterfaceIconPack.REALISTIC }

/**
 * Bundled, unmodified Pretendard v1.3.9 static OTFs (SIL OFL 1.1, assets/licenses/Pretendard-OFL-1.1.txt). Each weight is
 * bound to its own file explicitly (the Medium/SemiBold name tables use separate legacy families, so no name lookup).
 */
val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_semibold, FontWeight.SemiBold),
    Font(R.font.pretendard_bold, FontWeight.Bold),
)

/** No synthetic weight, no legacy font padding; line height centred without trimming so glyph tops/bottoms never clip. */
private fun pretendard(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Pretendard,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    fontWeight = weight,
    fontSynthesis = FontSynthesis.None,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/**
 * Approved-proposal role defaults. Reuses unified Pretendard type hierarchy across themes:
 * Titles 20/26 semibold, sections 17/24 semibold, body 16/23, action 15/21 medium, secondary 13/19, metadata 12/17.
 * sp keeps the user's Android font scale.
 */
object PorcelainType {
    val Brand = pretendard(22, 28, FontWeight.Bold)
    val LargeHeading = pretendard(20, 26, FontWeight.SemiBold)
    val Title = pretendard(20, 26, FontWeight.SemiBold)
    val Section = pretendard(17, 24, FontWeight.SemiBold)
    val Row = pretendard(15, 21, FontWeight.Medium)
    val Action = pretendard(15, 21, FontWeight.Medium)
    val BodyPrimary = pretendard(16, 23)
    val Body = pretendard(16, 23)
    val Secondary = pretendard(13, 19)
    val Caption = pretendard(13, 19)
    val Meta = pretendard(12, 17)
    val Metadata = pretendard(12, 17)
    val Badge = pretendard(10, 13, FontWeight.SemiBold)
    val StateTitle = pretendard(20, 26, FontWeight.SemiBold)
}

/** Home direct roles: size / line height / weight with improved legibility. */
object HomeType {
    val Brand = pretendard(22, 28, FontWeight.Bold)
    val Section = pretendard(20, 26, FontWeight.SemiBold)
    val Source = pretendard(15, 21, FontWeight.Medium)
    val Action = pretendard(15, 21, FontWeight.Medium)
    val Body = pretendard(16, 23)
    val Description = pretendard(13, 19)
    val Secondary = pretendard(13, 19)
    val Caption = pretendard(12, 17)
    val Metadata = pretendard(12, 17)
    /** Favorite shelf caption 11/400 (line 14), centered under the 52 cover in the 68 column. */
    val FavoriteCaption = pretendard(11, 14)
    val Tertiary = pretendard(12, 17)
    val Badge = pretendard(10, 13, FontWeight.SemiBold)
    val Cta = pretendard(16, 22, FontWeight.SemiBold)
    val Compact = pretendard(14, 20, FontWeight.Medium)
}

/**
 * One Material typography for phones: titles 20/26, sections 17/24, body 16/23,
 * action 15/21, secondary 13/19, metadata 12/17 on Pretendard.
 */
private val NasFinderTypography = Typography().let { base ->
    fun TextStyle.onPretendard() = copy(
        fontFamily = Pretendard,
        fontSynthesis = FontSynthesis.None,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    Typography(
        displayLarge = base.displayLarge.onPretendard(),
        displayMedium = base.displayMedium.onPretendard(),
        displaySmall = base.displaySmall.onPretendard(),
        headlineLarge = base.headlineLarge.onPretendard(),
        headlineMedium = base.headlineMedium.onPretendard(),
        headlineSmall = base.headlineSmall.onPretendard(),
        titleLarge = PorcelainType.LargeHeading,
        titleMedium = PorcelainType.Section,
        titleSmall = PorcelainType.Row,
        bodyLarge = pretendard(17, 24),
        bodyMedium = pretendard(16, 23),
        bodySmall = PorcelainType.Secondary,
        labelLarge = PorcelainType.Action,
        labelMedium = PorcelainType.Secondary,
        labelSmall = PorcelainType.Meta,
    )
}

/**
 * Compact Material typography for unfolded foldables (e.g. TriFold ~792dp) and tablets
 * (smallestScreenWidthDp >= 600dp): title 18/24, section 16/22, body 14/20, secondary 12/17,
 * action 13/19, metadata 11/16 on Pretendard. Supports user font scale via sp.
 */
private val NasFinderCompactTabletTypography = Typography().let { base ->
    fun TextStyle.onPretendard() = copy(
        fontFamily = Pretendard,
        fontSynthesis = FontSynthesis.None,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    Typography(
        displayLarge = base.displayLarge.onPretendard(),
        displayMedium = base.displayMedium.onPretendard(),
        displaySmall = base.displaySmall.onPretendard(),
        headlineLarge = base.headlineLarge.onPretendard(),
        headlineMedium = base.headlineMedium.onPretendard(),
        headlineSmall = base.headlineSmall.onPretendard(),
        titleLarge = pretendard(18, 24, FontWeight.SemiBold),
        titleMedium = pretendard(16, 22, FontWeight.SemiBold),
        titleSmall = pretendard(14, 20, FontWeight.Medium),
        bodyLarge = pretendard(15, 21),
        bodyMedium = pretendard(14, 20),
        bodySmall = pretendard(12, 17),
        labelLarge = pretendard(13, 19, FontWeight.Medium),
        labelMedium = pretendard(12, 17),
        labelSmall = pretendard(11, 16),
    )
}

/**
 * Every selectable theme shares the one unified (former Porcelain) layout and typography; themes differ only in colour.
 * Layout branches ask this instead of comparing against a single theme id, so no theme falls back to a legacy layout.
 */
@Suppress("UNUSED_PARAMETER")
fun usesUnifiedLayout(theme: AppTheme): Boolean = true

/** Current theme's semantic palette (same values as the Material roles below, plus accent/selected/pressed/danger). */
@Composable
fun themePalette(): ThemePalette = LocalThemePalette.current

/** Folder glyph tint: the theme's primary text colour (Graphite in the light themes). */
fun folderColor(theme: AppTheme): Color = paletteFor(theme).text

@Composable
fun NasFinderTheme(theme: AppTheme, iconPack: InterfaceIconPack = InterfaceIconPack.REALISTIC, content: @Composable () -> Unit) {
    // 첫 화면을 그리기 전에 기기 OS 모드를 읽는다. 앱에서 고른 테마는 이 값에 섞이지 않는다.
    systemIsDark = isSystemInDarkTheme()
    val p = paletteFor(theme)
    val dark = p.isDark
    val configuration = LocalConfiguration.current
    val isTablet = configuration.smallestScreenWidthDp >= 600
    val activeTypography = if (isTablet) NasFinderCompactTabletTypography else NasFinderTypography
    // Every app-owned Material role is mapped so no Material baseline (purple) default leaks into any theme.
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val themedScheme = base.copy(
        primary = p.solidAction,
        onPrimary = p.onAccent,
        primaryContainer = p.selected,
        onPrimaryContainer = p.text,
        inversePrimary = p.accent,
        secondary = p.text,
        onSecondary = p.background,
        secondaryContainer = p.selected,
        onSecondaryContainer = p.text,
        tertiary = p.solidAction,
        onTertiary = p.onAccent,
        tertiaryContainer = p.selected,
        onTertiaryContainer = p.text,
        background = p.background,
        onBackground = p.text,
        surface = p.surface,
        onSurface = p.text,
        surfaceVariant = p.elevated,
        onSurfaceVariant = p.secondary,
        surfaceTint = Color.Transparent,
        inverseSurface = p.text,
        inverseOnSurface = p.surface,
        error = p.danger,
        onError = if (dark) p.background else Color.White,
        errorContainer = p.selected,
        onErrorContainer = p.text,
        outline = p.secondary,
        outlineVariant = p.border,
        surfaceBright = p.elevated,
        surfaceDim = p.background,
        surfaceContainerLowest = p.surface,
        surfaceContainerLow = p.surface,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.elevated,
        surfaceContainerHighest = p.elevated,
    )
    val activity = LocalContext.current as? Activity
    SideEffect {
        activity?.window?.let {
            it.statusBarColor = Color.Transparent.toArgb()
            it.navigationBarColor = Color.Transparent.toArgb()
            WindowCompat.getInsetsController(it, it.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalNasFinderTheme provides theme, LocalThemePalette provides p, LocalInterfaceIconPack provides iconPack) {
        MaterialTheme(
            colorScheme = themedScheme,
            typography = activeTypography,
        ) {
            // Transparent Scaffolds resolve their content colour from here; without it uncoloured text falls back to black.
            CompositionLocalProvider(LocalContentColor provides p.text, content = content)
        }
    }
}

fun serviceColor(identifier: String, theme: AppTheme): Color {
    val base = when (identifier) {
        "SYNOLOGY" -> Color(0xFF0067E6); "SFTP" -> Color(0xFF218739)
        "SMB" -> Color(0xFF0F6CBD); "WEBDAV" -> Color(0xFF6554C0)
        "FTP" -> Color(0xFFE87500); "DROPBOX" -> Color(0xFF0061FF)
        "ONEDRIVE" -> Color(0xFF0078D4); "GOOGLE_DRIVE" -> Color(0xFF34A853)
        "WEBHARD" -> Color(0xFF5856D6)
        else -> Color(0xFF64748B)
    }
    // Light themes pull the brand colours slightly toward graphite text, dark themes slightly toward their light text.
    val p = paletteFor(theme)
    val target = p.text to if (p.isDark) .08f else .12f
    return Color(
        red = base.red + (target.first.red - base.red) * target.second,
        green = base.green + (target.first.green - base.green) * target.second,
        blue = base.blue + (target.first.blue - base.blue) * target.second,
        alpha = 1f,
    )
}

/** Mirrors ThemeServiceStyle's black/white contrast choice for filled service badges. */
fun serviceForegroundColor(identifier: String, theme: AppTheme): Color {
    val color = serviceColor(identifier, theme)
    fun linearized(component: Float): Double {
        val value = component.toDouble()
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }
    val luminance = 0.2126 * linearized(color.red) +
        0.7152 * linearized(color.green) +
        0.0722 * linearized(color.blue)
    val whiteContrast = 1.05 / (luminance + 0.05)
    val blackContrast = (luminance + 0.05) / 0.05
    return if (blackContrast >= whiteContrast) Color.Black else Color.White
}

/** File metadata: the theme's secondary text. */
@Composable
fun fileMetaColor(): Color = themePalette().secondary

/** Thumbnail well: the theme's surface. */
@Composable
fun thumbnailSurfaceColor(): Color = themePalette().surface

/** Thumbnail hairline: the theme's border. */
@Composable
fun thumbnailBorderColor(): Color = themePalette().border
