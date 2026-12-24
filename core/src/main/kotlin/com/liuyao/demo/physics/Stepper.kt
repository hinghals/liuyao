package com.liuyao.demo.physics

/**
 * 单步推进的门面（规范 §5.2）。
 *
 * 只负责编排顺序，具体三件事都在协作类里：
 * ```
 * 阶段          类                 职责
 * ----          -----------------  -----------------------------
 * 1 外力        Stepper            比力 + 四项惯性力（§5.3b）
 * 2 接触生成    ContactGenerator   墙（三点流形）+ 币币（胶囊）
 * 3 求解        ImpulseSolver      固定 K 次顺序冲量
 * 4 积分        Integrator         位置 + 四元数姿态
 * ```
 */
internal class Stepper(
    private val params: Params,
    private val motion: MotionSource,
    val state: SessionState,
) {

    /** 恒定比力的便捷构造：`Stepper(p, Vec3(0f,0f,g), state)`。 */
    constructor(params: Params, f: Vec3, state: SessionState) : this(params, StillMotion(f), state)

    private var stepIndex = 0

    /** 摇动结束后才允许睡眠（v2.7），由 ThrowRunner 在 shakeEndIndex 处打开。 */
    var allowSleep: Boolean = true

    /** 上一步各币是否贴着墙（边沿检测用）。 */
    private val wasTouching = BooleanArray(state.coins.size)
    private val touching = BooleanArray(state.coins.size)
    private val inContact = BooleanArray(state.coins.size)

    /** 本步"刚刚撞上墙"的强度（接近速度，m/s）；没有撞击就是 0。 */
    var lastImpactSpeed: Float = 0f
        private set

    private val generator = ContactGenerator(params)

    /** 诊断用：累计生成的币币接触数（量碰撞频率用，不影响物理）。 */
    val coinContacts: Long get() = generator.coinContacts
    private val solver = ImpulseSolver(params)
    private val integrator = Integrator(params)
    private val rollAxis = V3M()

    /** 接触对象池：每步复用，避免每步 new 一批 [Contact]。 */
    private val contacts = ContactPool()

    private companion object {
        /** 睡眠阻尼系数：每步乘一次。0.5 时 32 步后剩 2e-10，等于按住。 */
        const val SLEEP_DAMP = 0.5f
    }

    /**
     * 结算前把残余穿透**用平移**挪掉（v2.6，规范 §29）。
     *
     * 睡眠会把币冻住，包括它还陷在墙里 1.9 mm 的时候——实测过。但读面只关心朝向，
     * 平移不会改变朝向，所以在结算时单独修一遍位置是安全的，而且比让它在解算里
     * 慢慢被推出来更干净。只平移，不改速度、不改四元数。
     */
    /** 两个单位四元数之间的夹角（rad）。 */
    private fun angleBetween(a: Quat, b: Quat): Float {
        val d = kotlin.math.abs(a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w).coerceIn(0f, 1f)
        return 2f * kotlin.math.acos(d)
    }

    fun finalizePositions() {
        repeat(12) {
            generator.generate(state, contacts)
            var moved = false
            for (i in 0 until contacts.size) {
                val c = contacts[i]
                val depth = -c.gap - params.solver.slop
                if (depth <= 0f) continue
                val step = (depth * 0.5f).coerceAtMost(2e-4f)
                val d = c.n * step
                if (c.b == null) {
                    c.a.p += d
                } else {
                    c.a.p += d * 0.5f
                    c.b!!.p -= d * 0.5f
                }
                moved = true
            }
            if (!moved) return
        }
    }

    fun step() {
        val dt = params.solver.dt
        val m = motion.at(stepIndex++)

        // 1) 比力 + 四项惯性力（§5.3b）。容器系里算，不积分容器位姿。
        val gx = -m.fx
        val gy = -m.fy
        val gz = -m.fz
        val ox = m.omegaX
        val oy = m.omegaY
        val oz = m.omegaZ
        val dox = m.dOmegaX
        val doy = m.dOmegaY
        val doz = m.dOmegaZ
        val origin = params.geometry.boxOrigin
        for (coin in state.coins) {
            val xx = origin.x + coin.p.x
            val xy = origin.y + coin.p.y
            val xz = origin.z + coin.p.z
            val eulerX = -(doy * xz - doz * xy) // −Ω̇×x
            val eulerY = -(doz * xx - dox * xz)
            val eulerZ = -(dox * xy - doy * xx)
            val inX = oy * xz - oz * xy
            val inY = oz * xx - ox * xz
            val inZ = ox * xy - oy * xx
            val centrifugalX = -(oy * inZ - oz * inY) // −Ω×(Ω×x)
            val centrifugalY = -(oz * inX - ox * inZ)
            val centrifugalZ = -(ox * inY - oy * inX)
            val coriolisX = (oy * coin.vz - oz * coin.vy) * -2f // −2Ω×v
            val coriolisY = (oz * coin.vx - ox * coin.vz) * -2f
            val coriolisZ = (ox * coin.vy - oy * coin.vx) * -2f
            coin.vx += (((gx + eulerX) + centrifugalX) + coriolisX) * dt
            coin.vy += (((gy + eulerY) + centrifugalY) + coriolisY) * dt
            coin.vz += (((gz + eulerZ) + centrifugalZ) + coriolisZ) * dt
        }

        // 2) 接触生成（顺序固定，写进池子）
        generator.generate(state, contacts)

        // 2b) 本步哪些币真的贴着墙（gap≤0）。用上一帧比较，找出"刚刚撞上"的时刻。
        touching.fill(false)
        for (i in 0 until contacts.size) {
            val c = contacts[i]
            // 推测式接触会在穿透前就把币拦住，所以要按"进入接触裕度"来判，不能等 gap ≤ 0
            if (c.b != null || c.gap > params.solver.margin) continue
            for (k in state.coins.indices) if (state.coins[k] === c.a) touching[k] = true
        }

        // 2c) 本步**有接触**的币（墙与币币都算）——滚动阻力只作用在这些币上。
        inContact.fill(false)
        for (i in 0 until contacts.size) {
            val c = contacts[i]
            if (c.gap > params.solver.margin) continue
            for (k in state.coins.indices) {
                if (state.coins[k] === c.a || (c.b != null && state.coins[k] === c.b)) inContact[k] = true
            }
        }

        // 3) 顺序冲量
        solver.solve(contacts)


        // 3a) **滚动阻力**（v2.5）：接触中绕直径滚动的角速度，按恒定角减速度衰减。
        //
        // 依据（规范 §28）：斜靠在另一枚币上的币会绕接触点持续摇摆，实测总机械能恒定
        // （±1%）——既无注入也无耗散。平地上没有切向力，静摩擦又不做功（无滑移），
        // 所以它永远摇下去，ω 一直压在 epsW = 0.5 之上。真实铜钱约 0.3 s 就停。
        // 只扣"垂直于体轴"的那一分量；绕体轴的自转由 spinFrictionGain 管。
        val rollStep = params.settle.rollDecel * dt
        for (k in state.coins.indices) {
            if (!inContact[k]) continue
            val coin = state.coins[k]
            rollAxis.setRotate(coin.q, 0f, 0f, 1f)
            val ax = rollAxis.x
            val ay = rollAxis.y
            val az = rollAxis.z
            val along = coin.wx * ax + coin.wy * ay + coin.wz * az
            val px = coin.wx - ax * along
            val py = coin.wy - ay * along
            val pz = coin.wz - az * along
            val pl = kotlin.math.sqrt(px * px + py * py + pz * pz)
            if (pl <= 1e-7f) continue
            val scale = if (pl <= rollStep) 0f else (pl - rollStep) / pl
            coin.wx = ax * along + px * scale
            coin.wy = ay * along + py * scale
            coin.wz = az * along + pz * scale
        }


        // 3a) **睡眠**（v2.6，规范 §29）。逐枚币独立判定，不是"三枚同时"。
        //
        // 根本原因：模型只有恢复系数与滑动摩擦两个耗散通道。币在楔形里绕接触点摇摆时
        // v_rel ≈ 0（摩擦不做功）且无反复撞击（恢复系数不起作用）——**两条通道同时归零**，
        // 于是它永远摇下去，ω 一直压在 epsW 之上。这不是参数问题，是缺物理。
        //
        // 冻结是标准做法，而且不掩盖真实运动：只有连续 settleSteps 步都低于阈值的才冻结，
        // 被真实撞击（接近速度 > wakeSpeed）立刻唤醒。冻结的币在本步里充当静止支撑，
        // 这正是"一枚币压在另一枚上"应有的行为。
        // **摇动期间绝不允许睡**（v2.7）。`ThrowRunner` 在摇动结束的那一步才打开 [allowSleep]。
        //
        // 否则币会在摇动中途某个 15.6 ms 的静止窗口里睡着；睡着之后每步 v 都被清零，
        // 剩下的几秒摇动**完全无效**，结果由"它睡着那一刻的姿态"决定，不是由你摇的。
        // 实测 6 条真机轨迹里有 4 条的 `tau = shakeEnd + 31`（31 = settleSteps−1），
        // 就是"币在摇动中睡着、摇动一结束立刻判定停稳"。这已经污染了模型本身。
        if (!allowSleep) {
            for (k in state.coins.indices) {
                state.coins[k].asleep = false
                state.coins[k].sleepTimer = 0
            }
        } else {
            for (k in state.coins.indices) {
                val coin = state.coins[k]
                var wake = false
                for (i in 0 until contacts.size) {
                    val c = contacts[i]
                    if (c.a !== coin && c.b !== coin) continue
                    if (c.approach > params.settle.wakeSpeed) { wake = true; break }
                }
                if (wake) {
                    coin.asleep = false
                    coin.sleepTimer = 0
                    coin.sleepAnchorP = coin.p
                    coin.sleepAnchorQ = coin.q
                }
                if (coin.asleep) {
                    coin.v = Vec3.ZERO
                    coin.w = Vec3.ZERO
                    continue
                }
                // **判据：姿态在窗口内有没有实质变化**（v2.8），不是"瞬时速度小不小"。
                //
                // 为什么改：一枚 `z=1.2、ω=1.2` 的币明明是振荡，却因为它们之间的瞬时速度
                // 周期性越过阈值，`sleepTimer` 反复清零，永远睡不下去——实测同一条真机轨迹
                // 20 个种子里有 4 个跑满 10 万步（48.8 s）仍不停。
                // 而物理上 ±1° 的摇晃早该被材料阻尼吃掉，模型里没有这一项。
                //
                // 现在问的是：**这 32 步里，它的位置和朝向变了吗？**
                // 摇晃 ±1° 的币 ⟹ 窗口内姿态变化 ≤1° < 2.9° ⟹ 睡（读面不受影响）
                // 真正在倒的币 ⟹ 姿态变化几十度 ⟹ 不睡
                // **线性用瞬时速度，角量用窗口**（v2.8 最终版）。
                //  - 摇晃本质是**转动**：只看向姿态窗口，±1° 的振荡睡得下去；
                //  - 滑动本质是**平移**：用瞬时 |v|，被推着走的币（|v| > epsV）不会被打断。
                // 只用位置窗口会把「以 20 mm/s 被推着走」的币也冻住（实测位移 0.38 mm 就停了）。
                val moved = (coin.p - coin.sleepAnchorP).length() > params.settle.sleepMovePos
                val turned = angleBetween(coin.sleepAnchorQ, coin.q) > params.settle.sleepMoveAngle
                if (moved || turned) {
                    coin.sleepTimer = 0
                    coin.sleepAnchorP = coin.p
                    coin.sleepAnchorQ = coin.q
                } else if (++coin.sleepTimer >= params.settle.settleSteps) {
                    coin.asleep = true
                    coin.v = Vec3.ZERO
                    coin.w = Vec3.ZERO
                }
            }
        }

        // 3b) 撞击触感：只报"从没贴上 → 贴上"的那一步，强度取该步的接近速度。
        //      否则贴着墙的每一步都会被算成一次撞击，触感就成了持续嗡嗡。
        var impact = 0f
        for (i in 0 until contacts.size) {
            val c = contacts[i]
            if (c.b != null) continue
            val k = state.coins.indexOfFirst { it === c.a }
            if (k < 0 || !touching[k] || wasTouching[k]) continue
            if (c.approach > impact) impact = c.approach
        }
        System.arraycopy(touching, 0, wasTouching, 0, touching.size)
        lastImpactSpeed = impact

        // 4) 积分
        integrator.integrate(state, dt, m)
    }
}
