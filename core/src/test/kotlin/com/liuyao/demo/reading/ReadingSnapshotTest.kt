package com.liuyao.demo.reading

import com.liuyao.demo.application.chartCastAt
import com.liuyao.demo.application.toChartHexagram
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
import com.liuyao.demo.session.CastLine
import com.liuyao.demo.session.Session
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class ReadingSnapshotTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")

    @Test
    fun `摇卦只读转换为六爻且起卦时间取第六爻记录`() {
        val outcomes = listOf(6, 7, 8, 9, 7, 8)
        val ns = 1_707_536_400_123_456_789L
        val lines = outcomes.mapIndexed { index, outcome ->
            CastLine(outcome = outcome, traceId = "trace-$index", createdAtNs = if (index == 5) ns else index.toLong())
        }
        val session = Session.restored(lines, voided = false)
        assertEquals(HexagramValue.fromOutcomes(outcomes), session.toChartHexagram())
        val expected = Instant.ofEpochSecond(Math.floorDiv(ns, 1_000_000_000L), Math.floorMod(ns, 1_000_000_000L))
        assertEquals(expected, session.chartCastAt())
    }

    @Test
    fun `未满六爻或旧记录没有墙钟时间时不生成排盘输入`() {
        val partial = Session.restored(listOf(CastLine(7, "trace")), false)
        assertNull(partial.toChartHexagram())
        assertNull(partial.chartCastAt())
        val partialWithWallClock = Session.restored(
            List(5) { CastLine(7, "trace-$it", createdAtNs = 1_707_536_400_000_000_000L) },
            false,
        )
        assertNull(partialWithWallClock.toChartHexagram())
        assertNull(partialWithWallClock.chartCastAt(), "未满六爻时不能把第五爻时间当成起卦时间")
        val old = Session.restored(List(6) { CastLine(7, "trace-$it") }, false)
        assertTrue(old.chartCastAt() == null)
    }

    @Test
    fun `手动草稿页面状态可以完整往返`() {
        val snapshot = ReadingSnapshot(
            page = ReadingPage.MANUAL,
            draft = listOf(null, LineValue.YOUNG_YIN, null, LineValue.OLD_YANG, null, LineValue.OLD_YIN),
            manualAt = LocalDateTime.of(2024, 2, 4, 16, 28, 12),
            zoneId = shanghai,
        )
        val decoded = ReadingSnapshotCodec.decode(ReadingSnapshotCodec.encode(snapshot))
        assertEquals(snapshot, decoded)
    }

    @Test
    fun `排盘请求页面恢复的是输入而非派生结果`() {
        val request = ChartRequest(
            hexagram = HexagramValue.of(List(6) { LineValue.OLD_YANG }),
            castAt = LocalDateTime.of(2024, 2, 10, 12, 0),
            zoneId = shanghai,
            source = ChartSource.CAST,
        )
        val snapshot = ReadingSnapshot(
            page = ReadingPage.CHART,
            manualAt = LocalDateTime.of(2024, 2, 4, 16, 0),
            zoneId = shanghai,
            request = request,
        )
        val decoded = ReadingSnapshotCodec.decode(ReadingSnapshotCodec.encode(snapshot))
        assertEquals(request, decoded?.request)
        assertEquals(ReadingPage.CHART, decoded?.page)
    }

    @Test
    fun `损坏或缺请求的页面状态回到空状态`() {
        assertNull(ReadingSnapshotCodec.decode(""))
        assertNull(ReadingSnapshotCodec.decode("liuyao-reading-v1|CHART||||||||"))
        val draft = HexagramDraft().withLine(0, LineValue.YOUNG_YANG)
        val wrongCount = ReadingSnapshotCodec.encode(
            ReadingSnapshot(page = ReadingPage.MANUAL, draft = draft.lines.take(5), manualAt = LocalDateTime.of(2024, 1, 1, 0, 0), zoneId = shanghai),
        )
        assertNull(ReadingSnapshotCodec.decode(wrongCount))
    }

    @Test
    fun `手动干支依据与请求干支依据都能往返保存`() {
        val manualBasis = GanzhiBasis(
            monthBranch = EarthlyBranch.WU,
            dayStem = HeavenlyStem.GUI,
            dayBranch = EarthlyBranch.HAI,
        )
        val request = ChartRequest(
            hexagram = HexagramValue.of(List(6) { LineValue.YOUNG_YANG }),
            castAt = LocalDateTime.of(2024, 2, 10, 12, 0),
            zoneId = shanghai,
            source = ChartSource.MANUAL,
            ganzhi = manualBasis,
        )
        val snapshot = ReadingSnapshot(
            page = ReadingPage.CHART,
            manualAt = LocalDateTime.of(2024, 2, 10, 12, 0),
            zoneId = shanghai,
            request = request,
            manualGanzhi = manualBasis,
        )
        val decoded = ReadingSnapshotCodec.decode(ReadingSnapshotCodec.encode(snapshot))
        assertEquals(snapshot, decoded)
        assertEquals(manualBasis, decoded?.request?.ganzhi)
        assertEquals("甲辰", GanzhiCalendar.of(request.castAt, request.zoneId).fourPillars.year.label)
    }

    @Test
    fun `旧版单行状态仍能读取并由时间恢复干支`() {
        val draft = "7,,,,,"
        val manual = listOf(
            "liuyao-reading-v1", "MANUAL", draft, "2024-02-10T12:00", shanghai.id, "", "", "", "", "",
        ).joinToString("|")
        val manualSnapshot = ReadingSnapshotCodec.decode(manual)
        assertEquals(ReadingPage.MANUAL, manualSnapshot?.page)
        assertEquals(LineValue.YOUNG_YANG, manualSnapshot?.draft?.first())
        assertNull(manualSnapshot?.manualGanzhi)

        val request = listOf(
            "liuyao-reading-v1",
            "CHART",
            "7,7,7,7,7,7",
            "",
            "",
            "7,7,7,7,7,7",
            "2024-02-10T12:00",
            shanghai.id,
            "MANUAL",
            ChartRules.VERSION,
        ).joinToString("|")
        val decoded = ReadingSnapshotCodec.decode(request)
        assertEquals("寅", decoded?.request?.ganzhi?.monthBranch?.label)
        assertEquals("甲", decoded?.request?.ganzhi?.dayStem?.label)
        assertEquals("辰", decoded?.request?.ganzhi?.dayBranch?.label)
    }
}
