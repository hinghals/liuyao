package com.liuyao.demo.session

import com.liuyao.demo.physics.Branch
import com.liuyao.demo.physics.Params
import com.liuyao.demo.physics.SessionState
import com.liuyao.demo.physics.ThrowResult
import com.liuyao.demo.physics.Vec3
import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 会话规则（Θ 第 12 条）：立着 ⇒ 整卦作废，从第一爻重摇。
 *
 * 规则用 [Session.apply] 直接注入结果测，不跑物理。
 */
class SessionTest {

    private val p = Params()

    /** 38 六投成卦 */
    @Test
    fun `38 连投六次得到六爻`() {
        val session = Session(p)
        listOf(7, 8, 9, 6, 7, 8).forEachIndexed { i, outcome ->
            session.acceptThrow(result(outcome), "trace-$i")
        }

        assertTrue(session.complete)
        assertEquals(listOf(7, 8, 9, 6, 7, 8), session.lines.map { it.outcome })
        assertEquals(listOf("阳", "阴", "阳", "阴", "阳", "阴"), session.yinYangList())
        assertFalse(session.voided)
        assertEquals(7, session.currentLine)
        assertEquals("trace-0", session.lines[0].traceId, "每爻要能回溯到轨迹")
    }

    /** 38b 立着 ⇒ 整卦作废，已投的爻清空，下一次从第 1 爻重来 */
    @Test
    fun `38b 出现立着时整卦作废，从第一爻重摇`() {
        val session = Session(p)
        session.acceptThrow(result(7), "a")
        session.acceptThrow(result(8), "b")
        assertEquals(2, session.lines.size)

        session.acceptThrow(result(9, Branch.EDGE), "c")

        assertTrue(session.voided)
        assertEquals(emptyList<CastLine>(), session.lines, "已投的爻必须清空")
        assertEquals(1, session.currentLine, "下一次要回到第 1 爻")

        repeat(6) { session.acceptThrow(result(7), "r$it") }
        assertTrue(session.complete)
        assertFalse(session.voided)
    }

    /** 38c 关掉开关就回到规范的"照读" */
    @Test
    fun `38c edgeVoidsSession=false 时立着也照读`() {
        val lenient = Session(p.copy(conventions = p.conventions.copy(edgeVoidsSession = false)))
        lenient.acceptThrow(result(7), "a")
        lenient.acceptThrow(result(8, Branch.EDGE), "b")

        assertFalse(lenient.voided)
        assertEquals(2, lenient.lines.size, "照读时 EDGE 那一爻也要入卦")
    }

    /** 38d 六爻封顶后不再追加 */
    @Test
    fun `38d 六爻已满后不再追加`() {
        val session = Session(p)
        repeat(9) { session.acceptThrow(result(7), "t$it") }
        assertEquals(6, session.lines.size)
    }

    /** 38e 从落盘数据恢复 */
    @Test
    fun `38e restored 能还原爻序与作废标记`() {
        val lines = listOf(CastLine(7, "a"), CastLine(8, "b"))
        val restored = Session.restored(lines, voided = false)
        assertEquals(2, restored.lines.size)
        assertEquals(listOf("阳", "阴"), restored.yinYangList())

        assertTrue(Session.restored(emptyList(), voided = true).voided)
    }

    /** 38f 界面显示的是四值（少阳/老阳/少阴/老阴），不是只有阴阳 */
    @Test
    fun `38f 爻名是四值`() {
        val session = Session(p)
        listOf(7, 9, 8, 6).forEachIndexed { i, outcome -> session.acceptThrow(result(outcome), "t$i") }

        assertEquals(listOf("少阳", "老阳", "少阴", "老阴"), session.lineLabels())
        assertEquals(listOf("阳", "阳", "阴", "阴"), session.yinYangList())
    }
    // ---------------------------------------------------------------- 夹具

    private fun result(outcome: Int, branches: Int = Branch.NONE): ThrowResult =
        ThrowResult(
            outcome = outcome,
            faces = emptyList(),
            tauSteps = 10,
            branches = branches,
            traceDigest = 0L,
            inputSha256 = "stub",
            seed = 0L,
            finalState = SessionState(listOf(com.liuyao.demo.physics.Coin(p = Vec3(0.025f, 0.025f, 0.00075f)))),
        )

    @Suppress("unused")
    private fun dummyTrace(): Trace =
        Trace(0L, 0, 0, SensorStream.EMPTY, SensorStream.EMPTY)
}
