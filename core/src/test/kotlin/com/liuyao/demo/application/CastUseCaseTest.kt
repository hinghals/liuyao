package com.liuyao.demo.application

import com.liuyao.demo.application.port.SessionRepository
import com.liuyao.demo.capture.ShakeStats
import com.liuyao.demo.physics.Branch
import com.liuyao.demo.physics.Coin
import com.liuyao.demo.physics.Params
import com.liuyao.demo.physics.SessionState
import com.liuyao.demo.physics.ThrowResult
import com.liuyao.demo.physics.Vec3
import com.liuyao.demo.session.Session
import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.SessionStore
import com.liuyao.demo.trace.Trace
import com.liuyao.demo.trace.TraceStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * 用例层：以前住在 MainActivity 里的编排，现在可以测了。
 */
class CastUseCaseTest {

    @TempDir
    lateinit var tmp: File

    private val empty = Trace(0L, 0, 0, SensorStream.EMPTY, SensorStream.EMPTY)
    private val traces by lazy { TraceStore(File(tmp, "traces")) }

    /** 43 正常投一爻：记录 +1 且落盘 */
    @Test
    fun `43 投一爻后记录增加并落盘`() {
        val stored = saveTrace(0L)
        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), fake(7))

        val outcome = useCase.cast(stored)

        assertTrue(outcome is CastOutcome.Cast)
        assertEquals(7, (outcome as CastOutcome.Cast).line.outcome)
        assertEquals(listOf("阳"), useCase.session.yinYangList())
        assertEquals(1, SessionStore(tmp).load().lines.size, "必须真的落盘")
    }

    /** 43b 立着 ⇒ 整卦作废并清空 */
    @Test
    fun `43b 出现 EDGE 时整卦作废并清空记录`() {
        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), fake(7))
        useCase.cast(saveTrace(0L))
        useCase.cast(saveTrace(1L))
        assertEquals(2, useCase.session.lines.size)

        val edging = CastUseCase(traces, SessionStore(tmp), Params(), fake(7, Branch.EDGE))
        val outcome = edging.cast(saveTrace(2L))

        assertTrue(outcome is CastOutcome.Voided)
        assertTrue(edging.session.voided)
        assertEquals(emptyList<String>(), edging.session.yinYangList())
        assertEquals(0, SessionStore(tmp).load().lines.size, "作废也要落盘")
    }

    /** 43c 轨迹不存在 ⇒ 失败但不改记录 */
    @Test
    fun `43c 轨迹读不出来时不动记录`() {
        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), fake(9))

        val outcome = useCase.cast("no-such-id")

        assertTrue(outcome is CastOutcome.Failed)
        assertTrue(useCase.session.lines.isEmpty())
        assertFalse(useCase.session.voided)
    }

    /** 43d 重开清空；六爻满后不再投 */
    @Test
    fun `43d 重开清空，六爻满后不再投`() {
        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), fake(8))

        repeat(6) { useCase.cast(saveTrace(it.toLong())) }
        assertEquals(6, useCase.session.lines.size)
        assertTrue(useCase.session.complete)
        assertFalse(useCase.shouldCast("anything"), "六爻已满，不该再投")

        useCase.reset()
        assertEquals(0, useCase.session.lines.size)
        assertEquals(0, SessionStore(tmp).load().lines.size)
    }

    /** 43e 同一段轨迹不会重复记两爻 */
    @Test
    fun `43e 同一段轨迹不重复记爻`() {
        val id = saveTrace(42L)
        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), fake(7))

        assertTrue(useCase.shouldCast(id))
        useCase.cast(id)
        assertFalse(useCase.shouldCast(id), "同一条轨迹只该记一次")
    }

    /** 43f 用例的 params 必须传进会话：关掉 edgeVoidsSession 后立着不再作废 */
    @Test
    fun `43f 自定义约定能生效`() {
        val lenient = Params(conventions = com.liuyao.demo.physics.ConventionsConfig(edgeVoidsSession = false))
        val useCase = CastUseCase(traces, SessionStore(tmp), lenient, fake(7, Branch.EDGE))

        val outcome = useCase.cast(saveTrace(0L))

        assertTrue(outcome is CastOutcome.Cast)
        assertEquals(1, useCase.session.lines.size, "关掉作废后 EDGE 那一爻应照读")
        assertFalse(useCase.session.voided)
    }
    /** 43g 读轨迹失败不算"已记录"：修好后必须还能重试 */
    @Test
    fun `43g 失败之后仍可重试`() {
        val id = saveTrace(7L)
        val file = traces.fileOf(id)
        val good = file.readBytes()

        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), fake(7))
        file.writeBytes(good.copyOf(12)) // 截断 → 解码失败

        assertTrue(useCase.cast(id) is CastOutcome.Failed)
        assertTrue(useCase.session.lines.isEmpty())

        file.writeBytes(good) // 修好
        assertTrue(useCase.shouldCast(id), "失败的轨迹不该被去重键挡住")
        assertTrue(useCase.cast(id) is CastOutcome.Cast)
        assertEquals(1, useCase.session.lines.size)
    }

    /** 43h 六爻已满后再投：返回 Rejected，且不会"多显示一爻" */
    @Test
    fun `43h 第七次投掷被拒绝且不改状态`() {
        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), fake(8))
        repeat(6) { useCase.cast(saveTrace(it.toLong())) }
        assertEquals(6, useCase.session.lines.size)

        val seventh = useCase.cast(saveTrace(6L))
        assertTrue(seventh is CastOutcome.Rejected, "没记进去就不能报 Cast：$seventh")
        assertEquals(6, useCase.session.lines.size)
        assertEquals(6, SessionStore(tmp).load().lines.size)
    }

    /** 43i 落盘失败：返回 Failed 且内存回滚，不能"内存前进、磁盘没变" */
    @Test
    fun `43i 落盘失败时回滚内存状态`() {
        val blocked = File(tmp, "blocked").also { it.writeText("not a directory") }
        val useCase = CastUseCase(traces, SessionStore(blocked), Params(), fake(7))

        val outcome = useCase.cast(saveTrace(0L))

        assertTrue(outcome is CastOutcome.Failed, "落盘失败必须归一成 Failed：$outcome")
        assertEquals(0, useCase.session.lines.size, "内存必须回滚")
        assertTrue(useCase.shouldCast("x"), "失败不该挡住后续投掷")
    }
    /** 43j 崩溃恢复：标记落盘后换一个新实例，启动时要能补投 */
    @Test
    fun `43j 待投标记能在重启后补投`() {
        val id = saveTrace(9L)
        val first = CastUseCase(traces, SessionStore(tmp), Params(), fake(7))
        first.noteSaved(id)
        assertFalse(first.session.complete)

        // 模拟进程被杀：新实例、内存状态全新
        val restarted = CastUseCase(traces, SessionStore(tmp), Params(), fake(7))
        val outcome = restarted.resumePending()

        assertTrue(outcome is CastOutcome.Cast, "重启后应补投出这一爻：$outcome")
        assertEquals(1, restarted.session.lines.size)
        assertEquals(1, SessionStore(tmp).load().lines.size)
        assertNull(SessionStore(tmp).loadPending(), "补投成功后标记要清掉")
    }

    /** 43k 补投失败（轨迹没了）时清掉标记，避免每次启动都永久失败 */
    @Test
    fun `43k 补投失败时清掉无法恢复的标记`() {
        val id = saveTrace(11L)
        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), fake(7))
        useCase.noteSaved(id)
        traces.fileOf(id).delete()

        val outcome = useCase.resumePending()

        assertTrue(outcome is CastOutcome.Rejected, "轨迹不存在应归一成 Rejected：$outcome")
        assertNull(SessionStore(tmp).loadPending(), "不可能恢复的标记要清掉")
    }
    /** 43l 投掷在算物理时点"重开"：在途结果必须作废，不能塞进新卦 */
    @Test
    fun `43l 重开会作废在途的投掷`() {
        val id = saveTrace(21L)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)

        val slow = CastUseCase(traces, SessionStore(tmp), Params()) { _, _, _ ->
            entered.countDown()
            release.await()
            ThrowResult(
                outcome = 7,
                faces = emptyList(),
                tauSteps = 1,
                branches = Branch.NONE,
                traceDigest = 0,
                inputSha256 = "",
                seed = 0,
                finalState = SessionState(listOf(Coin(p = Vec3(0.02f, 0.02f, 0.001f)))),
            )
        }

        val worker = Thread { slow.cast(id) }
        worker.start()
        assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS), "投掷应当已经在算")

        // 算的途中重开：主线程不会被锁住
        val t0 = System.nanoTime()
        slow.reset()
        val resetMs = (System.nanoTime() - t0) / 1_000_000
        assertTrue(resetMs < 500, "重开不能等物理算完（实际 ${resetMs}ms）")

        release.countDown()
        worker.join(5_000)

        assertEquals(0, slow.session.lines.size, "在途结果不能记进新会话")
        assertEquals(0, SessionStore(tmp).load().lines.size)
    }
    /** 43m 崩溃窗口：session 已记爻、pending 还没清，重启后不得重复记 */
    @Test
    fun `43m 已记爻但 pending 未清时重启不重复`() {
        val id = saveTrace(31L)
        val first = CastUseCase(traces, SessionStore(tmp), Params(), fake(7))
        assertTrue(first.noteSaved(id))
        assertTrue(first.cast(id) is CastOutcome.Cast)
        assertEquals(1, first.session.lines.size)

        // 模拟进程死在 save(session) 与 savePending(null) 之间：磁盘上 pending 又回来了
        SessionStore(tmp).savePending(id)

        val restarted = CastUseCase(traces, SessionStore(tmp), Params(), fake(7))
        val outcome = restarted.resumePending()

        assertTrue(outcome is CastOutcome.Rejected, "已经记过就不能再记：$outcome")
        assertEquals(1, restarted.session.lines.size, "六爻不能被同一条轨迹重复填充")
        assertEquals(1, SessionStore(tmp).load().lines.size)
        assertNull(SessionStore(tmp).loadPending(), "重复恢复应顺手清掉 pending")
    }

    /** 43n 两个并发 cast 在 5 爻时写回：只能有一个成为第 6 爻 */
    @Test
    fun `43n 并发写回不会把第七爻塞进六爻会话`() {
        val barrier = java.util.concurrent.CyclicBarrier(2)
        val block = java.util.concurrent.atomic.AtomicBoolean(false)
        val simulate: (Trace, Params, Int) -> ThrowResult = { _, _, _ ->
            if (block.get()) barrier.await(2, java.util.concurrent.TimeUnit.SECONDS)
            result(7)
        }
        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), simulate)
        repeat(5) { useCase.cast(saveTrace(it.toLong())) }
        block.set(true)

        val outcomes = java.util.Collections.synchronizedList(ArrayList<CastOutcome>())
        val a = saveTrace(100L)
        val b = saveTrace(101L)
        val t1 = Thread { outcomes += useCase.cast(a) }
        val t2 = Thread { outcomes += useCase.cast(b) }
        t1.start()
        t2.start()
        t1.join(5_000)
        t2.join(5_000)

        assertEquals(6, useCase.session.lines.size, "会话不能超过六爻")
        assertEquals(1, outcomes.count { it is CastOutcome.Cast }, "只能有一个写回成功：$outcomes")
        assertEquals(1, outcomes.count { it is CastOutcome.Rejected }, "另一个必须被拒绝：$outcomes")
        assertEquals(6, SessionStore(tmp).load().lines.size)
    }

    /** 43o 审计字段必须进盘 */
    @Test
    fun `43o 记爻时写入审计字段`() {
        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), fake(7))
        useCase.cast(saveTrace(41L))

        val line = SessionStore(tmp).load().lines.single()
        assertTrue(line.paramsHash.isNotBlank(), "paramsHash 必须落盘")
        assertEquals(PhysicsApi.ENGINE_VERSION, line.engineVersion)
        assertEquals(0, line.throwIndex)
        assertEquals(traces.list().single().sha256, line.traceSha256, "溯源哈希必须是落盘文件的内容哈希")
        assertEquals(10, line.tauSteps)
    }

    /** 43p 0–4 爻时两个并发 cast 都可能算完：后写回者的序号已过期，必须拒绝。 */
    @Test
    fun `43p 并发投掷不会重复使用同一个投掷序号`() {
        val barrier = java.util.concurrent.CyclicBarrier(2)
        val seenIndices = java.util.Collections.synchronizedList(ArrayList<Int>())
        val simulate: (Trace, Params, Int) -> ThrowResult = { _, _, index ->
            seenIndices += index
            barrier.await(2, java.util.concurrent.TimeUnit.SECONDS)
            result(7)
        }
        val useCase = CastUseCase(traces, SessionStore(tmp), Params(), simulate)
        val outcomes = java.util.Collections.synchronizedList(ArrayList<CastOutcome>())
        val a = saveTrace(200L)
        val b = saveTrace(201L)
        val t1 = Thread { outcomes += useCase.cast(a) }
        val t2 = Thread { outcomes += useCase.cast(b) }
        t1.start()
        t2.start()
        t1.join(5_000)
        t2.join(5_000)

        assertEquals(listOf(0, 0), seenIndices.sorted(), "两条路径都从空会话的序号 0 开始模拟")
        assertEquals(1, outcomes.count { it is CastOutcome.Cast }, "只能有一条成为第 1 爻：$outcomes")
        assertEquals(1, outcomes.count { it is CastOutcome.Rejected }, "过期序号必须被拒绝：$outcomes")
        assertEquals(1, useCase.session.lines.size)
        assertEquals(0, useCase.session.lines.single().throwIndex)
        assertEquals(1, SessionStore(tmp).load().lines.size)
    }

    /** 43q 重开写盘失败不能假装成功：内存和磁盘都必须还是旧卦。 */
    @Test
    fun `43q 重开落盘失败时保持旧会话`() {
        val real = SessionStore(tmp)
        var fail = false
        val sessions = object : SessionRepository {
            override fun load(params: Params): Session = real.load(params)
            override fun save(session: Session) {
                if (fail) throw java.io.IOException("磁盘已满")
                real.save(session)
            }
            override fun loadPending(): String? = real.loadPending()
        }
        val useCase = CastUseCase(traces, sessions, Params(), fake(9))
        useCase.cast(saveTrace(210L))
        fail = true

        assertThrows<java.io.IOException> { useCase.reset() }

        assertEquals(1, useCase.session.lines.size, "失败后内存会话不能被清空")
        assertEquals(1, real.load().lines.size, "磁盘上的旧会话也必须保留")
        assertEquals(listOf("老阳"), useCase.session.lineLabels())
    }

    @Test
    fun `43r ViewModel 销毁后在途投掷与晚到 pending 都不能写会话`() {
        val id = saveTrace(220L)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val slow = CastUseCase(traces, SessionStore(tmp), Params()) { _, _, _ ->
            entered.countDown()
            release.await()
            result(7)
        }
        var outcome: CastOutcome? = null
        val worker = Thread { outcome = slow.cast(id) }
        worker.start()
        assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS))

        slow.cancelPendingWrites()
        assertFalse(slow.noteSaved(id), "已销毁的用例不能再把 pending 写回磁盘")
        release.countDown()
        worker.join(5_000)

        assertTrue(outcome is CastOutcome.Rejected, "在途投掷必须作废：$outcome")
        assertTrue(slow.session.lines.isEmpty())
        assertTrue(SessionStore(tmp).load().lines.isEmpty())
        assertNull(SessionStore(tmp).loadPending())
    }

    // ---------------------------------------------------------------- 夹具

    private fun saveTrace(t0Ns: Long): String {
        val t = Trace(t0Ns, 0, 0, SensorStream.EMPTY, SensorStream.EMPTY)
        return traces.save(t, ShakeStats.compute(t, 39.2f, 17.4f)).id
    }

    private fun fake(outcome: Int, branches: Int = Branch.NONE): (Trace, Params, Int) -> ThrowResult =
        { _, _, _ -> result(outcome, branches) }

    private fun result(outcome: Int, branches: Int = Branch.NONE): ThrowResult =
        ThrowResult(
            outcome = outcome,
            faces = emptyList(),
            tauSteps = 10,
            branches = branches,
            traceDigest = 0L,
            inputSha256 = "stub",
            seed = 0L,
            finalState = SessionState(listOf(Coin(p = Vec3(0.025f, 0.025f, 0.00075f)))),
        )
}
