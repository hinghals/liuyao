package com.liuyao.demo.physics

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 一次投掷的**可步进**运行器：把原来 `Engine.simulate` 里那个 for 循环拆出来。
 *
 * 离线（`Engine.simulate`）一次跑完；在线（[LiveThrow]）边收样本边推进。
 * 两条路的步进顺序、摘要采样、停稳判定完全一样，所以同一段轨迹 + 同一个种子
 * 得到的结果**逐位相同**（有等价性测试守着）。
 */
internal class ThrowRunner(
    private val params: Params,
    private val motion: MotionSource,
    state: SessionState,
    /** 摇动结束的步号；在线模式要等松手才能确定，所以可变。 */
    var shakeEndIndex: Int,
    /** 收尾阶段的步数上限；在线模式松手后才设。 */
    var stepLimit: Int,
) {
    val session: SessionState = state.copy()

    private val stepper = Stepper(params, motion, session)

    var steps: Int = 0
        private set

    private var digest: Long = FNV_OFFSET

    /** 自上次取走以来最重的一次撞墙（折算成速度变化，m/s）。 */
    private var impactPeak: Float = 0f
    private var tau: Int = -1
    private var hold: Int = 0
    private var up: Vec3 = Vec3(0f, 0f, 1f)

    val done: Boolean get() = tau >= 0 || steps >= stepLimit

    val settledTau: Int get() = tau

    /** 推进一整步；已经结束就什么都不做。 */
    fun step() {
        if (done) return
        val n = steps
        if (n % DIGEST_STRIDE == 0) digest = fnv1a(digest, stateBytes(session))
        up = Faces.upFrom(motion.at(n).f)

        // 摇动期间不许睡（v2.7），否则币会在摇动中途冻住，后面的摇动全部无效。
        stepper.allowSleep = n >= shakeEndIndex
        if (n >= shakeEndIndex && Faces.allSettled(session, params)) {
            if (++hold >= params.settle.settleSteps) {
                tau = n
                return
            }
        } else {
            hold = 0
        }
        stepper.step()
        if (stepper.lastImpactSpeed > impactPeak) impactPeak = stepper.lastImpactSpeed
        steps = n + 1
    }

    /** 跑到底（离线用）。 */
    fun run() {
        while (!done) step()
    }

    /** 取走并清零"最重撞击"（m/s），给手机振动用。 */
    fun drainImpact(): Float {
        val v = impactPeak
        impactPeak = 0f
        return v
    }

    fun result(inputSha256: String, seed: Long): ThrowResult {
        // 结算前清一次残余穿透：无论正常停稳还是撞上限，读面之前都做。只改位置不改朝向。
        stepper.finalizePositions()
        var t = tau
        var branches = if (motion.saturated) Branch.SATURATION else Branch.NONE
        if (t < 0) {
            t = stepLimit
            branches = branches or Branch.TIMEOUT
        }
        val finalDigest = fnv1a(digest, stateBytes(session))

        val faces = session.coins.map { Faces.readFace(it, up, params.conventions.simpleSideSign) }
        if (session.coins.any { Faces.isEdge(it, up) }) {
            branches = branches or Branch.EDGE
        }

        return ThrowResult(
            outcome = Faces.outcomeOf(faces),
            faces = faces,
            tauSteps = t,
            branches = branches,
            traceDigest = finalDigest,
            inputSha256 = inputSha256,
            seed = seed,
            finalState = session,
            up = up,
        )
    }

    companion object {
        const val DIGEST_STRIDE = 16
        private const val FNV_OFFSET: Long = -3750763034362895579L
        private const val FNV_PRIME: Long = 1099511628211L

        /** 三枚 × (p 3 + q 4 + v 3 + w 3) = 39 个 float。 */
        private fun stateBytes(s: SessionState): ByteArray {
            val buf = ByteBuffer.allocate(s.coins.size * 13 * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (c in s.coins) {
                buf.putFloat(c.p.x)
                buf.putFloat(c.p.y)
                buf.putFloat(c.p.z)
                buf.putFloat(c.q.w)
                buf.putFloat(c.q.x)
                buf.putFloat(c.q.y)
                buf.putFloat(c.q.z)
                buf.putFloat(c.v.x)
                buf.putFloat(c.v.y)
                buf.putFloat(c.v.z)
                buf.putFloat(c.w.x)
                buf.putFloat(c.w.y)
                buf.putFloat(c.w.z)
            }
            return buf.array()
        }

        private fun fnv1a(seed: Long, bytes: ByteArray): Long {
            var h = seed
            for (b in bytes) {
                h = h xor (b.toLong() and 0xFF)
                h *= FNV_PRIME
            }
            return h
        }
    }
}
