package com.liuyao.demo.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 「月下问爻」设计令牌。
 *
 * 三种颜色各司其职：
 * - 朱砂 = 行动（印章按钮）；
 * - 青玉 = 正在发生（传感器、进度、灵光）；
 * - 古金 = 神圣内容（铜钱、卦爻）。
 */
object LiuYaoColors {
    val Night = Color(0xFF05090B)
    val Abyss = Color(0xFF071014)
    val Deep = Color(0xFF0C1A1D)
    val JadeShadow = Color(0xFF132B2C)

    val Moon = Color(0xFFF2E9D8)
    val Mist = Color(0xFF9BB0AB)
    val Muted = Color(0xFF6F817C)

    val Jade = Color(0xFF4FD1C1)
    val JadeDeep = Color(0xFF2E6E67)
    val JadeSoft = Color(0xFFA8E6DA)

    val Gold = Color(0xFFD6B36A)
    val GoldLight = Color(0xFFEBD39E)
    val GoldDeep = Color(0xFF8A6A1F)

    val Cinnabar = Color(0xFFC65346)
    val CinnabarDeep = Color(0xFF7A2C27)

    val Glass = Color(0xCC0A1415)
    val GlassBorder = Color(0x38D6B36A)
    val Hairline = Color(0x2ED6B36A)
}

object LiuYaoDimens {
    val ScreenGutter = 24.dp
    val OrbSize = 312.dp
    val OrbSizeSmall = 264.dp
    val ButtonHeight = 64.dp
    val CardRadius = 40.dp
    val ButtonRadius = 32.dp

    val Space4 = 4.dp
    val Space8 = 8.dp
    val Space12 = 12.dp
    val Space16 = 16.dp
    val Space24 = 24.dp
    val Space32 = 32.dp
    val Space48 = 48.dp
}

object LiuYaoType {
    val Display = 34.sp
    val Title = 24.sp
    val Headline = 20.sp
    val Body = 15.sp
    val Caption = 12.sp
    val Micro = 10.sp
}
