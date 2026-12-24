package com.liuyao.demo.ui

import com.liuyao.demo.capture.ScriptedSensorSource
import com.liuyao.demo.capture.Sample
import com.liuyao.demo.capture.ShakeStats
import com.liuyao.demo.capture.StreamKind
import com.liuyao.demo.solver.StubSolver
import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import com.liuyao.demo.trace.TraceStore
import com.liuyao.demo.util.FixedTimeSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * 新交互：**点一下开始 → 等数据（无限期）→ 摇动 → 自动判静 → 等物理判定停稳 → 记录**。
 *
 * 断言的是状态与落盘，不是文案。全程不睡、不读真实时钟、不碰 Android。
 */
class CaptureControllerTest {

    @TempDir
    lateinit var tmp: File

    private lateinit var source: ScriptedSensorSource
    private lateinit var store: TraceStore

    @BeforeEach
    fun setUp() {
        source = ScriptedSensorSource(emptyList())
        store = TraceStore(tmp)
    }

    private fun controller(
        settle: SettleChecker = SettleChecker { true },
        settleCapUs: Int = CaptureController.SETTLE_CAP_US,
        commitExecutor: CommitExecutor = CommitExecutor { it() },
        onTraceSaved: ((String) -> Unit)? = null,
    ) = CaptureController(
        source = source,
        store = store,
        solver = StubSolver(),
        clock = FixedTimeSource(T0),
        settle = settle,
        settleCapUs = settleCapUs,
        commitExecutor = commitExecutor,
        onTraceSaved = onTraceSaved,
    )

    /** 50 点一下进入等待：还没有数据也照样等着，不报错、不落盘 */
    @Test
    fun `50 点一下开始，没有数据就一直等`() {
        val c = controller()
        c.start()

        assertEquals(CapturePhase.RECORDING, c.state.phase)
        assertTrue(c.state.waitingForMotion, "还没收到样本，应显示等待数据")
        assertTrue(source.isStarted, "点一下就要启动传感器")

        // 反复点也不会重置
        c.start()
        assertTrue(c.state.waitingForMotion)

        // 没有数据 → 不产生轨迹
        assertTrue(store.list().isEmpty())
    }

    /** 51 真正摇动才算"开始"：只是有样本（静止）不算 */
    @Test
    fun `51 见到摇动才算开始`() {
        val c = controller()
        c.start()
        assertTrue(c.state.waitingForMotion)

        // 有数据但没动：不能算开始，也不能收尾
        var us = 0
        repeat(400) {
            source.push(accel(us))
            source.push(gyro(us, w = 0f))
            us += 2_500
        }
        assertTrue(c.state.waitingForMotion, "只是有样本、没摇，仍应等")
        assertEquals(CapturePhase.RECORDING, c.state.phase)

        // 磕一下（单条强样本）：防抖未过，仍算等待
        source.push(accel(us, g = 25f))
        assertTrue(c.state.waitingForMotion, "单条样本不足以开始：可能是拿起手机碰了一下")

        // 持续摇 350 ms 才真的开始，计时从现在起算
        val shakeStart = us
        repeat(140) { i ->
            source.push(accel(shakeStart + i * 2_500, g = 25f))
            source.push(gyro(shakeStart + i * 2_500, w = 6f))
        }
        assertFalse(c.state.waitingForMotion, "持续摇动之后才清掉等待标记")
        assertTrue(c.state.elapsedUs >= 0)
        us = shakeStart + 140 * 2_500
        source.push(accel(us + 2_500, g = 25f))
        assertTrue(c.state.elapsedUs > 0, "开始之后计时继续走：${c.state.elapsedUs}")
    }

    /** 51b 误触不算开始：磕一下然后安静，必须回到等待且不留任何数据 */
    @Test
    fun `51b 磕一下不算开始`() {
        val c = controller()
        c.start()

        // 25 ms 的强冲击（拿手机磕到桌沿那种）
        repeat(10) { i ->
            source.push(accel(i * 2_500, g = 25f))
            source.push(gyro(i * 2_500, w = 6f))
        }
        // 之后安静 500 ms
        repeat(200) { i ->
            val us = 25_000 + i * 2_500
            source.push(accel(us))
            source.push(gyro(us, w = 0f))
        }

        assertTrue(c.state.waitingForMotion, "磕一下必须回到等待：${c.state.phase}")
        assertEquals(CapturePhase.RECORDING, c.state.phase)
        assertTrue(store.list().isEmpty(), "误触不能落盘")
    }

    /** 52 摇动中不算结束：比力远大于 1g 时不能进尾巴 */
    @Test
    fun `52 摇动中不进尾巴`() {
        val c = controller()
        c.start()
        repeat(140) { i ->
            val us = i * 2_500
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
        }

        assertEquals(CapturePhase.RECORDING, c.state.phase, "还在摇就不该收尾")
        assertTrue(store.list().isEmpty())
    }

    /** 53 连续安静 quietMs 后自动判"摇动结束"，进入等停稳 */
    @Test
    fun `53 安静下来就进入等停稳`() {
        val c = controller(settle = SettleChecker { false }, settleCapUs = 4_000_000) // 物理一直说没停
        c.start()

        // 先摇 100 ms
        repeat(140) { i ->
            val us = i * 2_500
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
        }
        assertEquals(CapturePhase.RECORDING, c.state.phase)

        // 再安静足够久（阈值 400 ms，这里给 1 s）
        var us = 350_000
        repeat(400) {
            source.push(accel(us))
            source.push(gyro(us, w = 0f))
            us += 2_500
        }

        assertEquals(CapturePhase.TAIL, c.state.phase, "安静够了就该等铜钱落定")
        assertTrue(store.list().isEmpty(), "物理还没说停，不能落盘")
    }

    /** 54 物理判定停稳 → 立刻收尾落盘、出摘要、停传感器 */
    @Test
    fun `54 物理说停了就收尾落盘`() {
        val c = controller(settle = SettleChecker { true })
        c.start()

        var us = 0
        // 摇一段
        repeat(140) {
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
            us += 2_500
        }
        // 安静 → 进尾巴 → 下一次轮询就收
        repeat(200) {
            if (c.state.phase == CapturePhase.IDLE) return@repeat
            source.push(accel(us))
            source.push(gyro(us, w = 0f))
            us += 2_500
        }

        assertEquals(CapturePhase.IDLE, c.state.phase)
        // 收尾**不**注销传感器：注销后重新注册要等 hub 唤醒约 6 秒，会让下一次摇卦无反应。`n        assertTrue(source.isStarted, "收尾必须保留传感器注册（避免下一次摇卦等 6 秒）")
        assertEquals(1, store.list().size, "应落一条轨迹")
        assertNotNull(c.state.summary)
    }

    /** 55 物理一直没停 → 等满上限也收尾（不卡死） */
    @Test
    fun `55 一直不停时到上限也收尾`() {
        val c = controller(settle = SettleChecker { false }, settleCapUs = 4_000_000)
        c.start()

        var us = 0
        repeat(140) {
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
            us += 2_500
        }
        // 安静但物理一直说不清
        repeat(4_000) {
            if (c.state.phase == CapturePhase.IDLE) return@repeat
            source.push(accel(us))
            source.push(gyro(us, w = 0f))
            us += 2_500
        }

        assertEquals(CapturePhase.IDLE, c.state.phase, "到上限必须收尾，不能卡在 TAIL")
        assertEquals(1, store.list().size)
    }

    /** 56 空录音：只点开始、没有任何样本 → 不应落盘（也进不了尾巴） */
    @Test
    fun `56 空录音不落盘`() {
        val c = controller()
        c.start()
        c.shutdown()

        assertEquals(CapturePhase.IDLE, c.state.phase)
        assertTrue(store.list().isEmpty())
    }

    /** 57 销毁时停传感器，绝不半途落盘 */
    @Test
    fun `57 shutdown 停传感器并回到空闲`() {
        val c = controller()
        c.start()
        repeat(140) { i ->
            val us = i * 2_500
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
        }
        assertTrue(source.isStarted)

        c.shutdown()

        assertFalse(source.isStarted, "销毁后不能把 listener 留在 SensorManager 上")
        assertEquals(CapturePhase.IDLE, c.state.phase)
        assertTrue(store.list().isEmpty())
    }

    /** 58 重开一卦时清掉摘要卡片 */
    @Test
    fun `58 clearSummary 清掉上一卦的摘要`() {
        val c = controller(settle = SettleChecker { true })
        c.start()
        var us = 0
        repeat(140) {
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
            us += 2_500
        }
        repeat(200) {
            if (c.state.phase == CapturePhase.IDLE) return@repeat
            source.push(accel(us))
            source.push(gyro(us, w = 0f))
            us += 2_500
        }
        assertNotNull(c.state.summary)

        c.clearSummary()
        assertNull(c.state.summary)
    }

    /** 59 摘要带统计：样本数要非零 */
    @Test
    fun `59 落盘轨迹带统计`() {
        val c = controller(settle = SettleChecker { true })
        c.start()
        var us = 0
        repeat(140) {
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
            us += 2_500
        }
        repeat(200) {
            if (c.state.phase == CapturePhase.IDLE) return@repeat
            source.push(accel(us))
            source.push(gyro(us, w = 0f))
            us += 2_500
        }

        val stats = store.list().single().stats
        assertNotNull(stats)
        assertTrue(stats!!.accelCount > 0 && stats.gyroCount > 0)
    }

    /** 60 提交在后台执行：完成前不落盘、不出摘要，完成后 post 回状态 */
    @Test
    fun `60 提交在后台执行，完成前不显示摘要`() {
        val executor = QueueCommitExecutor()
        var savedId: String? = null
        val c = controller(commitExecutor = executor, onTraceSaved = { savedId = it })
        c.start()

        var us = 0
        repeat(140) {
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
            us += 2_500
        }
        repeat(200) {
            if (c.state.phase == CapturePhase.IDLE) return@repeat
            source.push(accel(us))
            source.push(gyro(us, w = 0f))
            us += 2_500
        }

        assertTrue(c.state.committing, "收尾后应进入提交中")
        assertNull(c.state.summary, "提交完成前不能显示摘要")
        assertTrue(store.list().isEmpty(), "提交任务还没跑，不能落盘")

        executor.runAll()

        assertFalse(c.state.committing, "提交完成后要退出提交中")
        assertEquals(CapturePhase.IDLE, c.state.phase)
        assertNotNull(c.state.summary)
        assertEquals(c.state.summary!!.id, savedId, "onTraceSaved 必须拿到同一份 entry")
        assertEquals(1, store.list().size)
    }

    @Test
    fun `64 持续摇动到六十秒上限也会进入收尾而不是无限录制`() {
        val c = controller()
        c.start()
        var us = 0
        repeat(24_020) {
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
            us += 2_500
        }

        assertEquals(CapturePhase.IDLE, c.state.phase)
        assertEquals(1, store.list().size, "到 60 s 上限的已录轨迹必须被收尾提交")
    }

    @Test
    fun `65 录制中断流可放弃本次并重新开始`() {
        val c = controller()
        c.start()
        var us = 0
        repeat(140) {
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
            us += 2_500
        }
        assertEquals(CapturePhase.RECORDING, c.state.phase)
        assertFalse(c.state.waitingForMotion)

        c.abortStalledRecording("传感器断流，本次摇动已取消")

        assertEquals(CapturePhase.IDLE, c.state.phase)
        assertEquals("传感器断流，本次摇动已取消", c.state.error)
        assertTrue(store.list().isEmpty(), "未完成的采集不能落盘")
        c.start()
        assertEquals(CapturePhase.RECORDING, c.state.phase)
        assertTrue(c.state.waitingForMotion)
        assertNull(c.state.error)
    }

    @Test
    fun `66 断流兜底落盘的轨迹与判停快照是同一份`() {
        var judged: Trace? = null
        val c = controller(settle = SettleChecker { judged = it; false })
        c.start()
        var us = 0
        repeat(140) {
            source.push(accel(us, g = 25f))
            source.push(gyro(us, w = 6f))
            us += 2_500
        }
        repeat(400) {
            source.push(accel(us))
            source.push(gyro(us, w = 0f))
            us += 2_500
        }
        assertEquals(CapturePhase.TAIL, c.state.phase)
        assertNotNull(judged)

        c.forceFinish()

        val saved = store.list().single()
        assertEquals(judged, store.load(saved.id), "兜底不能把判停快照之后多出的尾样本夹带进最终轨迹")
    }

    // ---------------------------------------------------------------- 夹具

    /** 手动驱动的提交线程：验证"主线程只切状态，重活在后台" */
    private class QueueCommitExecutor : CommitExecutor {
        private val tasks = java.util.ArrayDeque<() -> Unit>()
        private val posts = java.util.ArrayDeque<() -> Unit>()

        override fun execute(block: () -> Unit) {
            tasks.addLast(block)
        }

        override fun post(block: () -> Unit) {
            posts.addLast(block)
        }

        fun runAll() {
            while (tasks.isNotEmpty()) {
                tasks.removeFirst().invoke()
                while (posts.isNotEmpty()) posts.removeFirst().invoke()
            }
        }
    }

    private fun accel(us: Int, g: Float = CaptureController.GRAVITY) =
        Sample(StreamKind.ACCEL, T0 + us * 1_000L, 0f, 0f, g)

    private fun gyro(us: Int, w: Float) =
        Sample(StreamKind.GYRO, T0 + us * 1_000L, w, 0f, 0f)

    private companion object {
        const val T0 = 1_700_000_000_000_000_000L
    }
}
