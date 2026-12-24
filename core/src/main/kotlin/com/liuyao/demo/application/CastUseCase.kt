package com.liuyao.demo.application

import com.liuyao.demo.physics.Engine
import com.liuyao.demo.physics.Params
import com.liuyao.demo.physics.ThrowResult
import com.liuyao.demo.application.port.SessionRepository
import com.liuyao.demo.application.port.TraceRepository
import com.liuyao.demo.session.CastLine
import com.liuyao.demo.session.Session
import com.liuyao.demo.trace.Trace

/** 一次投掷的结果，给 UI 用。 */
sealed interface CastOutcome {
    /** 成功记下一爻。 */
    data class Cast(val line: CastLine, val result: ThrowResult) : CastOutcome

    /** 有铜钱立着，整卦作废。 */
    data class Voided(val result: ThrowResult) : CastOutcome

    /** 这次没有记爻：六爻已满，或同一段轨迹记过了。状态未变。 */
    data class Rejected(val reason: String) : CastOutcome

    /** 出错（轨迹读不出来、落盘失败），**状态已回滚**。 */
    data class Failed(val reason: String) : CastOutcome
}

/**
 * 用例层：**一次摇动 → 读轨迹 → 跑物理 → 折阴阳 → 记一爻 → 落盘**。
 *
 * 不变量（都是踩过坑之后补的）：
 * 1. **失败不改状态**：读轨迹或落盘失败，内存会话必须回滚到调用前；
 * 2. **失败可重试**：失败不占用"已记录"的去重键，同一条轨迹还能再投；
 * 3. **返回即事实**：只有真的记进去才返回 [CastOutcome.Cast]，否则 [CastOutcome.Rejected]；
 * 4. **幂等**：同一段轨迹至多记一爻——去重键是 `session.lines` 里的 `traceId`，
 *    不是内存里的一次性 `lastTraceId`，所以重启/补投也不会重复；
 * 5. **写回前复查**：物理在锁外跑，期间会话可能已满或被重开；写回时重新检查，
 *    防止两个并发投掷把第 7 爻塞进六爻会话。
 *
 * 线程由调用方决定（APP 里放 `Dispatchers.Default`）；这里不做任何 Android 依赖。
 */
class CastUseCase(
    private val traces: TraceRepository,
    private val sessions: SessionRepository,
    private val params: Params = Params(),
    private val simulate: (Trace, Params, Int) -> ThrowResult = Engine::simulateThrow,
) {

    /** 当前会话。规则（立着作废、六爻封顶）都在 [Session] 里，这里只做编排。 */
    @Volatile
    private var currentSession: Session = sessions.load(params)
    val session: Session get() = currentSession

    private val lock = Any()

    /** 重开一次 +1：投掷算完发现代次变了就丢弃。 */
    private var generation = 0
    /** 所属 ViewModel 已销毁：此后再不允许本实例写会话（在途结果只能被丢弃）。 */
    @Volatile
    private var closed = false

    private val paramsHash: String = PhysicsApi.paramsHash(params)

    fun shouldCast(traceId: String): Boolean = synchronized(lock) {
        !closed && !currentSession.complete && currentSession.lines.none { it.traceId == traceId }
    }

    /**
     * 轨迹已落盘、等待投爻：先把"待投"写进会话。
     *
     * **调用方必须在轨迹落盘后立刻调用**。它和 `session.json` 是同一次原子写；
     * 成功记爻时会在同一次写里清掉。
     *
     * @return 是否成功落盘；失败时调用方仍可继续（只是失去崩溃恢复能力）
     */
    fun noteSaved(traceId: String): Boolean = synchronized(lock) {
        if (closed) return@synchronized false
        currentSession.markPending(traceId)
        try {
            sessions.save(currentSession)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * 启动时补投：上次没投完的那一爻。
     *
     * 如果会话里已经有这条轨迹，说明崩溃发生在"记爻成功、pending 未清"之间；
     * 这时**清掉 pending 并拒绝**，绝不重复记一爻。
     *
     * @return 真的补投了才返回结果；没有待投标记返回 null
     */
    fun resumePending(): CastOutcome? {
        if (closed) return null
        val id = synchronized(lock) {
            currentSession.pendingTraceId ?: sessions.loadPending()
        } ?: return null

        val complete = synchronized(lock) { currentSession.complete }
        if (complete) {
            clearPending()
            return CastOutcome.Rejected("六爻已满，待投标记已清除")
        }

        val alreadyRecorded = synchronized(lock) {
            currentSession.lines.any { it.traceId == id }
        }
        if (alreadyRecorded) {
            clearPending()
            return CastOutcome.Rejected("这段轨迹已经记过一爻")
        }

        val outcome = cast(id)
        if (outcome is CastOutcome.Failed && !traces.exists(id)) {
            // pending 指向一条根本不存在的轨迹：不可能是"暂时读不到"，
            // 永久保留只会让每次启动都补投失败。清掉，让用户重摇。
            clearPending()
            return CastOutcome.Rejected("待投轨迹不存在，已清除标记")
        }
        return outcome
    }

    /** 清 pending 并落盘；失败也不抛，下次启动还会再遇到。 */
    private fun clearPending() {
        synchronized(lock) {
            if (currentSession.pendingTraceId == null) return
            currentSession.markPending(null)
            try {
                sessions.save(currentSession)
            } catch (_: Exception) {
                // 下次再清
            }
        }
    }

    /**
     * 投一爻。同步执行；调用方负责放到后台线程。
     *
     * **物理在锁外算**：一次投掷的仿真是 0.1–8 秒（看摇多久），如果持锁跑，
     * 主线程上任何碰 `session` 的操作（比如点"重开"）都会被卡住 5 秒以上——
     * 真机上就是这么 ANR 的。现在只在读状态和写状态时短暂持锁。
     *
     * @param traceId 刚存下的轨迹 id
     */
    fun cast(traceId: String): CastOutcome {
        val start: Start
        synchronized(lock) {
            if (closed) return CastOutcome.Rejected("会话已关闭")
            if (currentSession.complete) return CastOutcome.Rejected("六爻已满")
            if (currentSession.lines.any { it.traceId == traceId }) {
                return CastOutcome.Rejected("这段轨迹已经记过一爻")
            }
            val trace = runCatching { traces.load(traceId) }.getOrElse { e ->
                return CastOutcome.Failed(e.message ?: "读不出轨迹 $traceId")
            }
            start = Start(trace, currentSession.lines.size, generation)
        }

        // 不持锁：这里可能要几秒
        val result = simulate(start.trace, params, start.index)
        // 以落盘文件为准：在线路径算的是"加 SATURATED 之前"的指纹，
        // 落盘后 flags 可能变了，只有 manifest 里的 sha256 是最终内容哈希。
        val traceSha256 = traces.sha256Of(traceId) ?: result.inputSha256

        return synchronized(lock) {
            if (start.generation != generation) {
                // 算的途中被"重开"了：这一爻作废，不能塞进新卦
                return@synchronized CastOutcome.Rejected("会话已重开")
            }
            // 物理跑在锁外：这期间可能已经满六爻，或者另一个 cast 记了同一条轨迹。
            // 两个检查都必须放在写回锁内，不能只信入口那次。
            if (currentSession.complete) {
                return@synchronized CastOutcome.Rejected("六爻已满")
            }
            if (currentSession.lines.any { it.traceId == traceId }) {
                return@synchronized CastOutcome.Rejected("这段轨迹已经记过一爻")
            }
            // 模拟在锁外进行：期间另一条并发投掷可能已经记下一爻。序号决定随机初态
            // 与 throw_index 审计字段，过期序号的结果不能写回（否则两爻会共用同一个种子/序号）。
            if (currentSession.lines.size != start.index) {
                return@synchronized CastOutcome.Rejected("会话已变化，本次投掷作废")
            }

            val snapshot = currentSession.snapshot()
            currentSession.acceptThrow(
                result = result,
                traceId = traceId,
                paramsHash = paramsHash,
                engineVersion = PhysicsApi.ENGINE_VERSION,
                throwIndex = start.index,
                createdAtNs = start.trace.t0Ns,
                traceSha256 = traceSha256,
            )
            try {
                sessions.save(currentSession)
            } catch (e: Exception) {
                currentSession.restore(snapshot)
                return@synchronized CastOutcome.Failed("会话落盘失败：${e.message}")
            }

            if (currentSession.voided) {
                CastOutcome.Voided(result)
            } else {
                // acceptThrow 保证正常路径下至少追加了一条；这里取刚写进去的那条。
                val line = currentSession.lines.last()
                CastOutcome.Cast(line, result)
            }
        }
    }

    /** 重开一卦：清空并落盘。递增 [generation]，让在途的投掷作废。 */
    fun reset() {
        synchronized(lock) {
            val next = Session(params)
            // 先成功落盘再替换内存事实：写盘失败时 reset 抛给调用方（UI 显示失败并
            // 中止后续清轨迹），旧会话与在途投掷保持原样，不能制造“内存已空、磁盘还是旧卦”。
            sessions.save(next)
            generation++
            currentSession = next
        }
    }

    /**
     * ViewModel 真正销毁时调用：递增代次并拒绝后续写入。
     * 已在计算的物理无法中断，但它回来时会因代次/关闭标记作废；提交线程晚到的
     * noteSaved 也不会再覆盖下一个 ViewModel 加载后的会话。
     */
    fun cancelPendingWrites() {
        synchronized(lock) {
            closed = true
            generation++
        }
    }

    private class Start(val trace: Trace, val index: Int, val generation: Int)
}
