package com.liuyao.demo.trace

import com.liuyao.demo.capture.ShakeStats
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * M2 存储与管道：测试 #13–#19。
 *
 * 全部跑在临时目录上，不碰 Android。manifest 的具体字节格式在 #16 里只用
 * "写坏它"来表达，不在测试里断言 JSON 细节——格式变了测试不该红。
 */
class TraceStoreTest {

    @TempDir
    lateinit var tmp: File

    private lateinit var store: TraceStore

    @BeforeEach
    fun setUp() {
        store = TraceStore(tmp)
    }

    /** 13 存-列-取 */
    @Test
    fun `13 存-列-取：取出的轨迹与存入相等`() {
        val older = sampleTrace(t0Ns = T0)
        val newer = sampleTrace(t0Ns = T0 + 1_000_000_000L)
        val olderStats = statsOf(older)
        val newerStats = statsOf(newer)

        val so = store.save(older, olderStats)
        val sn = store.save(newer, newerStats)

        val entries = store.list()
        assertEquals(listOf(sn.id, so.id), entries.map { it.id }, "列表应按 t0Ns 降序，新的在前")
        assertTrue(store.manifestFile().isFile, "manifest.json 应落在目录里")

        // 轨迹逐位相等
        assertEquals(older, store.load(so.id))
        assertEquals(newer, store.load(sn.id))

        // 条目字段完整：文件名、哈希、摘要、i64 时间戳都要能从 manifest 读回
        assertEquals("${so.id}${TraceStore.EXT}", so.file)
        assertEquals(so.sha256, entries[1].sha256)
        assertEquals(older.t0Ns, entries[1].t0Ns, "t0_ns 走 JSON 也不能丢精度（1.7e18 > 2^53）")
        assertEquals(olderStats, entries[1].stats, "摘要应随条目一起持久化")
        assertNull(entries[1].solution, "未求解的条目结果为空")
    }

    /** 14 校验通过 */
    @Test
    fun `14 校验通过：未改动的轨迹 verify 为 true`() {
        val stored = store.save(sampleTrace(), statsOf(sampleTrace()))
        assertTrue(store.verify(stored.id))
    }

    /** 15 篡改检测 */
    @Test
    fun `15 篡改检测：改一个字节或删文件后 verify 为 false`() {
        val stored = store.save(sampleTrace(), statsOf(sampleTrace()))
        val file = store.fileOf(stored.id)
        val bytes = file.readBytes()
        assertTrue(bytes.isNotEmpty())

        // 翻掉最后一个字节的低位。长度和魔数都还合法，只有哈希对不上。
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0x01).toByte()
        file.writeBytes(bytes)
        assertFalse(store.verify(stored.id), "内容变了就必须报 false，不能靠解码成功蒙混")

        file.delete()
        assertFalse(store.verify(stored.id), "文件缺失也是 false，不能抛异常")
    }

    /** 16 manifest 损坏 */
    @Test
    fun `16 manifest 损坏：扫目录重建，不崩`() {
        val a = store.save(sampleTrace(t0Ns = T0), statsOf(sampleTrace(t0Ns = T0)))
        val b = store.save(sampleTrace(t0Ns = T0 + 1), statsOf(sampleTrace(t0Ns = T0 + 1)))

        store.manifestFile().writeText("""{"traces": [ 这不是 JSON""")

        val rebuilt = store.list()
        assertEquals(setOf(a.id, b.id), rebuilt.map { it.id }.toSet(), "重建后条目一个都不能少")
        rebuilt.forEach {
            assertNull(it.stats, "摘要没地方恢复，重建条目必须诚实标 null，不许瞎填")
            assertTrue(store.verify(it.id), "重建时重算了哈希，校验应照常可用")
        }
    }

    /** 16b 空目录 */
    @Test
    fun `16b 空目录：list 返回空表且不建目录`() {
        val missing = File(tmp, "not-created-yet")
        assertEquals(emptyList<StoredTrace>(), TraceStore(missing).list())
        assertFalse(missing.exists(), "只读操作不该顺手建目录")
    }

    /** 17 原子写 */
    @Test
    fun `17 原子写：写完无 tmp 残留，中途失败旧文件不变`() {
        val trace = sampleTrace()
        val stored = store.save(trace, statsOf(trace))
        val target = store.fileOf(stored.id)
        val goodBytes = target.readBytes()
        assertEquals(emptyList<File>(), tmpFiles(), "正常写完不该留下 .tmp")

        // 换成一个"写到一半就崩"的磁盘：tmp 已经落下半截，rename 没发生。
        val crashing = TraceStore(tmp, HalfWritingAtomicFile())
        assertThrows(IOException::class.java) { crashing.save(trace, statsOf(trace)) }

        assertArrayEquals(goodBytes, target.readBytes(), "失败后旧文件必须原封不动")
        assertEquals(emptyList<File>(), tmpFiles(), "失败后不该留下 .tmp（由 TraceStore 兜底清理）")
        assertEquals(1, TraceStore(tmp).list().size, "manifest 不能被半截写入污染")
    }

    /** 19 幽灵条目：文件被外部删掉后，清单和列表都不该再返回它 */
    @Test
    fun `21 文件被删掉的条目不再出现`() {
        val trace = sampleTrace(t0Ns = T0 + 100)
        val stored = store.save(trace, statsOf(trace))
        assertEquals(1, store.list().size)

        store.fileOf(stored.id).delete()

        assertEquals(0, store.list().size, "文件没了条目就不能留着")
        assertEquals(0, TraceStore(tmp).list().size, "重建后也不能复活")
    }

    /** 20 内容被改动后 load 必须拒绝（id 是内容哈希） */
    @Test
    fun `22 内容与 id 不符时拒绝加载`() {
        val trace = sampleTrace(t0Ns = T0 + 200)
        val stored = store.save(trace, statsOf(trace))
        val file = store.fileOf(stored.id)
        val bytes = file.readBytes()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
        file.writeBytes(bytes)

        assertThrows(CorruptTraceException::class.java) { store.load(stored.id) }
    }
    /** 17b 陈旧 tmp 会被清掉，正在写的（新鲜的）tmp 不能被误删 */
    @Test
    fun `17b 只清理陈旧的临时文件`() {
        val stale = File(tmp, "old.lytr.1.1.1.tmp").also { it.writeText("stale") }
        stale.setLastModified(System.currentTimeMillis() - 5 * 60_000L)
        val fresh = File(tmp, "live.lytr.2.2.2.tmp").also { it.writeText("fresh") }

        val trace = sampleTrace()
        store.save(trace, statsOf(trace))

        assertFalse(stale.exists(), "一分钟以前的临时文件应被清理")
        assertTrue(fresh.exists(), "新鲜的临时文件可能是别的实例正在写，不能删")
        fresh.delete()
    }
    /** 18 并发保存 */
    @Test
    fun `18 并发保存：10 线程同时存，manifest 不丢条目`() {
        val n = 10
        val pool = Executors.newFixedThreadPool(n)
        try {
            val gate = CountDownLatch(1)
            val futures = (1..n).map { i ->
                pool.submit<StoredTrace> {
                    gate.await()
                    val t = sampleTrace(t0Ns = T0 + i)
                    store.save(t, statsOf(t))
                }
            }
            gate.countDown()
            futures.forEach { it.get(30, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }

        val entries = store.list()
        assertEquals(n, entries.size, "条目不能丢")
        assertEquals(n, entries.map { it.id }.toSet().size, "id 不能重复")
        entries.forEach { assertTrue(store.verify(it.id), "条目 ${it.id} 应可校验") }
    }

    /** 19 结果记录 */
    @Test
    fun `19 结果记录：桩结果写入后能读回，字段完整`() {
        val trace = sampleTrace()
        val stored = store.save(trace, statsOf(trace))
        val solution = Solution(solver = "stub-v1", payload = """{"gua":"乾","dong":[1,3]}""")

        store.recordSolution(stored.id, solution)

        // 新开一个 store，结果必须是从磁盘读回来的，不是内存里的
        val reopened = TraceStore(tmp)
        val entry = reopened.list().single()
        assertEquals(solution, entry.solution)
        assertEquals("stub-v1", entry.solution?.solver)
        assertEquals("""{"gua":"乾","dong":[1,3]}""", entry.solution?.payload)

        // 记结果不能动轨迹本身
        assertEquals(trace, reopened.load(stored.id))
        assertTrue(reopened.verify(stored.id))
        assertEquals(stored.sha256, entry.sha256)
    }

    /** 19b 量程入库 */
    @Test
    fun `19b 量程随条目入库，没给量程的条目读回为 null`() {
        val withRanges = sampleTrace()
        val ranges = SensorRanges(accel = 78.453606f, gyro = 34.9063f)
        val a = store.save(withRanges, statsOf(withRanges), ranges)

        val without = sampleTrace(t0Ns = T0 + 1)
        val b = store.save(without, statsOf(without))

        val reopened = TraceStore(tmp).list().associateBy { it.id }
        assertEquals(ranges, reopened.getValue(a.id).ranges, "量程要能读回")
        assertNull(reopened.getValue(b.id).ranges, "没给量程就存 null，不要瞎填默认值")
    }

    @Test
    fun `20 改名复制的轨迹不能恢复成合法条目`() {
        val trace = sampleTrace()
        val stored = store.save(trace, statsOf(trace))
        val badId = "deadbeefdeadbeef"
        File(tmp, stored.file).copyTo(File(tmp, "$badId${TraceStore.EXT}"))
        store.manifestFile().delete()

        val entries = TraceStore(tmp).list()

        assertEquals(listOf(stored.id), entries.map { it.id }, "只有内容哈希与文件名一致的条目才是合法轨迹")
        assertFalse(TraceStore(tmp).verify(badId))
        assertThrows(CorruptTraceException::class.java) { TraceStore(tmp).load(badId) }
    }

    @Test
    fun `21 审计哈希以轨迹文件为准而不是过期的 manifest`() {
        val trace = sampleTrace()
        val stored = store.save(trace, statsOf(trace))
        val manifest = store.manifestFile()
        manifest.writeText(manifest.readText().replace(stored.sha256, "0".repeat(64)))

        val reopened = TraceStore(tmp)
        assertEquals(stored.sha256, reopened.sha256Of(stored.id), "清单哈希过期不能写进爻的审计字段")
        assertFalse(reopened.verify(stored.id), "verify 仍必须指出 manifest 与内容不一致")
    }

    // ---------------------------------------------------------------- 夹具

    private fun statsOf(trace: Trace): ShakeStats =
        ShakeStats.compute(trace, accelRange = 39.2f, gyroRange = 17.4f)

    private fun sampleTrace(t0Ns: Long = T0): Trace {
        fun stream(n: Int, stepUs: Int): SensorStream {
            val t = IntArray(n) { it * stepUs }
            val xyz = FloatArray(n * 3) { i -> (i % 7) * 0.5f - 1.5f }
            return SensorStream(t, xyz)
        }
        return Trace(
            t0Ns = t0Ns,
            shakeEndUs = 2_000,
            flags = 0,
            accel = stream(4, 2_500),
            gyro = stream(3, 5_000),
        )
    }

    private fun tmpFiles(): List<File> =
        tmp.walkTopDown().filter { it.isFile && it.name.endsWith(".tmp") }.toList()

    /** 模拟"写到一半掉电/磁盘满"：tmp 落下半截字节，然后抛异常，不清理。 */
    /**
     * 模拟"写到一半就失败"。真实 [AtomicFile] 失败时会清掉自己的 tmp（进程还活着），
     * 这里必须照做——否则测的是"进程崩溃后留下的孤儿 tmp"，那是另一条用例（17b）。
     */
    private class HalfWritingAtomicFile : AtomicFile() {
        override fun write(target: File, bytes: ByteArray) {
            val tmpFile = File(target.parentFile, target.name + ".${System.nanoTime()}.tmp")
            try {
                FileOutputStream(tmpFile).use { it.write(bytes, 0, bytes.size / 2) }
                throw IOException("模拟写入中途失败")
            } catch (t: Throwable) {
                tmpFile.delete()
                throw t
            }
        }
    }

    private companion object {
        const val T0 = 1_700_000_000_000_000_000L
    }
}
