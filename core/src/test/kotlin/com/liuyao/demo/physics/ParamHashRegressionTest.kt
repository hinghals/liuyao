package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * `paramsHash` 的回归与健壮性。
 *
 * 44 是**黄金值**：默认参数的规范化哈希必须等于这一串。
 * 谁往 `canonicalBytes` 里加字段、调顺序、改编码，这条会立刻红——
 * 那时候应该升 `FORMAT` 并同步更新黄金值，而不是把断言删掉。
 */
class ParamHashRegressionTest {

    /** 由 `ParamHash.of(Params())` 实测得到（2026-12-10，FORMAT=1）。 */
    private val golden = "a7573862ca2c0f8a10ac258099e364cbcaf711f11b865ed4ea114c2dea1677ce"

    @Test
    fun `44 默认参数的规范化哈希与黄金值一致`() {
        assertEquals(golden, ParamHash.of(Params()), "Θ 变了：升 FORMAT 并更新黄金值")
    }

    @Test
    fun `44b 规范化字节长度与字段数吻合`() {
        val bytes = ParamHash.canonicalBytes(Params())
        val floats = 29 // geometry 11（含方孔）+ material 4 + solver 6 + settle 6 + limits 2
        val ints = 4 // iterations / settleSteps / maxSteps / simpleSideSign
        val bools = 2 // certMode / edgeVoidsSession
        val expected = 4 + floats * 4 + ints * 4 + bools + 4 +
            Params.DEVIATIONS.toByteArray(Charsets.UTF_8).size
        assertEquals(expected, bytes.size, "布局变了：要么升 FORMAT，要么查是否漏写/多写字段")
        assertTrue(bytes.isNotEmpty())
    }
}
