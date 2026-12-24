package com.liuyao.demo.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.liuyao.demo.R

/** 排盘正文字体：内置 Noto Sans SC Regular/Medium 两个矢量字重子集（OFL）。 */
val LiuYaoSans = FontFamily(
    Font(R.font.noto_sans_sc_regular, weight = FontWeight.Normal),
    Font(R.font.noto_sans_sc_medium, weight = FontWeight.Medium),
)

/** 标题/卦象：Noto Serif SC 子集（OFL，静态 600）。 */
val LiuYaoSerif = FontFamily(
    Font(R.font.noto_serif_sc, weight = FontWeight.SemiBold),
)

private val MoonColors = darkColorScheme(
    primary = LiuYaoColors.Cinnabar,
    onPrimary = LiuYaoColors.Moon,
    primaryContainer = LiuYaoColors.CinnabarDeep,
    onPrimaryContainer = LiuYaoColors.Moon,
    secondary = LiuYaoColors.Gold,
    onSecondary = LiuYaoColors.Night,
    secondaryContainer = LiuYaoColors.GoldDeep,
    onSecondaryContainer = LiuYaoColors.GoldLight,
    tertiary = LiuYaoColors.Jade,
    onTertiary = LiuYaoColors.Night,
    tertiaryContainer = LiuYaoColors.JadeDeep,
    onTertiaryContainer = LiuYaoColors.JadeSoft,
    background = LiuYaoColors.Abyss,
    onBackground = LiuYaoColors.Moon,
    surface = LiuYaoColors.Deep,
    onSurface = LiuYaoColors.Moon,
    surfaceVariant = LiuYaoColors.JadeShadow,
    onSurfaceVariant = LiuYaoColors.Mist,
    outline = LiuYaoColors.Gold.copy(alpha = 0.35f),
    outlineVariant = LiuYaoColors.Hairline,
    error = LiuYaoColors.Cinnabar,
    onError = LiuYaoColors.Moon,
    scrim = LiuYaoColors.Night,
)

private val MoonTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = LiuYaoSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 44.sp,
        letterSpacing = 1.5.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = LiuYaoSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 34.sp,
        letterSpacing = 0.6.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = LiuYaoSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.4.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = LiuYaoSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.2.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.2.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.2.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.6.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ),
)

@Composable
fun LiuYaoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MoonColors,
        typography = MoonTypography,
        content = content,
    )
}
