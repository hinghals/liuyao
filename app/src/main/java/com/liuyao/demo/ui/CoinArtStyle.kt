package com.liuyao.demo.ui

import android.graphics.Typeface
import com.liuyao.demo.physics.Vec3
import kotlin.math.sqrt

/**
 * 铜钱绘制用的色阶、几何比例和缓存阈值。
 *
 * 从 `CoinArt` 拆出来，一是让绘制类留在 400 行以内，二是这些常量本身就是
 * "币面设计规格"，和绘制流程分开更好改。
 */

/** 光源方向（世界系）：左上前方。 */
internal val LIGHT_DIR: Vec3 = Vec3(-0.42f, 0.52f, 0.74f).let { v ->
    val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
    Vec3(v.x / len, v.y / len, v.z / len)
}

internal val TEXT_TYPEFACE: Typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)

// 铜的色阶（ARGB）
internal const val BRASS_LIGHT = 0xFFF0DCA6.toInt()
internal const val BRASS_MID = 0xFFC9A227.toInt()
internal const val BRASS_DIM = 0xFFB08A3E.toInt()
internal const val BRASS_DARK = 0xFF6E5210.toInt()
internal const val BRASS_SIDE = 0xFF7A5C16.toInt()
internal const val BRASS_HIGHLIGHT = 0xFFFBF0CC.toInt()
internal const val BRASS_RELIEF = 0xFFE2C273.toInt()
internal const val BRASS_SHADOW = 0xFF4A3608.toInt()

/** 方孔半边长（单位半径）：3mm / 11mm。 */
internal const val HOLE_HALF = 0.2727f

/** 两卦的竖向中心：环带正中。 */
internal const val QIAN_Y = 0.585f
internal const val KUN_Y = -0.585f

internal const val BAR_HALF_WIDTH = 0.30f
internal const val BAR_HEIGHT = 0.075f
internal const val BAR_GAP = 0.090f

internal const val RIM_WIDTH = 0.045f
internal const val HOLE_BEVEL = 0.022f

/** 外缘内边界，环带的外端。 */
internal const val RIM_INNER = 0.90f

/** 八个字统一的字号（以币半径为 1）。 */
internal const val GLYPH_SIZE = 0.40f

/** 量墨迹用的参考字号（够大才有精度）。 */
internal const val GLYPH_REF_SIZE = 200f

/** 浮雕的高光/阴影偏移（单位半径）。 */
internal const val RELIEF_OFFSET = 0.014f

/** 侧壁厚度（单位半径）。 */
internal const val EDGE_THICKNESS = 0.05f

/** 渐变缓存阈值；超过它才重建 shader。 */
internal const val SHADER_EPS = 0.02f

internal val FACE_STOPS = floatArrayOf(0f, 0.50f, 1f)

internal val SPEC_STOPS = floatArrayOf(0f, 0.42f, 1f)
