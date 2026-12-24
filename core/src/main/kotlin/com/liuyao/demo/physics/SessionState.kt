package com.liuyao.demo.physics

/**
 * 一枚铜钱。物理核会原地改它，所以是可变的。
 *
 * 速度存成**分量**而不是 [Vec3]：求解器每步要改几百次速度，每次包一个
 * `Vec3` 在 ART 上不会被栈上消除（JVM 会），真机上这就是主要开销。
 * `v` / `w` 两个属性只是兼容旧代码的视图，内部一律走分量。
 */
class Coin(
    p: Vec3 = Vec3.ZERO,
    q: Quat = Quat.IDENTITY,
    v: Vec3 = Vec3.ZERO,
    w: Vec3 = Vec3.ZERO,
) {
    @JvmField var p: Vec3 = p
    @JvmField var q: Quat = q

    @JvmField var vx: Float = v.x
    @JvmField var vy: Float = v.y
    @JvmField var vz: Float = v.z
    @JvmField var wx: Float = w.x
    @JvmField var wy: Float = w.y
    @JvmField var wz: Float = w.z

    var v: Vec3
        get() = Vec3(vx, vy, vz)
        set(value) {
            vx = value.x; vy = value.y; vz = value.z
        }

    var w: Vec3
        get() = Vec3(wx, wy, wz)
        set(value) {
            wx = value.x; wy = value.y; wz = value.z
        }

    /**
     * **睡眠状态**（v2.6，规范 §29）。
     *
     * 连续 `settleSteps` 步低于 `epsV` / `epsW` 就冻结；只有**真实撞击**
     * （接触的接近速度超过 `wakeSpeed`）才唤醒。
     *
     * 为什么需要：模型里只有两个耗散通道——恢复系数（撞击）与滑动摩擦（打滑）。
     * 一枚币在楔形里**绕接触点摇摆**时，接触点速度 `v + ω×r ≈ 0` ⟹ 摩擦不做功；
     * 又没有反复撞击 ⟹ 恢复系数也不起作用。**两条通道同时归零，它能摇一辈子。**
     * 这是模型缺了"维持接触下的材料阻尼"，而任何刚性求解器都补不出这一项。
     *
     * 冻结是标准做法（Box2D / Bullet / PhysX 都有），而且它不掩盖真实运动：
     * 只有**已经连续 N 步近乎静止**的刚体才会被冻结。
     */
    @JvmField var asleep: Boolean = false
    @JvmField var sleepTimer: Int = 0

    /** 睡眠判据的姿态锚点：窗口起点的位置与朝向（v2.8）。 */
    @JvmField var sleepAnchorP: Vec3 = Vec3(0f, 0f, 0f)
    @JvmField var sleepAnchorQ: Quat = Quat(0f, 0f, 0f, 1f)

    fun copy(): Coin = Coin(p, q, v, w)
}

/**
 * 会话状态：三枚铜钱**跨投掷持久化，不重置**（规范 §2）。
 * 这是"上一投的终态就是下一投的初态"的物理对应，也是 T3 遍历性的前提。
 */
class SessionState(val coins: List<Coin>) {

    init {
        require(coins.isNotEmpty()) { "至少一枚铜钱" }
    }

    fun copy(): SessionState = SessionState(coins.map { it.copy() })

    companion object {
        /**
         * 三枚躺在盒底，静止。生产会话始终是这么建。
         *
         * 注意坐标系：盒子原点在**角**上，内腔是 `[0,Lx]×[0,Ly]×[0,Lz]`，
         * 所以"盒子中央"是 `(Lx/2, Ly/2, …)`，不是 `(0,0,…)`。
         * 铜钱边缘离墙至少 [Params.r]。
         */
        fun threeCoinsAtRest(p: Params): SessionState {
            val z = p.geometry.h / 2f
            val r = p.geometry.r
            val w = p.geometry.lx
            val h = p.geometry.ly

            // 三枚**互不重叠**地躺在盒底：两枚贴左墙上下排，一枚靠右。以前是
            // (lx/2, [0.35, 0.5, 0.65]·ly) 三点共线、质心距 7.5 mm，
            // 互相重叠 10–17.5 mm，一建出来就违反"初态在盒内且不互穿"的约定。
            return SessionState(
                listOf(
                    Vec3(r, r, z),
                    Vec3(r, h - r, z),
                    Vec3(w - r, h / 2f, z),
                ).map { Coin(p = it) },
            )
        }

        /** 只用来测单币落地：M1 还没有币币接触，一枚就够。放在盒底正上方。 */
        fun singleCoinAt(z: Float, p: Params = Params()): SessionState =
            SessionState(listOf(Coin(p = Vec3(p.geometry.lx / 2f, p.geometry.ly / 2f, z))))
    }
}

/** 规范 §2 的分支位。 */
object Branch {
    const val NONE = 0
    const val EDGE = 1 shl 0
    const val TIMEOUT = 1 shl 1
    const val SATURATION = 1 shl 2
}

/**
 * 一次投掷的结果。
 *
 * @param outcome 6/7/8/9
 * @param traceDigest 状态摘要（FNV-1a 64），回放逐位比较用
 * @param inputSha256 输入轨迹的 SHA-256，把 v0.1 的轨迹和 v0.2 的结果绑在一起
 * @param seed 随机初态的确定性种子；同轨迹同序号同种子，可据此复现初态
 */
class ThrowResult(
    val outcome: Int,
    val faces: List<Int>,
    val tauSteps: Int,
    val branches: Int,
    val traceDigest: Long,
    val inputSha256: String,
    val seed: Long,
    val finalState: SessionState,
    /** 读面时用的「上」方向（实测比力归一化）。记进台账，才能离线重算读面。 */
    val up: Vec3 = Vec3(0f, 0f, 1f),
)
