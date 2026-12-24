package com.liuyao.demo.reading

import com.liuyao.demo.chart.ChartRequest
import com.liuyao.demo.chart.ChartRules
import com.liuyao.demo.chart.EarthlyBranch
import com.liuyao.demo.chart.GanzhiBasis
import com.liuyao.demo.chart.GanzhiCalendar
import com.liuyao.demo.chart.HeavenlyStem
import com.liuyao.demo.divination.ChartSource
import com.liuyao.demo.divination.HexagramDraft
import com.liuyao.demo.divination.HexagramValue
import com.liuyao.demo.divination.LineValue
import java.time.LocalDateTime
import java.time.ZoneId

enum class ReadingPage { HOME, MANUAL, CAST_CONFIRM, CHART }

/**
 * 手动指定/排盘页面当前可恢复的状态。
 *
 * 只保存输入（草稿、时间、干支依据、规则请求），不保存排盘结果；结果由请求重新计算。
 */
data class ReadingSnapshot(
    val page: ReadingPage = ReadingPage.HOME,
    val draft: List<LineValue?> = List(HexagramDraft.LINE_COUNT) { null },
    val manualAt: LocalDateTime? = null,
    val zoneId: ZoneId? = null,
    val request: ChartRequest? = null,
    val manualGanzhi: GanzhiBasis? = null,
)

/**
 * 单行文本编码，供 SharedPreferences 原子写一个值。
 *
 * v2 在 v1 尾部追加手动页与请求各自的三项干支依据；仍能读取旧版 v1 数据。
 * 所有字段本身都不含 `|`，因此不需要转义；任何字段损坏都返回 null，回到首页。
 */
object ReadingSnapshotCodec {
    private const val MAGIC_V1 = "liuyao-reading-v1"
    private const val MAGIC_V2 = "liuyao-reading-v2"

    fun encode(snapshot: ReadingSnapshot): String {
        val request = snapshot.request
        val manual = snapshot.manualGanzhi
        val basis = request?.ganzhi
        return listOf(
            MAGIC_V2,
            snapshot.page.name,
            snapshot.draft.joinToString(",") { it?.outcome?.toString() ?: "" },
            snapshot.manualAt?.toString().orEmpty(),
            snapshot.zoneId?.id.orEmpty(),
            request?.hexagram?.lines?.joinToString(",") { it.outcome.toString() }.orEmpty(),
            request?.castAt?.toString().orEmpty(),
            request?.zoneId?.id.orEmpty(),
            request?.source?.name.orEmpty(),
            request?.rulesVersion.orEmpty(),
            manual?.monthBranch?.ordinal?.toString().orEmpty(),
            manual?.dayStem?.ordinal?.toString().orEmpty(),
            manual?.dayBranch?.ordinal?.toString().orEmpty(),
            basis?.monthBranch?.ordinal?.toString().orEmpty(),
            basis?.dayStem?.ordinal?.toString().orEmpty(),
            basis?.dayBranch?.ordinal?.toString().orEmpty(),
        ).joinToString("|")
    }

    fun decode(raw: String): ReadingSnapshot? = try {
        val parts = raw.split('|')
        when (parts.firstOrNull()) {
            MAGIC_V2 -> decodeV2(parts)
            MAGIC_V1 -> decodeV1(parts)
            else -> null
        }
    } catch (_: RuntimeException) {
        null
    }

    private fun decodeV2(parts: List<String>): ReadingSnapshot? {
        if (parts.size != 16) return null
        val page = ReadingPage.valueOf(parts[1])
        val draft = decodeDraft(parts[2])
        val manualAt = parts[3].takeIf { it.isNotEmpty() }?.let(LocalDateTime::parse)
        val zone = parts[4].takeIf { it.isNotEmpty() }?.let(ZoneId::of)
        val manualBasis = if (parts[10].isEmpty() && parts[11].isEmpty() && parts[12].isEmpty()) {
            null
        } else {
            decodeBasis(parts[10], parts[11], parts[12])
        }
        val request = if (parts[5].isEmpty()) null else decodeRequest(parts, basisOffset = 13)
        if (!pageStateValid(page, request)) return null
        return ReadingSnapshot(page, draft, manualAt, zone, request, manualBasis)
    }

    private fun decodeV1(parts: List<String>): ReadingSnapshot? {
        if (parts.size != 10) return null
        val page = ReadingPage.valueOf(parts[1])
        val draft = decodeDraft(parts[2])
        val manualAt = parts[3].takeIf { it.isNotEmpty() }?.let(LocalDateTime::parse)
        val zone = parts[4].takeIf { it.isNotEmpty() }?.let(ZoneId::of)
        val request = if (parts[5].isEmpty()) null else decodeRequest(parts, basisOffset = null)
        if (!pageStateValid(page, request)) return null
        return ReadingSnapshot(page, draft, manualAt, zone, request)
    }

    private fun pageStateValid(page: ReadingPage, request: ChartRequest?): Boolean =
        page != ReadingPage.CAST_CONFIRM && page != ReadingPage.CHART || request != null

    private fun decodeDraft(raw: String): List<LineValue?> {
        val parts = raw.split(',')
        require(parts.size == HexagramDraft.LINE_COUNT) { "草稿必须六行" }
        return parts.map { token ->
            if (token.isEmpty()) null else LineValue.fromOutcome(token.toInt())
                ?: throw IllegalArgumentException("非法爻值：$token")
        }
    }

    private fun decodeRequest(parts: List<String>, basisOffset: Int?): ChartRequest {
        val lines = parts[5].split(',').map { token ->
            LineValue.fromOutcome(token.toInt()) ?: throw IllegalArgumentException("非法爻值：$token")
        }
        val castAt = LocalDateTime.parse(parts[6])
        val zone = ZoneId.of(parts[7])
        val source = ChartSource.valueOf(parts[8])
        val rulesVersion = parts[9]
        val basis = basisOffset?.let { decodeBasis(parts[it], parts[it + 1], parts[it + 2]) }
            ?: GanzhiCalendar.basisOf(castAt, zone)
        val request = ChartRequest(
            hexagram = HexagramValue.of(lines),
            castAt = castAt,
            zoneId = zone,
            source = source,
            ganzhi = basis,
            rulesVersion = rulesVersion,
        )
        require(rulesVersion == ChartRules.VERSION) { "规则版本不匹配" }
        return request
    }

    private fun decodeBasis(month: String, stem: String, branch: String): GanzhiBasis {
        require(month.isNotEmpty() && stem.isNotEmpty() && branch.isNotEmpty()) { "干支字段不完整" }
        return GanzhiBasis(
            monthBranch = EarthlyBranch.entries[month.toInt()],
            dayStem = HeavenlyStem.entries[stem.toInt()],
            dayBranch = EarthlyBranch.entries[branch.toInt()],
        )
    }
}
