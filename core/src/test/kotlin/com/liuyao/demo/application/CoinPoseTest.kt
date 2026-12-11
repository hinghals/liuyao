package com.liuyao.demo.application

import com.liuyao.demo.physics.Coin
import com.liuyao.demo.physics.GeometryConfig
import com.liuyao.demo.physics.Quat
import com.liuyao.demo.physics.Vec3
import com.liuyao.demo.physics.rotate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 投影：画面里的铜钱位置与朝向必须就是模型状态，只是换了个坐标系。
 */
class CoinPoseTest {

    private val g = GeometryConfig()

    /** 82 位置映射：模型 y 向上 → 画布 y 向下 */
    @Test
    fun `82 位置按盒尺寸归一化且 y 轴翻转`() {
        val low = CoinPose.of(Coin(p = Vec3(g.lx * 0.25f, g.ly * 0.1f, 0f)), g)
        val high = CoinPose.of(Coin(p = Vec3(g.lx * 0.75f, g.ly * 0.9f, 0f)), g)

        assertEquals(0.25f, low.x, 1e-4f)
        assertEquals(0.75f, high.x, 1e-4f)
        assertTrue(high.y < low.y, "y 轴没翻转：low=${low.y} high=${high.y}")
        assertEquals(0.9f, low.y, 1e-4f)
        assertEquals(0.1f, high.y, 1e-4f)
    }

    /** 83 朝向完整保留：绕自身轴转与倾斜是两回事 */
    @Test
    fun `83 四元数完整保留朝向`() {
        // 平躺、面朝上
        val flat = CoinPose.of(Coin(q = Quat.IDENTITY), g)
        val nFlat = rotate(Quat(flat.qw, flat.qx, flat.qy, flat.qz), Vec3(0f, 0f, 1f))
        assertEquals(1f, nFlat.z, 1e-4f, "平躺时法向应当竖直向上")

        // 绕 x 轴转 90°：面立起来，法向朝 y
        val half = PI / 4.0
        val tilt = Quat(cos(half).toFloat(), sin(half).toFloat(), 0f, 0f)
        val t = CoinPose.of(Coin(q = tilt), g)
        val nTilt = rotate(Quat(t.qw, t.qx, t.qy, t.qz), Vec3(0f, 0f, 1f))
        assertEquals(0f, nTilt.z, 1e-4f, "立起来时法向竖直分量为 0")
        assertTrue(abs(nTilt.y) > 0.99f, "立起来时法向指向 y：$nTilt")

        // 绕自身轴自转（法向不变、但朝向的其余分量不同）
        val spinHalf = PI / 4.0
        val spin = Quat(cos(spinHalf).toFloat(), 0f, 0f, sin(spinHalf).toFloat())
        val s = CoinPose.of(Coin(q = spin), g)
        val nSpin = rotate(Quat(s.qw, s.qx, s.qy, s.qz), Vec3(0f, 0f, 1f))
        assertEquals(1f, nSpin.z, 1e-4f, "绕自身轴自转不改变法向")
    }

    /** 84 深度按盒高归一化 */
    @Test
    fun `84 深度按盒高归一化`() {
        val mid = CoinPose.of(Coin(p = Vec3(0f, 0f, g.lz * 0.5f)), g)
        assertEquals(0.5f, mid.depth, 1e-4f)
    }
}
