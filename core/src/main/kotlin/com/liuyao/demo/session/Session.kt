package com.liuyao.demo.session

import com.liuyao.demo.physics.Branch
import com.liuyao.demo.physics.Faces
import com.liuyao.demo.physics.Params
import com.liuyao.demo.physics.ThrowResult

/**
 * 已投出的爻。v0.1 只到"阴阳"这一层：卦名、变爻、占断都不做。
 *
 * 从 v0.2 起，每一爻还带**可审计的来源**：轨迹哈希、投掷序号、参数哈希、
 * 模型版本、分支位和停时步数。这样换参数/换模型之后，仍然能回答
 * "这一爻是在哪个模型下算出来的"。
 *
 * @param outcome 6/7/8/9
 * @param traceId 这一爻对应的轨迹 id（内容哈希前 16 位，回溯用）
 */
data class CastLine(
    val outcome: Int,
    val traceId: String,
    /** 轨迹完整 SHA-256；旧 v1 会话没有这个字段，为空串。 */
    val traceSha256: String = "",
    /** 投掷初态的确定性种子（Θ 第 9 条）。 */
    val seed: Long = 0L,
    /** 这一次是第几爻（0..5）；旧会话为 -1。 */
    val throwIndex: Int = -1,
    /** 物理参数哈希（`paramsHash`）。 */
    val paramsHash: String = "",
    /** 物理核版本；模型变更时必须变。 */
    val engineVersion: String = "",
    /** 分支位：EDGE / TIMEOUT / SATURATION。 */
    val branches: Int = Branch.NONE,
    /** 停时步数；TIMEOUT 时为上界，旧会话为 -1。 */
    val tauSteps: Int = -1,
    /** 终态摘要（FNV-1a 64）。 */
    val traceDigest: Long = 0L,
    /** 这次投掷的墙钟时间（t0_ns），只用于显示/排序。 */
    val createdAtNs: Long = 0L,
    /**
     * **审计用**（v2.11）：三枚币各自读出的面（+1/−1）。
     *
     * 与 [outcome]、[up] 和 [finalQ] 一起，让台账**只凭自己**就能验算：
     * eadFace(q_i, up) == faces_i 且 outcomeOf(faces) == outcome。
     * 如果不记这三样，"程序判断对不对"就只能靠读代码，无法实证。
     */
    val faces: List<Int> = emptyList(),
    /** 读面时用的「上」方向（实测比力归一化）。 */
    val upX: Float = 0f,
    val upY: Float = 0f,
    val upZ: Float = 0f,
    /** 终态三枚币的姿态四元数，按 w,x,y,z 依次平铺（12 个数）。 */
    val finalQ: List<Float> = emptyList(),
) {
    val isYang: Boolean get() = Faces.isYang(outcome)
    val yinYang: String get() = Faces.yinYangOf(outcome)

    /** 少阳 / 老阳 / 少阴 / 老阴 —— 界面用的是这个。 */
    val label: String get() = Faces.lineName(outcome)
}

/**
 * 一次六爻占断：**唯一的会话概念**（领域层，不碰 IO）。
 *
 * 规则（Θ 第 12 条）：任一投出现 `BR_EDGE`（币立着）⇒ 整卦作废，从第一爻重摇。
 * 落盘交给 `trace.SessionStore`，这里只管状态与规则。
 *
 * 会话还持有**待投轨迹**（`pendingTraceId`）。它和六爻放在同一份文件里，
 * 由 `SessionStore` 一次原子写完成"记爻 + 清待投"，避免两个文件之间的崩溃窗口。
 */
class Session(
    private val params: Params = Params(),
) {

    // 主线程读、后台 cast 写；用 @Volatile 保证可见性，复合写仍由 CastUseCase 的锁串行化。
    @Volatile
    private var castLines: List<CastLine> = emptyList()

    /** 已投出的爻，顺序即爻序（第 1 爻 → 第 6 爻）。 */
    val lines: List<CastLine> get() = castLines

    internal class SessionSnapshot(
        val lines: List<CastLine>,
        val voided: Boolean,
        val throws: Int,
        val pendingTraceId: String?,
    )

    /** 因为立着而被作废过。作废后 [lines] 会被清空，下一次投掷重新从第 1 爻开始。 */
    @Volatile
    var voided: Boolean = false
        private set

    /** 一共投了几次（含作废的那些）。 */
    @Volatile
    var throws: Int = 0
        private set

    /** 已落盘、但还没记成爻的轨迹 id；与六爻在同一次原子写里清除。 */
    @Volatile
    var pendingTraceId: String? = null
        private set

    /** 下一次投掷是第几爻（1..6）；作废后回到 1。 */
    val currentLine: Int get() = castLines.size + 1

    val complete: Boolean get() = castLines.size == LINE_COUNT

    /** 给 UI 的爻名，例如 `["少阳", "少阴", …]`。 */
    fun lineLabels(): List<String> = castLines.map { it.label }

    /** 只要阴阳时的列表，例如 `["阳", "阴", …]`。 */
    fun yinYangList(): List<String> = castLines.map { it.yinYang }

    /** 标记"轨迹已落盘、等投爻"；null 表示清掉。 */
    fun markPending(traceId: String?) {
        pendingTraceId = traceId
    }

    /**
     * 用已知的物理结果记一爻（把"跑物理"和"记规则"分开，方便测试与复用）。
     *
     * 作废时清空已投的爻；满六爻后不再追加。成功记爻会清掉 pending——
     * 调用方负责把会话原子落盘。
     */
    fun acceptThrow(
        result: ThrowResult,
        traceId: String,
        paramsHash: String = "",
        engineVersion: String = "",
        throwIndex: Int = -1,
        createdAtNs: Long = 0L,
        traceSha256: String = result.inputSha256,
    ) {
        throws++
        pendingTraceId = null
        if (params.conventions.edgeVoidsSession && (result.branches and Branch.EDGE) != 0) {
            castLines = emptyList()
            voided = true
            return
        }
        if (castLines.size < LINE_COUNT) {
            castLines = castLines + CastLine(
                outcome = result.outcome,
                traceId = traceId,
                traceSha256 = traceSha256,
                seed = result.seed,
                throwIndex = throwIndex,
                paramsHash = paramsHash,
                engineVersion = engineVersion,
                branches = result.branches,
                tauSteps = result.tauSteps,
                traceDigest = result.traceDigest,
                createdAtNs = createdAtNs,
                faces = result.faces,
                upX = result.up.x,
                upY = result.up.y,
                upZ = result.up.z,
                finalQ = result.finalState.coins.flatMap { listOf(it.q.w, it.q.x, it.q.y, it.q.z) },
            )
        }
        voided = false
    }

    /** 取一份快照，供落盘失败时回滚。 */
    internal fun snapshot(): SessionSnapshot =
        SessionSnapshot(castLines, voided, throws, pendingTraceId)

    /** 回滚到快照。 */
    internal fun restore(s: SessionSnapshot) {
        castLines = s.lines
        voided = s.voided
        throws = s.throws
        pendingTraceId = s.pendingTraceId
    }

    /** 重开一卦：清空爻序、作废标记与待投标记。 */
    fun reset() {
        castLines = emptyList()
        voided = false
        throws = 0
        pendingTraceId = null
    }

    companion object {
        /** 六爻。 */
        const val LINE_COUNT = 6

        /** 从落盘的数据恢复（由 `trace.SessionStore` 用）。 */
        fun restored(
            lines: List<CastLine>,
            voided: Boolean,
            params: Params = Params(),
            pendingTraceId: String? = null,
        ): Session = Session(params).also {
            it.castLines = lines
            it.voided = voided
            it.pendingTraceId = pendingTraceId
        }
    }
}
