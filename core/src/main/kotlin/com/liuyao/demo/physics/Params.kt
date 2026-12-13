package com.liuyao.demo.physics

/** 容器形状（v2.11）。见 [GeometryConfig.container]。 */
enum class ContainerShape { BOX, SHELL, SPHERE }

/**
 * 几何：铜钱与盒子。
 *
 * 注意盒子原点在**角**上，内腔是 `[0,Lx]×[0,Ly]×[0,Lz]`，所以"盒子中央"是
 * `(Lx/2, Ly/2, …)`，不是 `(0,0,…)`——这里曾把铜钱放进墙里，Baumgarte 把它弹飞。
 */
data class GeometryConfig(
    /** 铜钱半径：直径 22mm（真实铜钱）。 */
    val r: Float = 0.011f,
    /** 厚度 2mm（真铜钱 1.2–2mm）。 */
    val h: Float = 0.002f,
    /** 方孔边长：6mm（真实方孔圆钱，孔 = 币径的 0.27）。 */
    val holeSide: Float = 0.006f,
    /**
     * 质量：以"实心 22mm 币 3.1g"为基准，按**实际面积比**扣掉方孔。
     * 用公式而不是硬编码，改 r 或 holeSide 时质量自动跟随（密度自洽）。
     */
    val m: Float = 0.0031f * (((Math.PI * r * r) - (holeSide * holeSide)) / (Math.PI * r * r)).toFloat(),
    /** 盒子内腔：66mm 立方体。 */
    val lx: Float = 0.066f,
    val ly: Float = 0.066f,
    /** 盒内腔高度：66mm（立方体）。 */
    val lz: Float = 0.066f,
    /**
     * **容器形状**（v2.10，规范 §32）。
     *
     * `false` = 长方体（六面）。
     * `true` = **龟壳**：平底 `z=0` + 抛物面穹顶 `ρ = R0·√(1 − z/lz)`，`R0 = lx/2`。
     *
     * 为什么换形状：长方体的四面竖墙是**平的**，币立着把脸贴上去是**面接触**，
     * 三点流形给出内切半径 5.2 mm 的支撑多边形，质心偏 5 mm 都还站得住——
     * 实测 12% 的币最后立着，而现实里不可能。
     *
     * 抛物面的关键性质：`R'(z) = −R0/(2·lz·√(1−z/lz))`，**在 z=0 处就是 −R0/(2lz) ≠ 0**，
     * 所以整个穹顶**没有一条竖直切线**。币压在穹顶上时法向的竖直分量恒为
     * `R'/√(1+R'²) < 0`（向下），币会被推下去；而且穹顶是曲面，币只能在**一点**上平衡，
     * 形不成支撑面。两重保险。
     */
    /**
     * **容器形状**（v2.11，规范 §33）。取代上面的 [shell]。
     *
     * - `BOX`：66 mm 立方体。
     * - `SHELL`：平底 + 抛物面穹顶。
     * - `SPHERE`：**纯球**。
     *
     * **为什么最终选球**：容器固定在手机上，重力在容器系里表现为比力 `f`。
     * 实测 `f` 与容器 +z 的夹角是 **137°–178°**——手机是斜着拿的。
     * 盒子和龟壳都有主轴，所以"哪一面是底"取决于手机怎么拿：
     * **同一个人换个手势，物理就变了。** 对一个占卜仪器这是硬伤。
     *
     * 球体在 `SO(3)` 下不变，所以容器的几何与重力方向的相对关系**与手机姿态无关**，
     * 动力学只依赖 `f` 本身（物理量）。
     *
     * 而且球体在"减少立着"上不比龟壳差：球面法向恒为径向，
     * 币的平面脸只能**点接触**，没有支撑多边形；币平放在球底时切平面必须垂直径向（竖直），
     * 所以**币被强制水平**，倾斜就抬高重心 ⟹ 稳定。赤道处虽然曲面竖直，但径向水平，
     * 法向撑不住重力，站不住。
     */
    val container: ContainerShape = ContainerShape.SPHERE,
    /** 旋转中心 = 盒中心（Θ 第 8 条改写）。 */
    val boxOrigin: Vec3 = Vec3(0.033f, 0.033f, 0.033f),
)

/** 材料：铜钱-壁、铜钱-铜钱。 */
data class MaterialConfig(
    val muCW: Float = 0.35f,
    val eCW: Float = 0.45f,
    val muCC: Float = 0.20f,
    val eCC: Float = 0.50f,
)

/** 求解器数值参数。`cfmEps > 0` 是 H1 的硬要求。 */
data class SolverConfig(
    val dt: Float = 1f / 2048f,
    val iterations: Int = 8,
    val cfmEps: Float = 1e-5f,
    val baumgarte: Float = 0.2f,
    val slop: Float = 1e-4f,
    val margin: Float = 1e-3f,
    val vRef: Float = 0.05f,
)

/**
 * 停稳与"推不动"（Θ 第 13 条）。
 *
 * @param maxPushSpeed Baumgarte 推出速度上限：位置修正不该凭空产生大力
 * @param staticFrictionRatio `μs = ratio × μk`
 */
data class SettleConfig(
    val epsV: Float = 0.02f,
    val epsW: Float = 2.5f,
    val settleSteps: Int = 32,
    /** 唤醒阈值：接触接近速度超过它就唤醒已睡眠的币（m/s）。取 vRef 量级。 */
    val wakeSpeed: Float = 0.05f,
    /** 睡眠判据：窗口内允许的位置漂移（m）。0.15 mm——比匀速滑动的 0.31 mm 紧，比抖动的净值松。 */
    val sleepMovePos: Float = 1.5e-4f,
    /** 睡眠判据：窗口内允许的姿态变化（rad）。2.9°。 */
    val sleepMoveAngle: Float = 0.05f,
    val maxPushSpeed: Float = 0.05f,
    val staticFrictionRatio: Float = 1.25f,
    /** 自旋摩擦强度（Θ 新增）：接触面力矩消耗纯自转的角动量。 */
    val spinFrictionGain: Float = 1f,
    /**
     * **滚动阻力**（Θ 新增，v2.5）：接触时对"绕直径滚动"的角速度施加恒定角减速度。
     *
     * 物理值：滚阻系数 `μ_r ≈ 0.002` ⟹ `ω̇ = 2 μ_r g / r = 2×0.002×9.81/0.011 ≈ 3.6 rad/s²`，
     * 一枚 1 rad/s 的币约 0.3 s 停住。
     *
     * **为什么必须有**（规范 §28）：币币接触改成圆盘后，币可以斜靠在另一枚上**持续摇摆**。
     * 实测总机械能恒定（0.0935→0.0955 mJ，±1%）——**无注入也无耗散**，
     * 而平地上没有切向力，滑动摩擦也不做功（静摩擦、无滑移）。
     * 于是它永远摇下去，ω 一直压在 epsW 之上，手机表现为"卡在等铜钱落定"。
     * 绕体轴的自转由 [spinFrictionGain] 管，这里管的是**绕直径滚动**那一分量。
     */
    val rollDecel: Float = 3.6f,
)

/** 限幅。`maxSteps` 只封顶收尾阶段；摇动阶段由轨迹长度决定。 */
data class LimitsConfig(
    /** 收尾预算：88mm 高的盒子会让铜钱多滚一会儿，6144 不够（真实摇卦也有转很久的情况）。 */
    /**
     * 收尾预算：**不封顶**（`Int.MAX_VALUE`）。
     *
     * 真实摇卦里铜钱有时会原地转很久才停，这种"长尾"本身就是随机性的一部分，
     * 不该被打断——打断就会读到一个还没落定的姿态。所以这个上限只是防死循环的兜底，
     * 真实投掷永远碰不到（实测最长 12k 步）。
     */
    val maxSteps: Int = 100_000,
    val fMax: Float = 160f,
    val omegaMax: Float = 35f,
)

/** 模式与约定。换约定必须让 `paramsHash` 变。 */
data class ConventionsConfig(
    val simpleSideSign: Int = 1,
    val edgeVoidsSession: Boolean = true,
)

/**
 * 物理核的全部声明参数（规范 §3），按职责分成六个值对象。
 *
 * `deviations` 是 §14 要求的已知实现差异 + 本项目新增的条目：
 * "没写进 Θ 的实现差异 = 隐藏干预"，所以它进哈希。
 *
 * **v2.1（2026-12-12）删掉了原来的第 9 条。** 那条把"每投重抽初态"记成偏差，
 * 依据是 §2 的 A8（状态跨投掷延续）。但 A8 本身就是错的：大衍筮法每一爻都把
 * 四十九根**重新合拢再分**，三钱法每一爻都**重新摇**——每投独立是仪式的程序，
 * 不是简化。所以 A8 已撤销、改为 A8′（每投独立），这条不再是偏差。
 * 删除会改变 `paramsHash`，这是对的：模型的身份变了。
 */
data class Params(
    val geometry: GeometryConfig = GeometryConfig(),
    val material: MaterialConfig = MaterialConfig(),
    val solver: SolverConfig = SolverConfig(),
    val settle: SettleConfig = SettleConfig(),
    val limits: LimitsConfig = LimitsConfig(),
    val conventions: ConventionsConfig = ConventionsConfig(),
    val deviations: String = DEVIATIONS,
) {
    companion object {
        val DEVIATIONS: String = listOf(
            "1 长方体代替穹顶：几何与接触模型都变了",
            "2 恢复系数斜坡 e·clamp(eff/vRef)：为 H2 加的",
            "3 CFM 正则化：ε 是数值参数，不是物理",
            "4 顺序冲量 K 次：不是精确 LCP 解",
            "5 先录后算：输入是离散样本，不是连续函数",
            "6 float32：跨设备不保证位精确",
            "7 n_shake 标记：τ 从摇动结束起算，数学规范原稿漏了",
            "8 boxOrigin 取盒中心（原为任意偏移）：旋转系惯性力依赖它，改为几何中心才合理",
            "9 μ、e 未标定：沿用 §3 默认值（μCW 0.35 / eCW 0.45 / μCC 0.20 / eCC 0.50）",
            "10 停稳只看运动（§5.7 的\"必须平躺\"已移除）：斜停算停，朝向不确定由读面的 EDGE 标记处理",
            "11 EDGE 不作读数：币停在近乎垂直时整卦作废、从第一爻重摇（§6.2 原文是照读）",
            "12 新增 §3 没有的两个参数：maxPushSpeed（Baumgarte 推出限速）、staticFrictionRatio（μs/μk）",
            "13 面接触用三点流形（§5.4 只给一个支撑点）：平躺的币单点会被撬着走，不是塌缩成静止",
            "14 Ω 超过 omegaMax 时按比例截断并置饱和（§4.2 只对 f 规定了限幅）",
            "15 摩擦按 2D 合成模长钳位（真正的 Coulomb 圆锥）；此前的逐轴钳位是金字塔近似，" +
                "对角方向最多多给 √2 倍摩擦力且随盒子轴向各向异性",
            "16 冲量响应用预计算 3×3 矩阵 M = I⁻¹[r_b]×Rᵀ（与两次四元数旋转数学等价，仅浮点舍入不同）",
            "17 方孔圆钱：质量按面积比扣除、惯量用圆盘减中心方形的闭式解（孔居中，" +
                "z↦−z 对称保持，所以阴阳仍严格 50/50）",
            "18 币币接触由**胶囊**改为**圆盘**（v2.3）：胶囊把半径 r 也加在轴向，轴向半长成了 " +
                "h/2 + r = 12 mm（真值 1 mm），实测立起的币会悬在平躺的币上方 22.9 mm。" +
                "改成圆柱面-圆柱面的交替投影后中心距可到 2 mm（正常叠放）。" +
                "代价：单投耗时约 6 倍（桌面 JVM 0.031 → 0.185 s），仍远小于摇动时长",
            "19 面接触流形半径 0.7r → 0.95r（v2.5）：0.7r 够不到币缘，币一斜最深点就在 r 处，" +
                "差 (1−ρ/r)·r·sinθ，实测有币半埋进地板 1.94 mm。**不能用条件触发的第 4 个接触点**" +
                "（v2.4 试过）：那会在币微摇时反复开合，接触集不连续，沉降从 6.7 s 涨到 135 s 以上。" +
                "0.98r 也不行（沉降 40 s、出现悬空）。0.95r 实测最坏穿透 1.94 → 1.17 mm、沉降 6.7 s",
            "20 睡眠机制（v2.6）：币连续 settleSteps 步低于 epsV/epsW 就冻结 v/ω，" +
                "被接近速度 > wakeSpeed 的撞击唤醒；allSettled 改看逐枚的 asleep 标志。" +
                "理由见规范 §29：模型只有恢复系数与滑动摩擦两个耗散通道，" +
                "币在楔形里绕接触点摇摆时两条同时归零，能摇一辈子",
            "21 摇动期间禁止睡眠（v2.7）：allowSleep 只在 n >= shakeEndIndex 打开。" +
                "否则币会在摇动中途一个 15.6 ms 的静止窗口里睡着，之后每步 v 被清零，" +
                "剩下的几秒摇动完全无效——实测 6 条真机轨迹里 4 条的 tau = shakeEnd + 31",
            "22 edge 判据阈值 1e-3 → 0.05（v2.10，规范 §32.6）：1e-3 只对应距竖立 0.057°，" +
                "比睡眠判据自身的角分辨率（sleepMoveAngle = 2.9°）小五十倍。实测立着的币 " +
                "|轴·up| 落在 0.018–0.1，旧阈值一枚都标不出来，于是把由微小扰动决定的朝向" +
                "当成了确定的爻。0.05 正好等于判据分辨率。实测 80 投里 1 投标 EDGE（1.25%）",
            "23 三点流形改为**正六边形**（v2.12，规范 §34）：三点集合无法同时满足两个对称性——" +
                "体坐标重标号 q⊗S 要求 θ→−θ 封闭（{0,120,240} ✓），空间镜像 x→lx−x 要求 θ→180°−θ 封闭" +
                "（{90,210,330} ✓），而两者互斥且生成 D₃（6 阶）⟹ 必须是 {0,60,...,300}。" +
                "实测 n=7200：0.4875(−2.12σ) → 0.4956(−0.75σ) → **0.4983(−0.28σ)**，单调改善",

        ).joinToString("\n")
    }
}
