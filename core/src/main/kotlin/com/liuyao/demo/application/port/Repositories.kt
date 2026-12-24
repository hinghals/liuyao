package com.liuyao.demo.application.port

import com.liuyao.demo.capture.ShakeStats
import com.liuyao.demo.physics.Params
import com.liuyao.demo.session.Session
import com.liuyao.demo.trace.SensorRanges
import com.liuyao.demo.trace.Solution
import com.liuyao.demo.trace.StoredTrace
import com.liuyao.demo.trace.Trace

/**
 * 轨迹仓库端口（由用例层定义，外层实现）。
 *
 * `beforeWrite` 是"先写 pending、再写轨迹"的提交协议入口：id 在回调时已经确定，
 * 回调里可以把它写进会话；回调抛异常由实现决定是否继续（当前实现继续写轨迹，
 * 只是失去崩溃恢复能力）。
 */
interface TraceRepository {
    fun save(
        trace: Trace,
        stats: ShakeStats,
        ranges: SensorRanges? = null,
        beforeWrite: ((String) -> Unit)? = null,
    ): StoredTrace

    fun list(): List<StoredTrace>
    fun load(id: String): Trace
    fun sha256Of(id: String): String?
    fun exists(id: String): Boolean
    fun clear(): Int
    fun recordSolution(id: String, solution: Solution): StoredTrace
}

/** 会话仓库端口：读写 session.json；具体格式由实现决定。 */
interface SessionRepository {
    fun load(params: Params = Params()): Session
    fun save(session: Session)
    fun loadPending(): String?
}
