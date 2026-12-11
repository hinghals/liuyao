package com.liuyao.demo.physics

import com.liuyao.demo.trace.Manifest
import com.liuyao.demo.trace.TraceCodec

/** 测试里读真机夹具。 */
object FixtureIo {

    fun loadManifest(): String =
        String(res("/fixtures/manifest.json"), Charsets.UTF_8)

    /** 7 条真机轨迹，按 id 排序，每条截到前 [cutUs] 微秒。 */
    fun realTraces(cutUs: Int = 3_000_000): List<com.liuyao.demo.trace.Trace> =
        Manifest.decode(res("/fixtures/manifest.json"))
            .sortedBy { it.id }
            .map { Stats.truncate(TraceCodec.decode(res("/fixtures/${it.file}")), cutUs) }

    private fun res(path: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream(path)) { "缺夹具：$path" }.use { it.readBytes() }
}
