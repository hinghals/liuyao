package com.liuyao.demo.session

import com.liuyao.demo.trace.SessionStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * 会话落盘（基础设施层）：存-读-重开，杀进程不丢。
 */
class SessionStoreTest {

    @TempDir
    lateinit var tmp: File

    /** 42 存-读-重开 */
    @Test
    fun `42 会话落盘后可读回`() {
        val store = SessionStore(tmp)
        val session = Session()
        listOf(7, 8, 9, 6, 7, 8).forEachIndexed { i, outcome ->
            session.acceptThrow(
                com.liuyao.demo.physics.ThrowResult(
                    outcome = outcome,
                    faces = emptyList(),
                    tauSteps = 1,
                    branches = 0,
                    traceDigest = 0,
                    inputSha256 = "",
                    seed = 0,
                    finalState = com.liuyao.demo.physics.SessionState(
                        listOf(com.liuyao.demo.physics.Coin(p = com.liuyao.demo.physics.Vec3(0f, 0f, 0f))),
                    ),
                ),
                "trace-$i",
            )
        }

        store.save(session)

        val reopened = SessionStore(tmp).load()
        assertEquals(6, reopened.lines.size)
        assertEquals(listOf(7, 8, 9, 6, 7, 8), reopened.lines.map { it.outcome })
        assertEquals(listOf("阳", "阴", "阳", "阴", "阳", "阴"), reopened.yinYangList())
        assertEquals("trace-0", reopened.lines[0].traceId)
        assertFalse(reopened.voided)
        assertTrue(reopened.complete)
    }

    /** 42b 作废状态也持久化 */
    @Test
    fun `42b 作废状态也能存下来`() {
        val store = SessionStore(tmp)
        val session = Session()
        session.acceptThrow(edgeResult(), "x")
        store.save(session)

        val reopened = SessionStore(tmp).load()
        assertTrue(reopened.voided)
        assertEquals(emptyList<CastLine>(), reopened.lines, "作废后不能留着已投的爻")
    }

    /** 42c 文件损坏时返回空会话，不崩 */
    @Test
    fun `42c 文件损坏时返回空会话`() {
        SessionStore(tmp).file().writeText("{ 这不是 JSON")
        val reopened = SessionStore(tmp).load()
        assertEquals(emptyList<CastLine>(), reopened.lines)
        assertFalse(reopened.voided)
    }

    /** 42d 损坏的会话必须整份丢弃：不能"丢一条、后面的爻前移" */
    @Test
    fun `42d 非法爻值整份丢弃`() {
        SessionStore(tmp).file().writeText(
            """{"version":1,"voided":false,"lines":[
              {"outcome":7,"trace_id":"a"},
              {"outcome":5,"trace_id":"b"},
              {"outcome":8,"trace_id":"c"}]}""",
        )
        assertEquals(emptyList<CastLine>(), SessionStore(tmp).load().lines, "坏一条就整份不认")
    }

    /** 42e 超过六爻或"作废却带着爻"都算损坏 */
    @Test
    fun `42e 超六爻与作废带爻都算损坏`() {
        SessionStore(tmp).file().writeText(
            """{"version":1,"lines":[""" +
                """{"outcome":7,"trace_id":"a"},{"outcome":7,"trace_id":"b"},""" +
                """{"outcome":7,"trace_id":"c"},{"outcome":7,"trace_id":"d"},""" +
                """{"outcome":7,"trace_id":"e"},{"outcome":7,"trace_id":"f"},""" +
                """{"outcome":7,"trace_id":"g"}]}""",
        )
        assertEquals(emptyList<CastLine>(), SessionStore(tmp).load().lines)

        SessionStore(tmp).file().writeText(
            """{"version":1,"voided":true,"lines":[{"outcome":7,"trace_id":"a"}]}""",
        )
        assertEquals(emptyList<CastLine>(), SessionStore(tmp).load().lines)
    }
    /** 42f v2：审计字段与 pending 在同一份文件里往返 */
    @Test
    fun `42f v2 审计字段与待投标记往返`() {
        val store = SessionStore(tmp)
        val session = Session()
        session.acceptThrow(
            com.liuyao.demo.physics.ThrowResult(
                outcome = 7,
                faces = listOf(1, 1, 1),
                tauSteps = 31,
                branches = 0,
                traceDigest = 99L,
                inputSha256 = "full-sha",
                seed = 42L,
                finalState = com.liuyao.demo.physics.SessionState(
                    listOf(com.liuyao.demo.physics.Coin(p = com.liuyao.demo.physics.Vec3(0f, 0f, 0f))),
                ),
            ),
            traceId = "trace-7",
            paramsHash = "params-hash",
            engineVersion = "0.2.0",
            throwIndex = 0,
            createdAtNs = 123L,
        )
        session.markPending("pending-1")
        store.save(session)

        val reopened = SessionStore(tmp).load()
        assertEquals(1, reopened.lines.size)
        val line = reopened.lines.single()
        assertEquals("full-sha", line.traceSha256)
        assertEquals(42L, line.seed)
        assertEquals(0, line.throwIndex)
        assertEquals("params-hash", line.paramsHash)
        assertEquals("0.2.0", line.engineVersion)
        assertEquals(31, line.tauSteps)
        assertEquals(99L, line.traceDigest)
        assertEquals(123L, line.createdAtNs)
        assertEquals("pending-1", reopened.pendingTraceId)

        val raw = store.file().readText()
        assertTrue(raw.contains("\"version\": 2"), "必须写成 v2：$raw")
        assertTrue(raw.contains("\"trace_id\""), "v1 字段要保留，旧客户端才能读")
        assertTrue(raw.contains("\"params_hash\""), "审计字段必须落盘")
    }

    /** 42g v1 旧文件：缺审计字段按旧记录读，不判损坏 */
    @Test
    fun `42g v1 旧会话按缺省审计字段迁移`() {
        SessionStore(tmp).file().writeText(
            """{"version":1,"voided":false,"lines":[{"outcome":7,"trace_id":"a"}]}""",
        )
        val reopened = SessionStore(tmp).load()
        val line = reopened.lines.single()
        assertEquals("", line.paramsHash)
        assertEquals("", line.engineVersion)
        assertEquals(-1, line.throwIndex)
        assertEquals(-1, line.tauSteps)
        assertEquals(0L, line.seed)
    }

    /** 42h v0.1 的 pending.json 还能被 v2 读回来 */
    @Test
    fun `42h 兼容读取旧 pending 文件`() {
        SessionStore(tmp).file().writeText(
            """{"version":1,"voided":false,"lines":[]}""",
        )
        File(tmp, SessionStore.PENDING).writeText("""{"trace_id":"legacy-pending"}""")

        val reopened = SessionStore(tmp).load()
        assertEquals("legacy-pending", reopened.pendingTraceId)
    }

    /** v2 已经是 pending 的唯一真相，残留的旧文件不能把已清空/已重开的待投复活。 */
    @Test
    fun `42h2 v2 会话不再回退读取旧 pending`() {
        val store = SessionStore(tmp)
        store.save(Session())
        File(tmp, SessionStore.PENDING).writeText("""{"trace_id":"stale-legacy-pending"}""")

        val reopened = store.load()

        assertNull(reopened.pendingTraceId)
        assertTrue(File(tmp, SessionStore.NAME).readText().contains("\"version\": 2"))
    }

    @Test
    fun `42i 损坏的审计浮点字段整份丢弃而不静默截短`() {
        SessionStore(tmp).file().writeText(
            """{"version":2,"voided":false,"pending":null,"lines":[{"outcome":7,"trace_id":"a","faces":"1,bad,1"}]}""",
        )
        assertTrue(SessionStore(tmp).load().lines.isEmpty())

        SessionStore(tmp).file().writeText(
            """{"version":2,"voided":false,"pending":null,"lines":[{"outcome":7,"trace_id":"a","final_q":"1,2"}]}""",
        )
        assertTrue(SessionStore(tmp).load().lines.isEmpty())
    }

    @Test
    fun `42j 超范围整数不会被截窄成合法爻值`() {
        SessionStore(tmp).file().writeText(
            """{"version":2,"voided":false,"pending":null,"lines":[{"outcome":4294967302,"trace_id":"a"}]}""",
        )
        assertTrue(SessionStore(tmp).load().lines.isEmpty())

        SessionStore(tmp).file().writeText(
            """{"version":2,"voided":false,"pending":null,"lines":[{"outcome":7,"trace_id":"a","throw_index":4294967296}]}""",
        )
        assertTrue(SessionStore(tmp).load().lines.isEmpty())
    }

    private fun edgeResult() = com.liuyao.demo.physics.ThrowResult(
        outcome = 7,
        faces = emptyList(),
        tauSteps = 1,
        branches = com.liuyao.demo.physics.Branch.EDGE,
        traceDigest = 0,
        inputSha256 = "",
        seed = 0,
        finalState = com.liuyao.demo.physics.SessionState(
            listOf(com.liuyao.demo.physics.Coin(p = com.liuyao.demo.physics.Vec3(0f, 0f, 0f))),
        ),
    )
}
