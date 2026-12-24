package com.liuyao.demo.ui

import com.liuyao.demo.capture.ShakeStats
import com.liuyao.demo.application.port.TraceRepository
import com.liuyao.demo.solver.Solver
import com.liuyao.demo.trace.SensorRanges
import com.liuyao.demo.trace.Trace
import com.liuyao.demo.trace.TraceFlags

/**
 * 提交调度：重活（统计、落盘、求解、列目录）放后台，状态更新 post 回 UI 线程。
 *
 * 默认实现直接执行，所以 `:core` 的单测保持同步；APP 注入一个真正的单线程
 * executor + main Handler。`execute` 里的任务必须自己保证幂等（提交由上层做）。
 */
fun interface CommitExecutor {
    fun execute(block: () -> Unit)

    /** 默认直接执行；测试里不需要 Android Handler。 */
    fun post(block: () -> Unit) = block()
}

/** 一次提交的结果；[error] 非空时 [rows]/[summary] 可能来自提交前的旧状态。 */
internal data class CommitResult(
    val rows: List<TraceRow>,
    val summary: TraceRow?,
    val error: String?,
)

/**
 * 把一条已结束的轨迹变成会话可见的状态。
 *
 * **不在主线程做任何 I/O**：`CaptureController.finalize` 只负责切换状态并调用
 * [submit]；统计、写轨迹、写 manifest、列目录都在 [executor] 的线程里完成。
 * `onTraceSaved` 也在后台调用——APP 用它把 pending 写进会话，避免主线程 fsync。
 */
internal class TraceCommitter(
    private val store: TraceRepository,
    private val solver: Solver,
    private val executor: CommitExecutor,
    private val onTraceSaved: ((String) -> Unit)?,
) {

    fun submit(
        recorded: Trace,
        accelRange: Float,
        gyroRange: Float,
        onDone: (CommitResult) -> Unit,
    ) {
        executor.execute {
            val result = try {
                commit(recorded, accelRange, gyroRange)
            } catch (t: Throwable) {
                CommitResult(rows = emptyList(), summary = null, error = "保存失败：${t.message ?: t::class.simpleName}")
            }
            executor.post { onDone(result) }
        }
    }

    private fun commit(recorded: Trace, accelRange: Float, gyroRange: Float): CommitResult {
        val stats = ShakeStats.compute(recorded, accelRange, gyroRange)
        val trace = if (stats.saturated) recorded.withFlags(TraceFlags.SATURATED) else recorded

        // 先写 pending（session.json 一次原子写），再写轨迹：进程死在两者之间时，
        // 重启会看到"pending 指向不存在的轨迹"，可以明确清掉，而不是永久卡住/重复记爻。
        val entry = store.save(
            trace = trace,
            stats = stats,
            ranges = SensorRanges(accelRange, gyroRange),
            beforeWrite = { id -> onTraceSaved?.invoke(id) },
        )

        // v0.1 的桩结果只是历史兼容；失败不影响这条轨迹和本次出爻
        try {
            store.recordSolution(entry.id, solver.solve(entry.sha256))
        } catch (_: Exception) {
            // manifest 写失败时下一次 list() 会从文件重建，不阻塞出爻
        }

        val rows = store.list().map { TraceRow(it, null) }
        val summary = rows.firstOrNull { it.id == entry.id } ?: TraceRow(entry, null)
        return CommitResult(rows = rows, summary = summary, error = null)
    }
}
