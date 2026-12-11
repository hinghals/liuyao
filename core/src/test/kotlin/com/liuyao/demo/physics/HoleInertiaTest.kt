package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 方孔的数学后果：质量按面积减少 9.5%，但惯量只变化不到 1%——
 * 因为孔挖掉的是**靠近转轴的低 r² 质量**。
 */
class HoleInertiaTest {

    /** 90 方孔让质量按面积减少，惯量几乎不变 */
    @Test
    fun `90 方孔对质量与惯量的影响量级`() {
        val solid = Params()
        val hole = Params()
        val solidInertia = Inertia(solid)
        val holeInertia = Inertia(hole)

        val areaFull = Math.PI * solid.geometry.r * solid.geometry.r
        val areaHole = solid.geometry.holeSide * solid.geometry.holeSide
        val areaRatio = (areaFull - areaHole) / areaFull

        // 质量严格按面积比
        assertEquals(
            (0.0031 * areaRatio).toFloat(),
            hole.geometry.m,
            1e-6f,
            "质量应当按面积比缩放",
        )
        assertTrue(areaRatio in 0.90..0.91, "面积比应当在 0.905 附近：$areaRatio")

        // 对比基准必须是"同尺寸、同密度的实心币"（3.1g），不是同质量的实心币：
        // 挖掉中心质量后回转半径变大，同质量对比会看到 +9%，那是换算陷阱。
        val r = hole.geometry.r
        val h = hole.geometry.h
        val solidIzz = 0.5f * 0.0031f * r * r
        val solidIxx = 0.0031f * (3f * r * r + h * h) / 12f

        val dIzz = kotlin.math.abs(holeInertia.izz - solidIzz) / solidIzz
        val dIxx = kotlin.math.abs(holeInertia.ixx - solidIxx) / solidIxx
        assertTrue(dIzz < 0.015f, "Izz 变化应当很小：$dIzz")
        assertTrue(dIxx < 0.015f, "Ixx 变化应当很小：$dIxx")
        assertTrue(solidInertia.izz > 0f)
    }
}
