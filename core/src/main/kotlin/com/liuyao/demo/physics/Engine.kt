package com.liuyao.demo.physics

import com.liuyao.demo.trace.Trace
import com.liuyao.demo.trace.TraceCodec
import com.liuyao.demo.util.Hash
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 物理核入口（规范 §9 的 `Model.simulate`）。
 *
 * M0 是骨架：跑固定步数的空 step，并算回放摘要。
 * 按 §15 的交付顺序，接下来才是单币落地（T-ENERGY）、转动摩擦、三币互撞、容器摇晃。
 */
internal object Engine {

    /** 状态摘要的取样间隔（规范 §8：`stateBytes every 16 steps`）。 */
    const val DIGEST_STRIDE = ThrowRunner.DIGEST_STRIDE

    /**
     * 一次完整投掷：随机初态（可回放）+ 物理 + 停时 + 读面。
     *
     * 种子在**投掷开始时**就确定（见 [seedOf]），所以同一次摇动、
     * 同一个序号永远得到同一个卦——"随机"只体现在用户视角的不可预测上。
     */
    fun simulateThrow(trace: Trace, p: Params, throwIndex: Int): ThrowResult {
        val seed = seedOf(trace.t0Ns, throwIndex)
        return simulate(trace, RandomInitial.sample(seed, p), p, seed)
    }

    /**
     * 确定性种子：`SHA-256(t0_ns ‖ 投掷序号)` 的前 8 字节。
     *
     * **Θ 第 9 条（改写）**：以前用"整条轨迹字节 + 序号"，这样初态要等摇完才知道，
     * 没法边摇边算、也没法在开始时把三枚币画出来。改成用投掷开始时刻 `t0_ns`：
     * 开始时就能算、可回放（`t0_ns` 记在轨迹里），代价是所有历史结果作废。
     */
    fun seedOf(t0Ns: Long, throwIndex: Int): Long {
        val t0 = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(t0Ns).array()
        val indexBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(throwIndex).array()
        val digest = Hash.sha256(t0 + indexBytes)
        return ByteBuffer.wrap(digest).order(ByteOrder.BIG_ENDIAN).long
    }

    fun simulate(trace: Trace, state: SessionState, p: Params, seed: Long = 0L): ThrowResult {
        val inputHash = Hash.sha256Hex(TraceCodec.encode(trace))
        val motion = CapturedMotion(trace, p)

        // 停时只在摇动结束之后起算（§6.1）。trace.shake_end_us 是松手时刻。
        val shakeEndIndex = (trace.shakeEndUs / MICROS_PER_SECOND / p.solver.dt).toInt().coerceAtLeast(0)
        // 摇动阶段由用户决定（不设上限）；只有收尾阶段封顶 maxSteps。
        val runner = ThrowRunner(
            params = p,
            motion = motion,
            state = state,
            shakeEndIndex = shakeEndIndex,
            stepLimit = shakeEndIndex + p.limits.maxSteps,
        )
        runner.run()
        return runner.result(inputHash, seed)
    }
    /** §2 的 g，只在这里出现一次。 */
    const val GRAVITY: Float = 9.80665f

    /** 微秒 / 秒：把轨迹的 t_us 换成步数时用。 */
    private const val MICROS_PER_SECOND = 1e6f
}
