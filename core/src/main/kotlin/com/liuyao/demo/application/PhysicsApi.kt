package com.liuyao.demo.application

import com.liuyao.demo.physics.Engine
import com.liuyao.demo.physics.ParamHash
import com.liuyao.demo.physics.Params
import com.liuyao.demo.physics.ThrowResult
import com.liuyao.demo.trace.Trace
import com.liuyao.demo.trace.TraceCodec
import com.liuyao.demo.util.Hash

/**
 * 物理核的公开入口（APP 用）。
 *
 * `Engine` 是模块内部的；这里给外面留一个稳定的门面，顺便把"轨迹指纹"暴露出来，
 * 好让 APP 缓存判停结果、避免同一次投掷算两遍。
 */
object PhysicsApi {

    /**
     * 物理模型版本。
     *
     * **改任何会改变数值结果的实现（接触几何、求解顺序、积分）都必须 +1**，
     * 并把它写进每一条 `CastRecord`。`paramsHash` 只覆盖声明参数，覆盖不到
     * "实现变了但参数没变"的情况。
     */
    const val ENGINE_VERSION = "0.2.0"

    /** 同 [Engine.simulateThrow]：随机初态的种子由轨迹与投掷序号决定。 */
    fun evaluateThrow(trace: Trace, params: Params, throwIndex: Int): ThrowResult =
        Engine.simulateThrow(trace, params, throwIndex)

    /** 投掷种子（Θ 第 9 条）：SHA-256(t0_ns ‖ 序号)，开始时就能算。 */
    fun seedOf(t0Ns: Long, throwIndex: Int): Long = Engine.seedOf(t0Ns, throwIndex)

    /** 轨迹内容指纹：缓存键。同一段轨迹（同旗标）指纹相同。 */
    fun fingerprint(trace: Trace): String = Hash.sha256Hex(TraceCodec.encode(trace))

    /** 参数哈希：写进每条投掷记录，用来解释"这一爻是哪个模型算的"。 */
    fun paramsHash(params: Params): String = ParamHash.of(params)
}
