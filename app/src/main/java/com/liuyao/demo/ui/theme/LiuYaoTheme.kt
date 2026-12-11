package com.liuyao.demo.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 视觉基调：宣纸、墨、朱砂。
 *
 * 三个颜色各司其职：
 * - 宣纸（背景）与深墨（正文）承担可读性；
 * - 朱砂只给"正在发生"和"老爻"用——它是注意力颜色，不能铺开。
 *
 * 标题用衬线（安卓上的衬线中文是 Noto Serif CJK），正文用无衬线，
 * 古籍感靠标题和留白，不靠把全文做成宋体。
 */
private val Paper = Color(0xFFF4EFE4)
private val PaperDeep = Color(0xFFEAE2D2)
private val Ink = Color(0xFF2B2622)
private val InkSoft = Color(0xFF6B6357)
private val Vermilion = Color(0xFFA63A2E)
private val GoldOchre = Color(0xFFB08A3E)

private val LightColors = lightColorScheme(
    primary = Vermilion,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF3DDD7),
    onPrimaryContainer = Color(0xFF4A1611),
    secondary = GoldOchre,
    onSecondary = Color.White,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = PaperDeep,
    onSurfaceVariant = InkSoft,
    outline = Color(0xFFC9BFA9),
    error = Vermilion,
    onError = Color.White,
)

private val LiuYaoTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        letterSpacing = 3.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 21.sp,
        letterSpacing = 1.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        letterSpacing = 0.5.sp,
    ),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
)

@Composable
fun LiuYaoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = LiuYaoTypography,
        content = content,
    )
}
