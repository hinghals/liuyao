package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T-PARAMS（规范 §11）：序列化并哈希——字段齐全，ε > 0。
 *
 * 这里没有"某个参数改了哈希居然没变"是致命的：那意味着这个参数没进 Θ，
 * 换个值就能改结果却查不出来。
 */
class ParamsHashTest {

    private val p = Params()

    /** 30 默认值与规范 §3 一致 */
    @Test
    fun `30 默认参数与规范 §3 一致`() {
        assertEquals(0.011f, p.geometry.r, "铜钱半径 22 mm（真实铜钱）")
        assertEquals(0.002f, p.geometry.h, "厚度 2 mm")
        assertEquals(0.006f, p.geometry.holeSide, "方孔边长 6 mm")
        assertEquals(0.0028064f, p.geometry.m, 1e-6f)
        assertEquals(0.066f, p.geometry.lx, "盒子 66 mm")
        assertEquals(0.066f, p.geometry.ly, "盒子 66 mm")
        assertEquals(0.066f, p.geometry.lz)
        assertEquals(Vec3(0.033f, 0.033f, 0.033f), p.geometry.boxOrigin, "旋转中心 = 盒中心")
        assertEquals(0.003f, p.geometry.wallThickness)

        assertEquals(0.35f, p.material.muCW)
        assertEquals(0.45f, p.material.eCW)
        assertEquals(0.20f, p.material.muCC)
        assertEquals(0.50f, p.material.eCC)

        assertEquals(1f / 2048f, p.solver.dt, "§5.1 的步长")
        assertEquals(8, p.solver.iterations)
        assertEquals(0.2f, p.solver.baumgarte)
        assertEquals(1e-4f, p.solver.slop)
        assertEquals(1e-3f, p.solver.margin)
        assertEquals(0.05f, p.solver.vRef)

        assertEquals(32, p.settle.settleSteps, "≈16 ms")
        assertEquals(1_048_576, p.limits.maxSteps, "收尾预算：实际上等于不封顶")
        assertEquals(0.9962f, p.settle.cosTheta, "cos 5°")

        assertEquals(160f, p.limits.fMax)
        assertEquals(35f, p.limits.omegaMax)

        assertTrue(p.solver.cfmEps > 0f, "H1：ε 必须 > 0")
        assertTrue(p.conventions.certMode, "默认走 cert 核")
        assertEquals(1, p.conventions.simpleSideSign)
    }

    /** 30b 哈希稳定 */
    @Test
    fun `30b 哈希稳定、64 位小写十六进制`() {
        val a = ParamHash.of(p)
        val b = ParamHash.of(Params())
        assertEquals(a, b)
        assertEquals(64, a.length)
        assertTrue(Regex("[0-9a-f]{64}").matches(a), "哈希格式不对：$a")
    }

    /** 30c 每个字段都进 Θ */
    @Test
    fun `30c 任一字段改动都会改变哈希`() {
        val base = ParamHash.of(p)
        val variants: List<Pair<String, Params>> = listOf(
            "r" to p.copy(geometry = p.geometry.copy(r = p.geometry.r + 1e-6f)),
            "h" to p.copy(geometry = p.geometry.copy(h = p.geometry.h + 1e-6f)),
            "holeSide" to p.copy(geometry = p.geometry.copy(holeSide = p.geometry.holeSide + 1e-6f)),
            "m" to p.copy(geometry = p.geometry.copy(m = p.geometry.m + 1e-6f)),
            "lx" to p.copy(geometry = p.geometry.copy(lx = p.geometry.lx + 1e-6f)),
            "ly" to p.copy(geometry = p.geometry.copy(ly = p.geometry.ly + 1e-6f)),
            "lz" to p.copy(geometry = p.geometry.copy(lz = p.geometry.lz + 1e-6f)),
            "boxOrigin" to p.copy(geometry = p.geometry.copy(boxOrigin = p.geometry.boxOrigin + Vec3(1e-6f, 0f, 0f))),
            "wallThickness" to p.copy(geometry = p.geometry.copy(wallThickness = p.geometry.wallThickness + 1e-6f)),
            "muCW" to p.copy(material = p.material.copy(muCW = p.material.muCW + 1e-6f)),
            "eCW" to p.copy(material = p.material.copy(eCW = p.material.eCW + 1e-6f)),
            "muCC" to p.copy(material = p.material.copy(muCC = p.material.muCC + 1e-6f)),
            "eCC" to p.copy(material = p.material.copy(eCC = p.material.eCC + 1e-6f)),
            "dt" to p.copy(solver = p.solver.copy(dt = p.solver.dt * 0.5f)),
            "iterations" to p.copy(solver = p.solver.copy(iterations = p.solver.iterations + 1)),
            "cfmEps" to p.copy(solver = p.solver.copy(cfmEps = p.solver.cfmEps * 2f)),
            "baumgarte" to p.copy(solver = p.solver.copy(baumgarte = p.solver.baumgarte + 0.01f)),
            "slop" to p.copy(solver = p.solver.copy(slop = p.solver.slop * 2f)),
            "margin" to p.copy(solver = p.solver.copy(margin = p.solver.margin * 2f)),
            "vRef" to p.copy(solver = p.solver.copy(vRef = p.solver.vRef * 2f)),
            "epsV" to p.copy(settle = p.settle.copy(epsV = p.settle.epsV * 2f)),
            "epsW" to p.copy(settle = p.settle.copy(epsW = p.settle.epsW * 2f)),
            "cosTheta" to p.copy(settle = p.settle.copy(cosTheta = p.settle.cosTheta - 1e-4f)),
            "settleSteps" to p.copy(settle = p.settle.copy(settleSteps = p.settle.settleSteps + 1)),
            "maxSteps" to p.copy(limits = p.limits.copy(maxSteps = p.limits.maxSteps + 1)),
            "fMax" to p.copy(limits = p.limits.copy(fMax = p.limits.fMax + 1f)),
            "omegaMax" to p.copy(limits = p.limits.copy(omegaMax = p.limits.omegaMax + 1f)),
            "certMode" to p.copy(conventions = p.conventions.copy(certMode = false)),
            "edgeVoidsSession" to p.copy(conventions = p.conventions.copy(edgeVoidsSession = false)),
            "maxPushSpeed" to p.copy(settle = p.settle.copy(maxPushSpeed = p.settle.maxPushSpeed * 2f)),
            "staticFrictionRatio" to p.copy(settle = p.settle.copy(staticFrictionRatio = 1.5f)),
            "spinFrictionGain" to p.copy(settle = p.settle.copy(spinFrictionGain = p.settle.spinFrictionGain * 0.5f)),
            "simpleSideSign" to p.copy(conventions = p.conventions.copy(simpleSideSign = -1)),
            "deviations" to p.copy(deviations = p.deviations + "\n9 测试用的假差异"),
        )

        assertEquals(34, variants.size, "Params 有 32 个字段，漏一个就说明有参数没进 Θ")
        variants.forEach { (name, variant) ->
            assertNotEquals(base, ParamHash.of(variant), "改了 $name，paramsHash 却没变")
        }
    }

    /** 30d 八条已知差异进 Θ */
    @Test
    fun `30d Θ 必须包含全部已知差异`() {
        val lines = p.deviations.lines().filter { it.isNotBlank() }
        assertEquals(17, lines.size, "§14 八条 + 本项目九条（9–17，含方孔）；v2.1 删掉了原第 9 条（每投独立不再是偏差）")
        lines.forEachIndexed { i, line ->
            assertTrue(line.trimStart().startsWith("${i + 1} "), "第 ${i + 1} 条编号不对：$line")
        }
    }
}
