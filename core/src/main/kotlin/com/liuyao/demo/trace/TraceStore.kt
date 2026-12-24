package com.liuyao.demo.trace

import com.liuyao.demo.capture.ShakeStats
import com.liuyao.demo.application.port.TraceRepository
import com.liuyao.demo.util.Hash
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * 轨迹目录 + manifest。
 *
 * 目录布局：
 * ```
 * <dir>/manifest.json   清单，整份原子重写
 * <dir>/<id>.lytr       一条轨迹
 * ```
 *
 * 三条不变量：
 * 1. **manifest 是缓存，不是真相。** 删掉、写坏、或落后于磁盘时一律扫目录重建。
 *    重建能拿回 id / 哈希 / t0，但拿不回摘要里的 `saturated`（依赖量程），
 *    所以重建条目的 [StoredTrace.stats] 诚实置 null，不瞎填。
 * 2. **先落轨迹，后写清单。** 崩在两步之间只会留下"清单里没有的文件"，
 *    下次 [list] 会扫回来；反过来则会丢轨迹。
 * 3. **先 rename，后算哈希。** 登记的是真正落盘的那份内容的 SHA-256。
 *
 * 所有操作在同一把锁上串行，并发保存不丢条目（测试 #18）。
 */
/** 文件内容与 id 不符（被篡改、写坏、或复制错）。 */
class CorruptTraceException(message: String) : IOException(message)

class TraceStore(
    private val dir: File,
    private val atomic: AtomicFile = AtomicFile(),
) : TraceRepository {

    private val lock = Any()

    /**
     * 预编码的轨迹：id 在写盘前就能算出来。
     *
     * 提交事务需要"先写 pending、再写轨迹"：pending 里有 id，才能在进程被杀后
     * 知道该补投哪一条。把编码从 [save] 里拆出来，避免编码两次。
     */
    internal class PreparedTrace(
        val id: String,
        val bytes: ByteArray,
        val sha256: String,
        val t0Ns: Long,
    )

    internal fun prepare(trace: Trace): PreparedTrace {
        val bytes = TraceCodec.encode(trace)
        val sha256 = Hash.sha256Hex(bytes)
        return PreparedTrace(
            id = sha256.substring(0, ID_HEX),
            bytes = bytes,
            sha256 = sha256,
            t0Ns = trace.t0Ns,
        )
    }

    /**
     * 存一条轨迹并登记到 manifest。同一条轨迹重复保存是幂等的。
     *
     * [beforeWrite] 在 id 算好、轨迹写盘之前调用——提交方可以先把 pending 写进会话。
     */
    override fun save(
        trace: Trace,
        stats: ShakeStats,
        ranges: SensorRanges?,
        beforeWrite: ((String) -> Unit)?,
    ): StoredTrace {
        val prepared = prepare(trace)
        // pending 写失败不应阻止轨迹落盘；提交方自己保证幂等
        try {
            beforeWrite?.invoke(prepared.id)
        } catch (_: Exception) {
            // 回调方（CaptureViewModel/CastUseCase）会把失败归一成错误状态
        }
        return savePrepared(prepared, stats, ranges)
    }

    /** 兼容旧调用：没有 beforeWrite 的保存。 */
    fun save(trace: Trace, stats: ShakeStats, ranges: SensorRanges? = null): StoredTrace =
        save(trace, stats, ranges, null)

    /**
     * 写一条已预编码的轨迹并登记。
     *
     * 调用方可以在 [prepare] 之后、本方法之前把 id 写进 session 的 pending，
     * 从而把"轨迹已落盘、pending 未写"的窗口彻底消掉。
     */
    internal fun savePrepared(
        prepared: PreparedTrace,
        stats: ShakeStats,
        ranges: SensorRanges? = null,
    ): StoredTrace {
        synchronized(lock) {
            // 顺手清理陈旧临时文件：失败路径也会清，但正常运行时没人触发，
            // 崩溃残留会一直躺着。只删一分钟以前的，正在写的不能碰。
            deleteStrayTmp()

            val target = fileOf(prepared.id)
            writeAtomically(target, prepared.bytes)
            val sha256 = Hash.sha256Hex(target.readBytes())

            val existing = entries()
            val entry = StoredTrace(
                id = prepared.id,
                file = target.name,
                sha256 = sha256,
                t0Ns = prepared.t0Ns,
                stats = stats,
                solution = existing.firstOrNull { it.id == prepared.id }?.solution,
                ranges = ranges,
            )
            writeManifest(existing.filterNot { it.id == prepared.id } + entry)
            return entry
        }
    }

    /** 全部条目，按 [StoredTrace.t0Ns] 降序（新的在前）。 */
    override fun list(): List<StoredTrace> = synchronized(lock) { entries() }

    /** 已登记轨迹的完整 SHA-256；文件/清单里没有就返回 null。 */
    override fun sha256Of(id: String): String? = synchronized(lock) {
        // manifest 只是缓存；审计哈希必须以实际落盘文件为准（清单条目可能过期/被改）。
        val file = fileOf(id)
        if (!file.isFile) return@synchronized null
        val actual = runCatching { Hash.sha256Hex(file.readBytes()) }.getOrNull() ?: return@synchronized null
        actual.takeIf { it.startsWith(id) }
    }

    /** 轨迹文件是否还在。 */
    override fun exists(id: String): Boolean = synchronized(lock) { fileOf(id).isFile }

    /**
     * 清空全部轨迹（开新卦时用）。
     *
     * 删除所有 `.lytr` 与清单条目，顺手清掉陈旧临时文件。会话记录
     * （`session.json`）不在这里，由 `SessionStore` 自己管。
     *
     * @return 删掉的轨迹文件数
     */
    override fun clear(): Int {
        synchronized(lock) {
            val files = traceFiles()
            val failed = files.filter { it.isFile && !it.delete() }
            if (failed.isNotEmpty()) {
                throw IOException("无法删除轨迹文件：${failed.joinToString { it.name }}")
            }
            deleteStrayTmp()
            writeManifest(emptyList())
            return files.size
        }
    }

    /** 解码读回。文件缺失或损坏时抛异常，不返回半条轨迹。 */
    override fun load(id: String): Trace {
        synchronized(lock) {
            val file = fileOf(id)
            if (!file.isFile) throw FileNotFoundException("轨迹文件不存在：${file.name}")
            val bytes = file.readBytes()
            // id 是内容哈希的前 16 位：对不上说明文件被改过/写坏了，不能当成原轨迹
            if (!Hash.sha256Hex(bytes).startsWith(id)) {
                throw CorruptTraceException("轨迹内容与 id 不符：$id")
            }
            return TraceCodec.decode(bytes)
        }
    }

    /** 重算文件哈希并与 manifest 比对。文件缺失返回 false，不抛异常。 */
    fun verify(id: String): Boolean {
        synchronized(lock) {
            val entry = entries().firstOrNull { it.id == id } ?: return false
            val file = fileOf(id)
            if (!file.isFile) return false
            val actual = try {
                Hash.sha256Hex(file.readBytes())
            } catch (_: IOException) {
                return false
            }
            return actual == entry.sha256 && id.length == 16 && actual.startsWith(id)
        }
    }

    /** 记下求解结果，不动轨迹文件。 */
    override fun recordSolution(id: String, solution: Solution): StoredTrace {
        synchronized(lock) {
            val existing = entries()
            val current = existing.firstOrNull { it.id == id }
                ?: throw FileNotFoundException("没有这条轨迹：$id")
            val updated = current.copy(solution = solution)
            writeManifest(existing.filterNot { it.id == id } + updated)
            return updated
        }
    }

    fun fileOf(id: String): File = File(dir, "$id$EXT")

    fun manifestFile(): File = File(dir, MANIFEST)

    // ---------------------------------------------------------------- 内部

    /**
     * 读清单 + 扫目录补齐。
     *
     * 清单位于磁盘和内存之间，所以两种情况都要处理：
     * 清单整个不可用 → 全量重建；清单可用但漏了文件 → 把漏的补上。
     */
    private fun entries(): List<StoredTrace> {
        val known = readManifest() ?: return rebuild()
        val knownIds = known.mapTo(HashSet()) { it.id }
        val extra = traceFiles()
            .mapNotNull { file ->
                val id = file.name.removeSuffix(EXT)
                if (id in knownIds) null else recover(id, file)
            }
        val all = known + extra
        // 文件被外部删掉的条目是幽灵：留着会让 load() 抛异常、cast() 永久失败
        val alive = all.filter { fileOf(it.id).isFile }
        if (alive.size != all.size) {
            try {
                writeManifest(alive)
            } catch (_: IOException) {
                // 剪不掉就退化成"多几条幽灵"，下次再试
            }
        }
        return alive.sortedByDescending { it.t0Ns }
    }

    private fun rebuild(): List<StoredTrace> =
        traceFiles()
            .mapNotNull { file -> recover(file.name.removeSuffix(EXT), file) }
            .sortedByDescending { it.t0Ns }

    /** 从轨迹文件本身恢复条目：哈希重算，摘要无从恢复所以为 null。 */
    private fun recover(id: String, file: File): StoredTrace? = try {
        val bytes = file.readBytes()
        val trace = TraceCodec.decode(bytes)
        val sha = Hash.sha256Hex(bytes)
        // id 必须是内容哈希前 16 位；名字对不上（复制/改名）的文件不能当合法轨迹恢复。
        if (id.length != 16 || !sha.startsWith(id)) return null
        StoredTrace(
            id = id,
            file = file.name,
            sha256 = sha,
            t0Ns = trace.t0Ns,
            stats = null,
            solution = null,
        )
    } catch (_: Throwable) {
        null // 解不开的文件（例如上次崩在写一半）不挡路，跳过
    }

    /** 清单读不出来（不存在 / JSON 坏了 / 版本不认识）就当它不存在。 */
    private fun readManifest(): List<StoredTrace>? = try {
        val file = manifestFile()
        if (!file.isFile) null else Manifest.decode(file.readBytes())
    } catch (_: Throwable) {
        null
    }

    private fun writeManifest(entries: List<StoredTrace>) {
        val sorted = entries.sortedByDescending { it.t0Ns }
        writeAtomically(manifestFile(), Manifest.encode(sorted))
    }

    private fun traceFiles(): List<File> =
        dir.listFiles { f: File -> f.isFile && f.name.endsWith(EXT) }?.toList() ?: emptyList()

    /**
     * 写文件，失败时清掉所有 `.tmp`。
     *
     * 清理放在这里而不是 [AtomicFile]：注入的替身可能只落半截就抛，
     * "目录里不留 .tmp" 必须由调用方兜底（测试 #17）。锁内执行，不会误删并发写。
     */
    private fun writeAtomically(target: File, bytes: ByteArray) {
        val parent = dir
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("无法创建轨迹目录：${parent.absolutePath}")
        }
        try {
            atomic.write(target, bytes)
        } catch (t: Throwable) {
            deleteStrayTmp()
            throw t
        }
    }

    /**
     * 清理**陈旧**的临时文件。
     *
     * 只删一分钟以前留下的：临时文件名里带 pid/线程/序号，另一个 `TraceStore` 实例
     * 可能正在写自己的 tmp，无条件全删会把别人的写入弄挂。
     */
    private fun deleteStrayTmp() {
        val cutoff = System.currentTimeMillis() - STALE_TMP_MS
        dir.listFiles { f: File -> f.isFile && f.name.endsWith(AtomicFile.TMP_SUFFIX) }
            ?.filter { it.lastModified() < cutoff }
            ?.forEach { it.delete() }
    }

    companion object {
        /** 临时文件多久算陈旧（毫秒）。 */
        private const val STALE_TMP_MS = 60_000L

        const val MANIFEST = "manifest.json"
        const val EXT = ".lytr"

        /** id 取 SHA-256 的前 16 个十六进制字符（64 bit），同轨迹天然幂等。 */
        private const val ID_HEX = 16
    }
}
