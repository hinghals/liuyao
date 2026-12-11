package com.liuyao.demo.solver

import com.liuyao.demo.trace.Solution

/** 求解器边界。v0.1 只有桩；v0.2 换成物理核，接口不变。 */
fun interface Solver {
    /** 入参是轨迹的 SHA-256，出参是结果记录。实现不得修改轨迹。 */
    fun solve(traceSha256: String): Solution
}

/**
 * 桩：轨迹哈希 → 假结果（开发计划 §2）。只用来打通"轨迹 → 结果记录"这段管道，
 * 验收不依赖它的取值。留一个可辨识的 `solver` 字段，好让旧记录能追溯到桩。
 */
class StubSolver : Solver {
    override fun solve(traceSha256: String): Solution =
        Solution(solver = "stub-v1", payload = """{"shaky_hash":"$traceSha256"}""")
}
