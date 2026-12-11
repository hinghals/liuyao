package com.liuyao.demo.trace

import com.liuyao.demo.capture.ShakeStats

/**
 * manifest 的编解码。字段名与开发计划 §7 一致（snake_case），
 * 顺序固定，方便人眼和 diff 工具看。
 *
 * 顶层形状：
 * ```json
 * {
 *   "version": 1,
 *   "traces": [ { "id": …, "file": …, "sha256": …, "t0_ns": …,
 *                 "stats": { … } | null, "solution": { … } | null } ]
 * }
 * ```
 */
internal object Manifest {

    private const val VERSION = 1L

    fun encode(entries: List<StoredTrace>): ByteArray =
        Json.write(jsonObj(
            "version" to JsonValue.Num(VERSION.toString()),
            "traces" to JsonValue.Arr(entries.map(::encodeEntry)),
        )).toByteArray(Charsets.UTF_8)

    private fun encodeEntry(e: StoredTrace): JsonValue = jsonObj(
        "id" to JsonValue.Str(e.id),
        "file" to JsonValue.Str(e.file),
        "sha256" to JsonValue.Str(e.sha256),
        "t0_ns" to JsonValue.Num(e.t0Ns.toString()),
        "stats" to (e.stats?.let(::encodeStats) ?: JsonValue.Null),
        "ranges" to (e.ranges?.let(::encodeRanges) ?: JsonValue.Null),
        "solution" to (e.solution?.let(::encodeSolution) ?: JsonValue.Null),
    )

    private fun encodeRanges(r: SensorRanges): JsonValue = jsonObj(
        "accel" to num(r.accel),
        "gyro" to num(r.gyro),
    )

    /**
     * 非有限浮点不能直接写出：Float.NaN.toString() 得到 NaN，Infinity 同理，
     * 都不是合法 JSON——整份 manifest 会因此不可解析，重建时别的条目也会被清空。
     * 这类值只可能来自畸形输入，写成 0 并让 saturated 标记承担语义。
     */
    private fun num(v: Float): JsonValue = JsonValue.Num(if (v.isFinite()) v.toString() else "0")

    private fun encodeStats(s: ShakeStats): JsonValue = jsonObj(
        "accel_n" to JsonValue.Num(s.accelCount.toString()),
        "gyro_n" to JsonValue.Num(s.gyroCount.toString()),
        "duration_us" to JsonValue.Num(s.durationUs.toString()),
        "accel_gaps" to JsonValue.Num(s.accelGaps.toString()),
        "gyro_gaps" to JsonValue.Num(s.gyroGaps.toString()),
        "ts_back" to JsonValue.Num(s.tsBack.toString()),
        "max_f" to num(s.maxF),
        "max_w" to num(s.maxW),
        "saturated" to JsonValue.Bool(s.saturated),
    )

    private fun encodeSolution(sol: Solution): JsonValue = jsonObj(
        "solver" to JsonValue.Str(sol.solver),
        "payload" to JsonValue.Str(sol.payload),
    )

    fun decode(bytes: ByteArray): List<StoredTrace> {
        val root = Json.parse(bytes.toString(Charsets.UTF_8)).asObject("manifest")
        val version = root.long("version", "manifest")
        if (version != VERSION) {
            throw ManifestFormatException("manifest 版本不支持：$version，本实现只读 $VERSION")
        }
        val traces = root.fields["traces"] as? JsonValue.Arr
            ?: throw ManifestFormatException("manifest.traces 应为数组")
        return traces.items.mapIndexed { index, item -> decodeEntry(item, index) }
    }

    private fun decodeEntry(item: JsonValue, index: Int): StoredTrace {
        val where = "manifest.traces[$index]"
        val o = item.asObject(where)
        return StoredTrace(
            id = o.str("id", where),
            file = o.str("file", where),
            sha256 = o.str("sha256", where),
            t0Ns = o.long("t0_ns", where),
            stats = o.nullable("stats", where)?.let { decodeStats(it.asObject("$where.stats"), "$where.stats") },
            // ranges 是后加的字段：加量程之前录的清单里根本没有这一项，缺字段要当 null
            ranges = o.optionalNullable("ranges")?.let { decodeRanges(it.asObject("$where.ranges"), "$where.ranges") },
            solution = o.nullable("solution", where)?.let { decodeSolution(it.asObject("$where.solution"), "$where.solution") },
        )
    }

    private fun decodeRanges(o: JsonValue.Obj, where: String): SensorRanges = SensorRanges(
        accel = o.float("accel", where),
        gyro = o.float("gyro", where),
    )

    private fun decodeStats(o: JsonValue.Obj, where: String): ShakeStats = ShakeStats(
        accelCount = o.int("accel_n", where),
        gyroCount = o.int("gyro_n", where),
        durationUs = o.int("duration_us", where),
        accelGaps = o.int("accel_gaps", where),
        gyroGaps = o.int("gyro_gaps", where),
        tsBack = o.int("ts_back", where),
        maxF = o.float("max_f", where),
        maxW = o.float("max_w", where),
        saturated = o.bool("saturated", where),
    )

    private fun decodeSolution(o: JsonValue.Obj, where: String): Solution = Solution(
        solver = o.str("solver", where),
        payload = o.str("payload", where),
    )
}
