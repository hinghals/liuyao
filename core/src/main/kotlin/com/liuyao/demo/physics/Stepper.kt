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

    /** 上一步各币是否贴着墙（边沿检测用）。 */
    private var wasTouching = BooleanArray(state.coins.size)

    /** 本步"刚刚撞上墙"的强度（接近速度，m/s）；没有撞击就是 0。 */
    var lastImpactSpeed: Float = 0f
        private set

    private val generator = ContactGenerator(params)

    /** 诊断用：累计生成的币币接触数（量碰撞频率用，不影响物理）。 */
    val coinContacts: Long get() = generator.coinContacts
    private val solver = ImpulseSolver(params)
    private val integrator = Integrator(params)

    /** 接触对象池：每步复用，避免每步 new 一批 [Contact]。 */
    private val contacts = ContactPool()

    private companion object {
        /** 睡眠阻尼系数：每步乘一次。0.5 时 32 步后剩 2e-10，等于按住。 */
        const val SLEEP_DAMP = 0.5f
    }

    fun step() {
        val dt = params.solver.dt
        val m = motion.at(stepIndex++)

        // 1) 比力 + 四项惯性力（§5.3b）。容器系里算，不积分容器位姿。
        val gEff = -m.f
        for (coin in state.coins) {
            val x = params.geometry.boxOrigin + coin.p
            val euler = -(m.dOmega cross x) // −Ω̇×x
            val centrifugal = -(m.omega cross (m.omega cross x)) // −Ω×(Ω×x)
            val coriolis = (m.omega cross coin.v) * -2f // −2Ω×v
            coin.v += (gEff + euler + centrifugal + coriolis) * dt
        }

        // 2) 接触生成（顺序固定，写进池子）
        generator.generate(state, contacts)

        // 2b) 本步哪些币真的贴着墙（gap≤0）。用上一帧比较，找出"刚刚撞上"的时刻。
        val touching = BooleanArray(state.coins.size)
        for (i in 0 until contacts.size) {
            val c = contacts[i]
            // 推测式接触会在穿透前就把币拦住，所以要按"进入接触裕度"来判，不能等 gap ≤ 0
            if (c.b != null || c.gap > params.solver.margin) continue
            for (k in state.coins.indices) if (state.coins[k] === c.a) touching[k] = true
        }

        // 2c) 本步**有接触**的币（墙与币币都算）——滚动阻力只作用在这些币上。
        val inContact = BooleanArray(state.coins.size)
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
            val axis = rotate(coin.q, Vec3(0f, 0f, 1f))
            val w = coin.w
            val along = w dot axis
            val perp = w - axis * along
            val pl = perp.length()
            if (pl <= 1e-7f) continue
            val scale = if (pl <= rollStep) 0f else (pl - rollStep) / pl
            coin.w = axis * along + perp * scale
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
        wasTouching = touching
        lastImpactSpeed = impact

        // 4) 积分
        integrator.integrate(state, dt, m)
    }
}
