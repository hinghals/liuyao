package com.liuyao.demo.trace

import com.liuyao.demo.physics.Branch
import com.liuyao.demo.physics.Params
import com.liuyao.demo.application.port.SessionRepository
import com.liuyao.demo.session.CastLine
import com.liuyao.demo.session.Session
import java.io.File

/**
 * 会话记录的存取（基础设施层，可以碰文件）。
 *
 * 目录里只有一份 `session.json`，整份原子重写。**待投标记也在这份文件里**：
 * "记爻 + 清 pending" 是同一次写入，崩溃不会留下"爻已记、pending 未清"的中间态。
 *
 * schema v2 仍然保留 v1 的 `outcome` / `trace_id` 字段，所以旧客户端读到新文件
 * 只会忽略新增字段，不会把整份会话判坏。v1 → v2 的迁移在读取时完成，不额外写盘；
 * 下一次 [save] 自然写成 v2。
 */
class SessionStore(private val dir: File, private val atomic: AtomicFile = AtomicFile()) : SessionRepository {

    fun file(): File = File(dir, NAME)

    /**
     * 读回会话。
     *
     * [params] 必须由调用方传入——会话规则（立着是否作废）由 Params 决定，
     * 用默认值会让自定义约定在恢复后失效。
     */
    override fun load(params: Params): Session {
        val f = file()
        if (!f.isFile) return Session(params)
        val parsed = runCatching { parse(f.readBytes(), params) }.getOrNull() ?: return Session(params)
        val session = parsed.session
        // 只有真正的 v1 会话才可能依赖外部 pending.json。v2 已把 pending 并入
        // session.json；此时旧文件即使因删除失败/断电残留，也不能复活已清空的待投标记。
        if (parsed.version == 1L && session.pendingTraceId == null) {
            readLegacyPending()?.let { session.markPending(it) }
        }
        return session
    }

    /** 兼容旧调用：默认参数。 */
    fun load(): Session = load(Params())

    override fun save(session: Session) {
        if (!dir.isDirectory) dir.mkdirs()
        val root = jsonObj(
            "version" to JsonValue.Num(VERSION.toString()),
            "voided" to JsonValue.Bool(session.voided),
            "pending" to encodePending(session.pendingTraceId),
            "lines" to JsonValue.Arr(session.lines.map(::encodeLine)),
        )
        atomic.write(file(), Json.write(root).toByteArray(Charsets.UTF_8))
        // v2 已把 pending 并入 session；旧文件留着只会造成两份真相
        File(dir, PENDING).delete()
    }

    private fun encodeLine(line: CastLine): JsonValue = jsonObj(
        // v1 字段：旧客户端仍能读
        "outcome" to JsonValue.Num(line.outcome.toString()),
        "trace_id" to JsonValue.Str(line.traceId),
        // v2 审计字段
        "trace_sha256" to JsonValue.Str(line.traceSha256),
        "seed" to JsonValue.Num(line.seed.toString()),
        "throw_index" to JsonValue.Num(line.throwIndex.toString()),
        "params_hash" to JsonValue.Str(line.paramsHash),
        "engine_version" to JsonValue.Str(line.engineVersion),
        "branches" to JsonValue.Num(line.branches.toString()),
        "tau_steps" to JsonValue.Num(line.tauSteps.toString()),
        "trace_digest" to JsonValue.Num(line.traceDigest.toString()),
        "created_at_ns" to JsonValue.Num(line.createdAtNs.toString()),
        // v2.11 审计字段：只凭台账就能重算读面
        "faces" to JsonValue.Str(line.faces.joinToString(",")),
        "up" to JsonValue.Str("${line.upX},${line.upY},${line.upZ}"),
        "final_q" to JsonValue.Str(line.finalQ.joinToString(",")),
    )

    /** 解析逗号分隔的浮点串；空串或缺失返回空表。 */
    private fun parseFloats(s: String?): List<Float> =
        if (s.isNullOrBlank()) emptyList()
        else s.split(',').map { token ->
            token.trim().toFloatOrNull()?.takeIf { it.isFinite() }
                ?: throw IllegalStateException("session 浮点字段损坏：$s")
        }

    private fun encodePending(traceId: String?): JsonValue =
        if (traceId == null) {
            JsonValue.Null
        } else {
            jsonObj("trace_id" to JsonValue.Str(traceId))
        }

    /**
     * **全有或全无**：任何一条爻不合法，整份会话视为损坏。
     *
     * 之前是逐条 `mapNotNull`，坏一条就丢一条——剩下的爻整体前移一位，
     * 用户看到的是一个"看似合法"但爻序错位的卦，比直接损坏更危险。
     */
    private class Parsed(val session: Session, val version: Long)

    private fun parse(bytes: ByteArray, params: Params): Parsed {
        val root = Json.parse(bytes.toString(Charsets.UTF_8)).asObject("session")
        val version = (root.fields["version"] as? JsonValue.Num)?.raw?.toLongOrNull() ?: 1L
        if (version != 1L && version != VERSION) {
            throw IllegalStateException("未知的会话版本：$version")
        }
        val items = (root.fields["lines"] as? JsonValue.Arr)?.items ?: emptyList()
        if (items.size > Session.LINE_COUNT) {
            throw IllegalStateException("会话超过 ${Session.LINE_COUNT} 爻：${items.size}")
        }

        val lines = items.map { item ->
            val o = item.asObject("session.lines[]")
            val outcomeLong = o.long("outcome", "session.lines[]")
            if (outcomeLong !in MIN_OUTCOME.toLong()..MAX_OUTCOME.toLong()) {
                throw IllegalStateException("非法爻值：$outcomeLong")
            }
            val outcome = outcomeLong.toInt()
            if (outcome !in MIN_OUTCOME..MAX_OUTCOME) {
                throw IllegalStateException("非法爻值：$outcome")
            }
            val faces = parseFloats(o.optionalStr("faces"))
            if (faces.isNotEmpty() && (faces.size != 3 || faces.any { it != 1f && it != -1f })) {
                throw IllegalStateException("session.faces 应为三枚 ±1")
            }
            val upText = o.optionalStr("up")
            val up = parseFloats(upText)
            if (!upText.isNullOrBlank() && up.size != 3) {
                throw IllegalStateException("session.up 应为三个浮点数")
            }
            val finalQText = o.optionalStr("final_q")
            val finalQ = parseFloats(finalQText)
            if (!finalQText.isNullOrBlank() && (finalQ.isEmpty() || finalQ.size % 4 != 0)) {
                throw IllegalStateException("session.final_q 应为完整四元数列表")
            }
            CastLine(
                outcome = outcome,
                traceId = o.str("trace_id", "session.lines[]"),
                // v1 没有这些字段：缺失按旧记录处理，不把文件判坏
                traceSha256 = o.optionalStr("trace_sha256") ?: "",
                seed = o.optionalLong("seed") ?: 0L,
                throwIndex = o.optionalInt("throw_index") ?: -1,
                paramsHash = o.optionalStr("params_hash") ?: "",
                engineVersion = o.optionalStr("engine_version") ?: "",
                branches = o.optionalInt("branches") ?: Branch.NONE,
                tauSteps = o.optionalInt("tau_steps") ?: -1,
                traceDigest = o.optionalLong("trace_digest") ?: 0L,
                faces = faces.map { it.toInt() },
                upX = up.getOrNull(0) ?: 0f,
                upY = up.getOrNull(1) ?: 0f,
                upZ = up.getOrNull(2) ?: 0f,
                finalQ = finalQ,
                createdAtNs = o.optionalLong("created_at_ns") ?: 0L,
            )
        }
        val voided = (root.fields["voided"] as? JsonValue.Bool)?.value ?: false
        if (voided && lines.isNotEmpty()) {
            throw IllegalStateException("作废的会话不该有爻：${lines.size} 条")
        }
        val pending = parsePending(root)
        return Parsed(Session.restored(lines, voided, params, pending), version)
    }

    private fun parsePending(root: JsonValue.Obj): String? {
        val p = root.fields["pending"] ?: return null
        if (p is JsonValue.Null) return null
        val o = p.asObject("session.pending")
        val id = o.str("trace_id", "session.pending")
        return if (id.isBlank()) null else id
    }

    // ---------------------------------------------------------------- 待投标记

    /**
     * "这条轨迹已经落盘、但还没投成功"。
     *
     * v2 起 pending 住在 `session.json` 里；这里仍兼容读取 v0.1 的 `pending.json`，
     * 下一次 [save] 会把旧文件删掉。
     */
    override fun loadPending(): String? = load().pendingTraceId ?: readLegacyPending()

    /**
     * 只改 pending 并落盘。
     *
     * 生产路径用 [Session.markPending] + [save] 一次写入；这个方法是给旧调用方和
     * 测试用的兼容入口。
     */
    fun savePending(traceId: String?) {
        val session = load()
        session.markPending(traceId)
        save(session)
    }

    private fun readLegacyPending(): String? {
        val f = File(dir, PENDING)
        if (!f.isFile) return null
        return runCatching {
            val root = Json.parse(f.readBytes().toString(Charsets.UTF_8)).asObject("pending")
            (root.fields["trace_id"] as? JsonValue.Str)?.value?.ifBlank { null }
        }.getOrNull()
    }

    // ---------------------------------------------------------------- JSON 宽容读取

    /** 字段可以整条不存在（v1 老文件），但存在时类型必须正确。 */
    private fun JsonValue.Obj.optionalStr(key: String): String? = when (val v = fields[key]) {
        null, is JsonValue.Null -> null
        is JsonValue.Str -> v.value
        else -> throw IllegalStateException("session.$key 应为字符串")
    }

    private fun JsonValue.Obj.optionalLong(key: String): Long? = when (val v = fields[key]) {
        null, is JsonValue.Null -> null
        is JsonValue.Num -> v.raw.toLongOrNull() ?: throw IllegalStateException("session.$key 不是整数")
        else -> throw IllegalStateException("session.$key 应为整数")
    }

    private fun JsonValue.Obj.optionalInt(key: String): Int? {
        val value = optionalLong(key) ?: return null
        if (value !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            throw IllegalStateException("session.$key 超出整数范围")
        }
        return value.toInt()
    }

    companion object {
        const val NAME = "session.json"
        const val PENDING = "pending.json"

        /** v2：pending 入会话 + 每爻审计字段。 */
        private const val VERSION = 2L

        /** 爻的合法取值：6 老阴、7 少阳、8 少阴、9 老阳。 */
        private const val MIN_OUTCOME = 6
        private const val MAX_OUTCOME = 9
    }
}
