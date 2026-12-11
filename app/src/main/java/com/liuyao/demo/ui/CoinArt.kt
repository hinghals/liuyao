package com.liuyao.demo.ui

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.withTranslation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.liuyao.demo.application.CoinPose
import com.liuyao.demo.physics.Quat
import com.liuyao.demo.physics.Vec3
import com.liuyao.demo.physics.rotate
import com.liuyao.demo.physics.rotateInv
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 用纯代码画的方孔圆钱（3D 姿态投影，正交相机）。
 *
 * **核心做法**：币面是平面，正交投影下平面的像是一个**仿射变换**——
 * 矩阵的两列就是币体 x/y 轴在屏幕上的像。把「单位圆 + 图案 + 文字」用这个矩阵
 * 变换后交给 canvas，图案与文字就会精确跟随姿态。
 *
 * **真实感**来自光：金属外观由高光方向与入射角决定，所以
 * 1. 光方向转到币体坐标里，币面沿"光在面内的投影"做三色金属渐变；
 * 2. 高光位置随光走，强度按朗伯项的平方（菲涅尔的粗略近似）；
 * 3. 倾斜时把币身沿倾斜方向偏移画一层暗铜，露出"侧壁厚度"；
 * 4. 文字与爻线是**浮雕**：高光朝光、阴影背光；
 * 5. 方孔是**透空**的（圆减去方孔），孔内不填任何颜色。
 *
 * 阳面（体 +z）：乾卦上、坤卦下。阴面（体 −z）：八卦名按先天序排八方。
 */
class CoinArt {

    // ---------------------------------------------------------------- 画笔

    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BRASS_SIDE }
    private val specPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    private val inkBounds = android.graphics.Rect()

    // 每帧复用的临时对象：3 枚币 × 60fps，别在绘制路径里新建
    private val tmpMatrix = Matrix()
    private val matrixValues = FloatArray(9)
    private val holeScreenPath = Path()
    private val shadowPathTmp = Path()
    private val tmpRect = RectF()

    /** 字的墨迹偏移缓存（字号固定，只需量一次）。 */
    private val glyphOffsetCache = HashMap<String, FloatArray>()

    // 渐变缓存（方向/亮度几乎不变的帧直接复用）
    private var faceShader: Shader? = null
    private var lastDx = 2f
    private var lastDy = 2f
    private var lastLambert = -1f
    private var lastFaceUp = true

    // 高光/外缘渐变缓存
    private var specShader: Shader? = null
    private var rimShader: Shader? = null
    private var lastSpecDx = 2f
    private var lastSpecDy = 2f
    private var lastSpecAmt = -1f

    // 阴影路径缓存：币不动就不重算 Path.op（布尔运算很贵）
    private val shadowCacheKey = FloatArray(3) { Float.NaN }
    private val shadowCache = Array(3) { Path() }

    private val reliefShadowText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = BRASS_SHADOW
        textAlign = Paint.Align.LEFT
    }
    private val reliefLightText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = BRASS_HIGHLIGHT
        textAlign = Paint.Align.LEFT
    }
    private val reliefBodyText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = BRASS_RELIEF
        textAlign = Paint.Align.LEFT
    }

    private val reliefShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BRASS_SHADOW }
    private val reliefLight = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BRASS_HIGHLIGHT }
    private val reliefBody = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BRASS_RELIEF }

    // ---------------------------------------------------------------- 几何

    /** 单位圆（币身外轮廓）。 */
    private val body = Path().apply { addCircle(0f, 0f, 1f, Path.Direction.CW) }

    /** 方孔（单位：半径的 0.2727 = 3mm/11mm）。 */
    private val hole = Path().apply {
        val h = HOLE_HALF
        moveTo(-h, -h); lineTo(h, -h); lineTo(h, h); lineTo(-h, h); close()
    }

    /** 币身 = 圆 **减去** 方孔：孔要真的透空，不能填色。 */
    private val ring = Path().apply {
        addPath(body)
        op(hole, Path.Op.DIFFERENCE)
    }

    /** 阳面：乾（三连）在上、坤（六断）在下。 */
    private val yang = buildYang()

    /**
     * 阴面八字的方位（顺时针，从正上开始）：乾 兑 离 震，然后 坤 艮 坎 巽。
     */
    private val yinGlyphs: List<Pair<String, Float>> = listOf(
        "乾" to 90f,
        "兑" to 45f,
        "离" to 0f,
        "震" to -45f,
        "坤" to -90f,
        "艮" to -135f,
        "坎" to 180f,
        "巽" to 135f,
    )

    // ---------------------------------------------------------------- 绘制

    fun DrawScope.drawCoin(
        pose: CoinPose,
        cx: Float,
        cy: Float,
        radiusPx: Float,
        alpha: Float,
        slot: Int,
    ) {
        if (alpha <= 0.01f) return

        val q = Quat(pose.qw, pose.qx, pose.qy, pose.qz)
        val u = rotate(q, Vec3(1f, 0f, 0f))
        val v = rotate(q, Vec3(0f, 1f, 0f))
        val n = rotate(q, Vec3(0f, 0f, 1f))
        val light = rotateInv(q, LIGHT_DIR)

        val r = radiusPx * (0.86f + 0.28f * pose.depth)
        val a = alpha.coerceIn(0f, 1f)
        val faceUp = n.z >= 0f
        val lambert = (if (faceUp) light.z else -light.z).coerceIn(0f, 1f)

        // 投影矩阵：币体坐标 → 屏幕（y 取反：模型 y 向上、画布 y 向下）
        val m = tmpMatrix
        m.reset()
        matrixValues[0] = u.x
        matrixValues[1] = v.x
        matrixValues[2] = cx
        matrixValues[3] = -u.y
        matrixValues[4] = -v.y
        matrixValues[5] = cy
        matrixValues[6] = 0f
        matrixValues[7] = 0f
        matrixValues[8] = 1f
        m.setValues(matrixValues)
        m.preScale(r, r)

        // 地面阴影：软边椭圆，且在孔的位置挖空
        val shadowAlpha = (0.30f - 0.16f * pose.depth).coerceIn(0.08f, 0.34f) * a
        // 阴影 = 椭圆 − 孔的屏幕投影。Path.op 是布尔运算，很贵：
        // 只有币的位置/尺寸/姿态真的变了才重算（静止时每帧都命中缓存）。
        val s = slot.coerceIn(0, 2)
        val key = cx + cy * 31f + r * 17f + u.x * 7f + u.y * 13f + v.x * 3f + v.y * 5f
        val shadowPath = shadowCache[s]
        if (shadowCacheKey[s] != key) {
            shadowCacheKey[s] = key
            val holeOnScreen = holeScreenPath
            holeOnScreen.reset()
            holeOnScreen.addPath(hole)
            holeOnScreen.transform(m)
            shadowPath.reset()
            tmpRect.set(
                cx - r * 0.98f,
                cy - r * 0.62f + r * 0.16f,
                cx + r * 0.98f,
                cy + r * 0.62f + r * 0.16f,
            )
            shadowPath.addOval(tmpRect, Path.Direction.CW)
            shadowPath.op(holeOnScreen, Path.Op.DIFFERENCE)
        }
        shadowPaint.alpha = (shadowAlpha * 255f).toInt().coerceIn(0, 255)
        shadowPaint.shader = RadialGradient(
            cx, cy + r * 0.16f, r * 1.05f,
            intArrayOf(0xFF000000.toInt(), 0x59000000, 0x00000000),
            floatArrayOf(0f, 0.70f, 1f),
            Shader.TileMode.CLAMP,
        )
        drawIntoCanvas { it.nativeCanvas.drawPath(shadowPath, shadowPaint) }

        // 光在币面内的投影方向（币体坐标）
        val lx = light.x
        val ly = light.y
        val len = sqrt(lx * lx + ly * ly).coerceAtLeast(1e-3f)
        val dx = lx / len
        val dy = ly / len

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.save()
            nc.concat(m)

            // 侧壁：沿倾斜方向先画一层暗铜，正面盖上去后露出的那条就是厚度
            if (abs(n.z) < 0.985f) {
                sidePaint.alpha = (255 * a).toInt().coerceIn(0, 255)
                nc.withTranslation(n.x * EDGE_THICKNESS, -n.y * EDGE_THICKNESS) {
                    drawPath(ring, sidePaint)
                }
            }

            // 币面：沿光的方向做金属渐变
            val base = if (faceUp) BRASS_MID else BRASS_DIM
            facePaint.alpha = (255 * a).toInt().coerceIn(0, 255)
            // 方向/亮度变化很小时复用上一次的 shader：渐变对象每帧新建是主要开销之一
            if (faceShader == null || abs(dx - lastDx) > SHADER_EPS || abs(dy - lastDy) > SHADER_EPS ||
                abs(lambert - lastLambert) > 0.05f || faceUp != lastFaceUp
            ) {
                faceShader = LinearGradient(
                    -dx * 1.1f, -dy * 1.1f, dx * 1.1f, dy * 1.1f,
                    intArrayOf(
                        brighten(base, 0.30f + 0.22f * lambert),
                        base,
                        darken(base, 0.34f - 0.12f * lambert),
                    ),
                    FACE_STOPS,
                    Shader.TileMode.CLAMP,
                )
                lastDx = dx
                lastDy = dy
                lastLambert = lambert
                lastFaceUp = faceUp
            }
            facePaint.shader = faceShader
            nc.drawPath(ring, facePaint)

            // 高光：随光走，强度按朗伯项平方
            val spec = (lambert * lambert * 0.60f * a).coerceIn(0f, 1f)
            if (spec > 0.02f) {
                specPaint.alpha = (255 * spec).toInt().coerceIn(0, 255)
                if (specShader == null || abs(dx - lastSpecDx) > SHADER_EPS || abs(dy - lastSpecDy) > SHADER_EPS) {
                    specShader = RadialGradient(
                        dx * 0.40f, dy * 0.40f, 0.95f,
                        intArrayOf(0xFFFFFFFF.toInt(), 0x40FFFFFF, 0x00FFFFFF),
                        SPEC_STOPS,
                        Shader.TileMode.CLAMP,
                    )
                    lastSpecDx = dx
                    lastSpecDy = dy
                }
                specPaint.shader = specShader
                nc.drawPath(ring, specPaint)
            }

            // 外缘倒角：外圈带方向感的金属台阶
            if (rimShader == null || abs(dx - lastSpecDx) > SHADER_EPS || abs(dy - lastSpecDy) > SHADER_EPS) {
                rimShader = LinearGradient(
                    -dx, -dy, dx, dy,
                    intArrayOf(brighten(BRASS_LIGHT, 0.22f), BRASS_DARK),
                    null,
                    Shader.TileMode.CLAMP,
                )
            }
            stroke.shader = rimShader
            stroke.strokeWidth = RIM_WIDTH
            stroke.alpha = (215 * a).toInt().coerceIn(0, 255)
            nc.drawPath(body, stroke)
            stroke.shader = null
            stroke.color = darken(BRASS_DARK, 0.18f)
            stroke.strokeWidth = RIM_WIDTH * 0.45f
            stroke.alpha = (170 * a).toInt().coerceIn(0, 255)
            nc.drawPath(body, stroke)

            // 面图案（浮雕）
            if (faceUp) drawYangFace(nc, a, dx, dy) else drawYinFace(nc, a, dx, dy)

            // 方孔：孔内不填任何颜色，只留内壁倒角
            stroke.shader = null
            stroke.color = darken(BRASS_DARK, 0.28f)
            stroke.strokeWidth = HOLE_BEVEL * 2.1f
            stroke.alpha = (190 * a).toInt().coerceIn(0, 255)
            nc.drawPath(hole, stroke)
            stroke.color = brighten(BRASS_LIGHT, 0.12f)
            stroke.strokeWidth = HOLE_BEVEL
            stroke.alpha = (170 * a).toInt().coerceIn(0, 255)
            nc.drawPath(hole, stroke)

            nc.restore()
        }
    }

    /** 阳面：乾（三连）在上、坤（六断）在下，浮雕。 */
    private fun drawYangFace(nc: android.graphics.Canvas, a: Float, dx: Float, dy: Float) {
        reliefAlpha(a)
        // 高光朝光源、阴影背光
        val hx = dx * RELIEF_OFFSET
        val hy = dy * RELIEF_OFFSET
        nc.withTranslation(-hx, -hy) { drawPath(yang, reliefLight) }
        nc.withTranslation(hx, hy) { drawPath(yang, reliefShadow) }
        nc.drawPath(yang, reliefBody)
    }

    /** 阴面：八字浮雕，位置在圆与孔的正中、沿径向书写（从圆往孔）。 */
    private fun drawYinFace(nc: android.graphics.Canvas, a: Float, dx: Float, dy: Float) {
        yinGlyphs.forEach { (glyph, deg) ->
            val rad = Math.toRadians(deg.toDouble())
            val ct = abs(cos(rad))
            val st = abs(sin(rad))
            // 方孔边界在该方向上的半径（正方形支撑函数）
            val inner = (HOLE_HALF / maxOf(ct, st)).toFloat()
            // 字的中心 = 圆边缘与方孔边缘的正中
            val height = GLYPH_SIZE
            val rc = (RIM_INNER + inner) / 2f

            // 墨迹偏移只在第一次量：字号固定，每帧重算是纯浪费
            val off = glyphOffsetCache.getOrPut(glyph) {
                reliefBodyText.textSize = GLYPH_REF_SIZE
                reliefBodyText.getTextBounds(glyph, 0, glyph.length, inkBounds)
                val k = height / GLYPH_REF_SIZE
                floatArrayOf(
                    -((inkBounds.left + inkBounds.right) / 2f) * k,
                    -((inkBounds.top + inkBounds.bottom) / 2f) * k,
                )
            }
            val gx = off[0]
            val baseline = off[1]

            listOf(reliefShadowText, reliefLightText, reliefBodyText).forEach { p ->
                p.typeface = TEXT_TYPEFACE
                p.textSize = height
            }
            reliefAlpha(a)

            nc.save()
            nc.translate((cos(rad) * rc).toFloat(), (sin(rad) * rc).toFloat())
            // 书写方向：从圆往孔
            nc.rotate(deg + 90f)
            val hx = dx * RELIEF_OFFSET
            val hy = dy * RELIEF_OFFSET
            nc.withTranslation(-hx, -hy) {
                drawText(glyph, gx, baseline, reliefLightText)
            }
            nc.withTranslation(hx, hy) {
                drawText(glyph, gx, baseline, reliefShadowText)
            }
            nc.drawText(glyph, gx, baseline, reliefBodyText)
            nc.restore()
        }
    }

    private fun reliefAlpha(a: Float) {
        reliefShadow.alpha = (150 * a).toInt().coerceIn(0, 255)
        reliefLight.alpha = (200 * a).toInt().coerceIn(0, 255)
        reliefBody.alpha = (240 * a).toInt().coerceIn(0, 255)
        reliefShadowText.alpha = (150 * a).toInt().coerceIn(0, 255)
        reliefLightText.alpha = (200 * a).toInt().coerceIn(0, 255)
        reliefBodyText.alpha = (240 * a).toInt().coerceIn(0, 255)
    }
}
