package com.oceanharness.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/** 六套视觉语言。key 保持稳定，确保旧版本保存的外观设置可直接迁移。 */
enum class AppStyle(
    val key: String,
    val label: String,
    val description: String,
    /** 强制深色：无论系统深浅色都使用深色底 + 浅色字（如「夜空」）。 */
    val forceDark: Boolean = false,
) {
    DEFAULT("default", "澄明", "利落留白，清晰高效"),
    FRESH("fresh", "青野", "自然柔绿，轻松呼吸"),
    OCEAN("ocean", "深海", "静谧蓝色，专注沉浸"),
    PAPER("paper", "暖笺", "暖纸墨色，温润阅读"),
    NOVA("nova", "星轨", "明暗切角，未来节拍"),
    NIGHT("night", "夜空", "深色星幕，浅色文字", forceDark = true);

    companion object {
        fun fromKey(key: String): AppStyle = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

val LocalAppStyle = staticCompositionLocalOf { AppStyle.DEFAULT }

data class AppStylePreviewColors(
    val background: Color,
    val surface: Color,
    val primary: Color,
    val accent: Color,
)

private val DefaultLight = lightColorScheme(
    primary = Color(0xFF00677A),
    onPrimary = Color(0xFFF4FCFF),
    primaryContainer = Color(0xFFB2EBF5),
    onPrimaryContainer = Color(0xFF001F28),
    secondary = Color(0xFF4A626B),
    onSecondary = Color(0xFFF4FCFF),
    secondaryContainer = Color(0xFFCDE7ED),
    onSecondaryContainer = Color(0xFF051F26),
    tertiary = Color(0xFF5C5B7E),
    onTertiary = Color(0xFFFCF8FF),
    tertiaryContainer = Color(0xFFE2DFFF),
    onTertiaryContainer = Color(0xFF191837),
    background = Color(0xFFF4F8F9),
    onBackground = Color(0xFF171C1E),
    surface = Color(0xFFFBFCFC),
    onSurface = Color(0xFF171C1E),
    surfaceVariant = Color(0xFFDCE5E8),
    onSurfaceVariant = Color(0xFF3F484C),
    outline = Color(0xFF6F797D),
    outlineVariant = Color(0xFFBFC9CC),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFF8F7),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceTint = Color(0xFF00677A),
)

private val DefaultDark = darkColorScheme(
    primary = Color(0xFF84D2E4),
    onPrimary = Color(0xFF00363F),
    primaryContainer = Color(0xFF004E5C),
    onPrimaryContainer = Color(0xFFB2EBF5),
    secondary = Color(0xFFB1CBD3),
    onSecondary = Color(0xFF1C343C),
    secondaryContainer = Color(0xFF334A52),
    onSecondaryContainer = Color(0xFFCDE7ED),
    tertiary = Color(0xFFC5C3EB),
    onTertiary = Color(0xFF2E2D4D),
    tertiaryContainer = Color(0xFF444365),
    onTertiaryContainer = Color(0xFFE2DFFF),
    background = Color(0xFF0E1518),
    onBackground = Color(0xFFDEE3E5),
    surface = Color(0xFF151D20),
    onSurface = Color(0xFFDEE3E5),
    surfaceVariant = Color(0xFF3F484C),
    onSurfaceVariant = Color(0xFFBFC9CC),
    outline = Color(0xFF899397),
    outlineVariant = Color(0xFF3F484C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceTint = Color(0xFF84D2E4),
)

private val FreshLight = lightColorScheme(
    primary = Color(0xFF356A43),
    onPrimary = Color(0xFFF5FFF3),
    primaryContainer = Color(0xFFD5EFD8),
    onPrimaryContainer = Color(0xFF102815),
    secondary = Color(0xFF4B6A50),
    onSecondary = Color(0xFFF5FFF3),
    secondaryContainer = Color(0xFFD0E9D0),
    onSecondaryContainer = Color(0xFF0D2914),
    tertiary = Color(0xFF71652C),
    onTertiary = Color(0xFFFFFDF2),
    tertiaryContainer = Color(0xFFF4E9AE),
    onTertiaryContainer = Color(0xFF282300),
    background = Color(0xFFF3F7EF),
    onBackground = Color(0xFF192017),
    surface = Color(0xFFFBFCF7),
    onSurface = Color(0xFF192017),
    surfaceVariant = Color(0xFFDFE8D8),
    onSurfaceVariant = Color(0xFF424A3E),
    outline = Color(0xFF727B6D),
    outlineVariant = Color(0xFFC3CCBA),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFF8F7),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceTint = Color(0xFF356A43),
)

private val FreshDark = darkColorScheme(
    primary = Color(0xFFA9D7AD),
    onPrimary = Color(0xFF0D381A),
    primaryContainer = Color(0xFF28502F),
    onPrimaryContainer = Color(0xFFD5EFD8),
    secondary = Color(0xFFB2CBB1),
    onSecondary = Color(0xFF203723),
    secondaryContainer = Color(0xFF374E38),
    onSecondaryContainer = Color(0xFFD0E9D0),
    tertiary = Color(0xFFD7CC94),
    onTertiary = Color(0xFF393300),
    tertiaryContainer = Color(0xFF504A15),
    onTertiaryContainer = Color(0xFFF4E9AE),
    background = Color(0xFF11170F),
    onBackground = Color(0xFFE0E6D8),
    surface = Color(0xFF192017),
    onSurface = Color(0xFFE0E6D8),
    surfaceVariant = Color(0xFF424A3E),
    onSurfaceVariant = Color(0xFFC3CCBA),
    outline = Color(0xFF8D9685),
    outlineVariant = Color(0xFF424A3E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceTint = Color(0xFFA9D7AD),
)

private val OceanLight = lightColorScheme(
    primary = Color(0xFF175B8F),
    onPrimary = Color(0xFFF5FAFF),
    primaryContainer = Color(0xFFD2E5F5),
    onPrimaryContainer = Color(0xFF082438),
    secondary = Color(0xFF37667D),
    onSecondary = Color(0xFFF5FAFF),
    secondaryContainer = Color(0xFFC8E4F2),
    onSecondaryContainer = Color(0xFF082631),
    tertiary = Color(0xFF5E5A7D),
    onTertiary = Color(0xFFFCF8FF),
    tertiaryContainer = Color(0xFFE3DFF6),
    onTertiaryContainer = Color(0xFF1B1835),
    background = Color(0xFFEEF4F8),
    onBackground = Color(0xFF15232D),
    surface = Color(0xFFF8FBFD),
    onSurface = Color(0xFF15232D),
    surfaceVariant = Color(0xFFD8E3EB),
    onSurfaceVariant = Color(0xFF34434E),
    outline = Color(0xFF647681),
    outlineVariant = Color(0xFFB9C8D2),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFF8F7),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceTint = Color(0xFF175B8F),
)

private val OceanDark = darkColorScheme(
    primary = Color(0xFF8FC8ED),
    onPrimary = Color(0xFF0A354D),
    primaryContainer = Color(0xFF164D6D),
    onPrimaryContainer = Color(0xFFD2E5F5),
    secondary = Color(0xFFA3CBE0),
    onSecondary = Color(0xFF153646),
    secondaryContainer = Color(0xFF2B4C5D),
    onSecondaryContainer = Color(0xFFC8E4F2),
    tertiary = Color(0xFFC7C2E5),
    onTertiary = Color(0xFF302C4C),
    tertiaryContainer = Color(0xFF464264),
    onTertiaryContainer = Color(0xFFE3DFF6),
    background = Color(0xFF08141F),
    onBackground = Color(0xFFD8E6EF),
    surface = Color(0xFF102131),
    onSurface = Color(0xFFD8E6EF),
    surfaceVariant = Color(0xFF263E50),
    onSurfaceVariant = Color(0xFFB9C8D2),
    outline = Color(0xFF8297A5),
    outlineVariant = Color(0xFF263E50),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceTint = Color(0xFF8FC8ED),
)

private val PaperLight = lightColorScheme(
    primary = Color(0xFF824628),
    onPrimary = Color(0xFFFFF9F4),
    primaryContainer = Color(0xFFF3DCC9),
    onPrimaryContainer = Color(0xFF35190D),
    secondary = Color(0xFF755A47),
    onSecondary = Color(0xFFFFF9F4),
    secondaryContainer = Color(0xFFECDDCE),
    onSecondaryContainer = Color(0xFF2C1A10),
    tertiary = Color(0xFF6E6033),
    onTertiary = Color(0xFFFFFDF2),
    tertiaryContainer = Color(0xFFE9DFB7),
    onTertiaryContainer = Color(0xFF272107),
    background = Color(0xFFF3EEE4),
    onBackground = Color(0xFF2D2924),
    surface = Color(0xFFFBF7EE),
    onSurface = Color(0xFF2D2924),
    surfaceVariant = Color(0xFFE6DCCE),
    onSurfaceVariant = Color(0xFF5C5247),
    outline = Color(0xFF7B7064),
    outlineVariant = Color(0xFFD4C8B8),
    error = Color(0xFFAE3028),
    onError = Color(0xFFFFF8F7),
    errorContainer = Color(0xFFF9DCD6),
    onErrorContainer = Color(0xFF410E0A),
    surfaceTint = Color(0xFF824628),
)

private val PaperDark = darkColorScheme(
    primary = Color(0xFFE7AE8E),
    onPrimary = Color(0xFF4B2515),
    primaryContainer = Color(0xFF663B27),
    onPrimaryContainer = Color(0xFFF3DCC9),
    secondary = Color(0xFFD2BAA5),
    onSecondary = Color(0xFF402D20),
    secondaryContainer = Color(0xFF594233),
    onSecondaryContainer = Color(0xFFECDDCE),
    tertiary = Color(0xFFCDC39C),
    onTertiary = Color(0xFF3A3215),
    tertiaryContainer = Color(0xFF51482A),
    onTertiaryContainer = Color(0xFFE9DFB7),
    background = Color(0xFF211C18),
    onBackground = Color(0xFFEEE6DB),
    surface = Color(0xFF2B2420),
    onSurface = Color(0xFFEEE6DB),
    surfaceVariant = Color(0xFF574A40),
    onSurfaceVariant = Color(0xFFD4C8B8),
    outline = Color(0xFFA09183),
    outlineVariant = Color(0xFF574A40),
    error = Color(0xFFFFB4A8),
    onError = Color(0xFF680F09),
    errorContainer = Color(0xFF8C251D),
    onErrorContainer = Color(0xFFF9DCD6),
    surfaceTint = Color(0xFFE7AE8E),
)

private val NovaLight = lightColorScheme(
    primary = Color(0xFF435900),
    onPrimary = Color(0xFFFFFCF0),
    primaryContainer = Color(0xFFDDF79A),
    onPrimaryContainer = Color(0xFF1B2B00),
    secondary = Color(0xFF5A6148),
    onSecondary = Color(0xFFFCFDF5),
    secondaryContainer = Color(0xFFDEE6C8),
    onSecondaryContainer = Color(0xFF181E0C),
    tertiary = Color(0xFF8D3F2D),
    onTertiary = Color(0xFFFFF8F6),
    tertiaryContainer = Color(0xFFF8D7CB),
    onTertiaryContainer = Color(0xFF371309),
    background = Color(0xFFF2F3ED),
    onBackground = Color(0xFF191C16),
    surface = Color(0xFFFCFCF7),
    onSurface = Color(0xFF191C16),
    surfaceVariant = Color(0xFFE0E5D5),
    onSurfaceVariant = Color(0xFF454D3E),
    outline = Color(0xFF757D6C),
    outlineVariant = Color(0xFFC5CABA),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFF8F7),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceTint = Color(0xFF435900),
)

private val NovaDark = darkColorScheme(
    primary = Color(0xFFC4EF72),
    onPrimary = Color(0xFF253700),
    primaryContainer = Color(0xFF3A5000),
    onPrimaryContainer = Color(0xFFDDF79A),
    secondary = Color(0xFFC2CBAE),
    onSecondary = Color(0xFF2C341F),
    secondaryContainer = Color(0xFF434B35),
    onSecondaryContainer = Color(0xFFDEE6C8),
    tertiary = Color(0xFFF5B09A),
    onTertiary = Color(0xFF542013),
    tertiaryContainer = Color(0xFF713425),
    onTertiaryContainer = Color(0xFFF8D7CB),
    background = Color(0xFF11150F),
    onBackground = Color(0xFFE3E8DA),
    surface = Color(0xFF1A2016),
    onSurface = Color(0xFFE3E8DA),
    surfaceVariant = Color(0xFF454D3E),
    onSurfaceVariant = Color(0xFFC5CABA),
    outline = Color(0xFF8F9586),
    outlineVariant = Color(0xFF454D3E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceTint = Color(0xFFC4EF72),
)

// 夜空：深靛底 + 月光浅字，紫罗兰微光作强调色。
private val NightDark = darkColorScheme(
    primary = Color(0xFFC7C2FF),
    onPrimary = Color(0xFF2A2460),
    primaryContainer = Color(0xFF3F3A79),
    onPrimaryContainer = Color(0xFFE4E0FF),
    secondary = Color(0xFFC3C5DD),
    onSecondary = Color(0xFF2C2F45),
    secondaryContainer = Color(0xFF43465E),
    onSecondaryContainer = Color(0xFFE0E1F9),
    tertiary = Color(0xFFE3B5C8),
    onTertiary = Color(0xFF442837),
    tertiaryContainer = Color(0xFF5D3D4E),
    onTertiaryContainer = Color(0xFFFFD9E6),
    background = Color(0xFF0B0F1E),
    onBackground = Color(0xFFE2E4F5),
    surface = Color(0xFF141A2E),
    onSurface = Color(0xFFE2E4F5),
    surfaceVariant = Color(0xFF2A3050),
    onSurfaceVariant = Color(0xFFC3C6E0),
    outline = Color(0xFF8B90B0),
    outlineVariant = Color(0xFF2A3050),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceTint = Color(0xFFC7C2FF),
)

internal fun colorsFor(style: AppStyle, dark: Boolean) = when (style) {
    AppStyle.DEFAULT -> if (dark) DefaultDark else DefaultLight
    AppStyle.FRESH -> if (dark) FreshDark else FreshLight
    AppStyle.OCEAN -> if (dark) OceanDark else OceanLight
    AppStyle.PAPER -> if (dark) PaperDark else PaperLight
    AppStyle.NOVA -> if (dark) NovaDark else NovaLight
    // 夜空恒为深色；浅色分支仅用于预览兜底，运行期由 forceDark 覆盖。
    AppStyle.NIGHT -> NightDark
}

fun appStyleColor(style: AppStyle): Color = colorsFor(style, dark = style.forceDark).primary

fun appStylePreviewColors(style: AppStyle, dark: Boolean = false): AppStylePreviewColors {
    val colors = colorsFor(style, dark = dark || style.forceDark)
    return AppStylePreviewColors(
        background = colors.background,
        surface = colors.surface,
        primary = colors.primary,
        accent = colors.tertiary,
    )
}

private fun shapesFor(style: AppStyle): Shapes = when (style) {
    AppStyle.DEFAULT -> Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )
    AppStyle.FRESH -> Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(18.dp),
        medium = RoundedCornerShape(22.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )
    AppStyle.OCEAN -> Shapes(
        extraSmall = RoundedCornerShape(5.dp),
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(26.dp),
    )
    AppStyle.PAPER -> Shapes(
        extraSmall = RoundedCornerShape(3.dp),
        small = RoundedCornerShape(6.dp),
        medium = RoundedCornerShape(10.dp),
        large = RoundedCornerShape(14.dp),
        extraLarge = RoundedCornerShape(18.dp),
    )
    AppStyle.NOVA -> Shapes(
        extraSmall = CutCornerShape(4.dp),
        small = CutCornerShape(8.dp),
        medium = CutCornerShape(12.dp),
        large = CutCornerShape(16.dp),
        extraLarge = CutCornerShape(20.dp),
    )
    AppStyle.NIGHT -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(30.dp),
    )
}

private fun typographyFor(style: AppStyle): Typography {
    val base = Typography()
    return when (style) {
        AppStyle.DEFAULT -> base.copy(
            headlineSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 25.sp,
                lineHeight = 32.sp,
            ),
            titleLarge = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 21.sp,
                lineHeight = 28.sp,
            ),
            titleMedium = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            ),
            titleSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
            bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
            labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
            labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
        )
        AppStyle.FRESH -> base.copy(
            headlineSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                lineHeight = 34.sp,
            ),
            titleLarge = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                lineHeight = 29.sp,
            ),
            titleMedium = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                lineHeight = 24.sp,
            ),
            titleSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            ),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 25.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
            bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
            labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
            labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp),
        )
        AppStyle.OCEAN -> base.copy(
            headlineSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 26.sp,
                lineHeight = 34.sp,
                letterSpacing = 0.4.sp,
            ),
            titleLarge = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 23.sp,
                lineHeight = 30.sp,
                letterSpacing = 0.3.sp,
            ),
            titleMedium = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 17.sp,
                lineHeight = 24.sp,
            ),
            titleSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 23.sp),
            bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 19.sp),
            labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
            labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp),
        )
        AppStyle.PAPER -> base.copy(
            headlineSmall = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 27.sp,
                lineHeight = 35.sp,
            ),
            titleLarge = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 32.sp,
            ),
            titleMedium = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                lineHeight = 26.sp,
            ),
            titleSmall = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            ),
            bodyLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = 17.sp, lineHeight = 27.sp),
            bodyMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = 14.sp, lineHeight = 23.sp),
            bodySmall = TextStyle(fontFamily = FontFamily.Serif, fontSize = 12.sp, lineHeight = 19.sp),
            labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
            labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp),
        )
        AppStyle.NOVA -> base.copy(
            headlineSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Black,
                fontSize = 26.sp,
                lineHeight = 31.sp,
                letterSpacing = (-0.2).sp,
            ),
            titleLarge = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Black,
                fontSize = 22.sp,
                lineHeight = 27.sp,
                letterSpacing = (-0.2).sp,
            ),
            titleMedium = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                lineHeight = 21.sp,
            ),
            titleSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                lineHeight = 18.sp,
            ),
            bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 23.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
            bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
            labelLarge = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                letterSpacing = 0.6.sp,
            ),
            labelMedium = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.8.sp,
            ),
        )
        AppStyle.NIGHT -> base.copy(
            headlineSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 25.sp,
                lineHeight = 33.sp,
                letterSpacing = 0.2.sp,
            ),
            titleLarge = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                lineHeight = 29.sp,
            ),
            titleMedium = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 23.sp,
            ),
            titleSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 25.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
            bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
            labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
            labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp),
        )
    }
}

@Composable
fun appMessageBubbleShape(): Shape = when (LocalAppStyle.current) {
    AppStyle.DEFAULT -> RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
    AppStyle.FRESH -> RoundedCornerShape(24.dp, 24.dp, 8.dp, 24.dp)
    AppStyle.OCEAN -> RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
    AppStyle.PAPER -> RoundedCornerShape(10.dp, 10.dp, 2.dp, 10.dp)
    AppStyle.NOVA -> CutCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 2.dp, bottomStart = 16.dp)
    AppStyle.NIGHT -> RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
}

@Composable
fun OceanHarnessTheme(
    style: AppStyle = AppStyle.DEFAULT,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // 强制深色的风格（夜空）忽略系统深浅色，始终使用深色底 + 浅色字。
    val effectiveDark = darkTheme || style.forceDark
    val colors = colorsFor(style, effectiveDark)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !effectiveDark
                isAppearanceLightNavigationBars = !effectiveDark
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalAppStyle provides style) {
        MaterialTheme(
            colorScheme = colors,
            typography = typographyFor(style),
            shapes = shapesFor(style),
            content = content,
        )
    }
}
