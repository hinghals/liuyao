package com.liuyao.demo.chart

import com.liuyao.demo.divination.ChartSource
import com.liuyao.demo.divination.HexagramValue
import com.liuyao.demo.divination.LineValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ChartEngineTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val sampleTime = LocalDateTime.of(2024, 2, 10, 12, 0)

    private fun request(values: List<LineValue>, source: ChartSource = ChartSource.MANUAL): ChartRequest =
        ChartRequest(
            hexagram = HexagramValue.of(values),
            castAt = sampleTime,
            zoneId = shanghai,
            source = source,
        )

    @Test
    fun `乾为天六爻静排盘完整`() {
        val chart = ChartEngine.chart(request(List(6) { LineValue.YOUNG_YANG }, ChartSource.CAST))
        assertEquals("乾为天", chart.original.name)
        assertNull(chart.changed)
        assertFalse(chart.hasMoving)
        assertEquals("甲辰", chart.calendar.fourPillars.year.label)
        assertEquals("丙寅", chart.calendar.fourPillars.month.label)
        assertEquals("甲辰", chart.calendar.fourPillars.day.label)
        assertEquals("庚午", chart.calendar.fourPillars.hour.label)
        assertEquals("寅卯", chart.calendar.voidBranches.joinToString("") { it.label })
        assertEquals(EarthlyBranch.YIN, chart.calendar.monthBranch)
        assertEquals(EarthlyBranch.CHEN, chart.calendar.dayBranch)
        assertEquals(Trigram.QIAN, chart.original.palace)
        assertEquals(listOf("子孙", "妻财", "父母", "官鬼", "兄弟", "父母"), chart.lines.map { it.relative.label })
        assertEquals(listOf("甲子", "甲寅", "甲辰", "壬午", "壬申", "壬戌"), chart.lines.map { it.naJia.label })
        assertEquals(listOf("水", "木", "土", "火", "金", "土"), chart.lines.map { it.element.label })
        assertEquals(listOf("青龙", "朱雀", "勾陈", "螣蛇", "白虎", "玄武"), chart.lines.map { it.spirit.label })
        assertTrue(chart.lines[5].isShi)
        assertTrue(chart.lines[2].isYing)
        assertTrue(chart.lines.all { it.hidden.size == 1 && it.changed == null })
        assertEquals(
            listOf("孙子", "财寅", "父辰", "官午", "兄申", "父戌"),
            chart.lines.map { line ->
                line.hidden.single().let { it.relative.shortLabel + it.naJia.branch.label }
            },
        )
        assertEquals(ChartSource.CAST, chart.source)
    }

    @Test
    fun `天风姤缺妻财时从乾宫首卦二爻取伏神`() {
        val chart = ChartEngine.chart(
            request(
                listOf(
                    LineValue.YOUNG_YIN, LineValue.YOUNG_YANG, LineValue.YOUNG_YANG,
                    LineValue.YOUNG_YANG, LineValue.YOUNG_YANG, LineValue.YOUNG_YANG,
                ),
            ),
        )
        assertEquals("天风姤", chart.original.name)
        assertEquals("乾宫", chart.original.palaceLabel)
        assertEquals(1, chart.original.shi)
        assertEquals(4, chart.original.ying)
        assertTrue(chart.lines[0].isShi)
        assertTrue(chart.lines[3].isYing)
        assertEquals(
            listOf("辛丑", "辛亥", "辛酉", "壬午", "壬申", "壬戌"),
            chart.lines.map { it.naJia.label },
        )
        assertEquals(
            listOf("父母", "子孙", "兄弟", "官鬼", "兄弟", "父母"),
            chart.lines.map { it.relative.label },
        )
        assertTrue(chart.lines.all { it.hidden.size == 1 })
        assertEquals(
            listOf("孙子", "财寅", "父辰", "官午", "兄申", "父戌"),
            chart.lines.map { line ->
                line.hidden.single().let { it.relative.shortLabel + it.naJia.branch.label }
            },
        )
        val hidden = chart.lines[1].hidden.single()
        assertEquals(SixRelative.WEALTH, hidden.relative)
        assertEquals("甲寅", hidden.naJia.label)
        assertEquals(Element.WOOD, hidden.element)
        assertTrue(chart.lines.all { it.changed == null })
    }

    @Test
    fun `乾为天六爻皆动变坤为地且变爻六亲仍以本宫为我`() {
        val chart = ChartEngine.chart(request(List(6) { LineValue.OLD_YANG }))
        assertEquals("乾为天", chart.original.name)
        assertEquals("坤为地", chart.changed?.name)
        assertTrue(chart.hasMoving)
        assertEquals(6, chart.lines.count { it.changed != null })
        assertEquals(
            listOf("乙未", "乙巳", "乙卯", "癸丑", "癸亥", "癸酉"),
            chart.lines.map { it.changed?.naJia?.label },
        )
        assertEquals(
            listOf("父母", "官鬼", "妻财", "父母", "子孙", "兄弟"),
            chart.lines.map { it.changed?.relative?.label },
        )
        assertEquals(
            listOf("土", "火", "木", "土", "水", "金"),
            chart.lines.map { it.changed?.element?.label },
        )
    }

    @Test
    fun `有动爻时变卦六爻全部给出但只有动爻带圈叉`() {
        val values = listOf(
            LineValue.YOUNG_YANG, LineValue.YOUNG_YANG, LineValue.YOUNG_YANG,
            LineValue.OLD_YANG, LineValue.YOUNG_YANG, LineValue.YOUNG_YANG,
        )
        val chart = ChartEngine.chart(request(values))
        assertEquals("乾为天", chart.original.name)
        assertEquals("风天小畜", chart.changed?.name)
        assertEquals(6, chart.lines.count { it.changed != null })
        assertEquals(listOf(3), chart.lines.filter { it.value.isMoving }.map { it.position })
        assertEquals(
            listOf("甲子", "甲寅", "甲辰", "辛未", "辛巳", "辛卯"),
            chart.lines.map { it.changed?.naJia?.label },
        )
        assertNotNull(chart.changed)
    }

    @Test
    fun `四千零九十六种六爻输入全部确定性排盘`() {
        val bases = HashSet<String>()
        val changes = HashSet<String>()
        for (code in 0 until 4096) {
            var cursor = code
            val values = List(6) {
                val value = LineValue.entries[cursor % 4]
                cursor /= 4
                value
            }
            val req = request(values)
            val first = ChartEngine.chart(req)
            val second = ChartEngine.chart(req)
            assertEquals(first, second)
            assertEquals(6, first.lines.size)
            assertEquals(ChartRules.VERSION, first.request.rulesVersion)
            assertEquals(req.source, first.source)
            val hasChangedHexagram = values.any { it.isMoving }
            assertEquals(hasChangedHexagram, first.changed != null)
            assertEquals(6, first.lines.count { it.hidden.size == 1 })
            bases += first.original.name
            first.changed?.let { changes += it.name }
            first.lines.forEachIndexed { index, line ->
                assertEquals(index, line.position)
                assertEquals(values[index], line.value)
                assertEquals(hasChangedHexagram, line.changed != null)
            }
            assertEquals(1, first.lines.count { it.isShi })
            assertEquals(1, first.lines.count { it.isYing })
            assertTrue(first.lines.none { it.isShi && it.isYing })
        }
        assertEquals(64, bases.size)
        assertEquals(64, changes.size)
    }

    @Test
    fun `水雷屯二爻老阴动的完整教学盘`() {
        val request = ChartRequest(
            hexagram = HexagramValue.of(
                listOf(
                    LineValue.YOUNG_YANG, LineValue.OLD_YIN, LineValue.YOUNG_YIN,
                    LineValue.YOUNG_YIN, LineValue.YOUNG_YANG, LineValue.YOUNG_YIN,
                ),
            ),
            castAt = LocalDateTime.of(2026, 11, 7, 17, 51),
            zoneId = ZoneId.of("Asia/Taipei"),
            source = ChartSource.MANUAL,
        )
        val chart = ChartEngine.chart(request)
        assertEquals("丙午", chart.calendar.fourPillars.year.label)
        assertEquals("戊戌", chart.calendar.fourPillars.month.label)
        assertEquals("乙酉", chart.calendar.fourPillars.day.label)
        assertEquals("乙酉", chart.calendar.fourPillars.hour.label)
        assertEquals("午未", chart.calendar.voidBranches.joinToString("") { it.label })
        assertEquals("水雷屯", chart.original.name)
        assertEquals("坎宫", chart.original.palaceLabel)
        assertEquals(2, chart.original.shi)
        assertEquals(5, chart.original.ying)
        assertEquals("水泽节", chart.changed?.name)
        assertEquals(
            listOf("庚子", "庚寅", "庚辰", "戊申", "戊戌", "戊子"),
            chart.lines.map { it.naJia.label },
        )
        assertEquals(
            listOf("兄弟", "子孙", "官鬼", "父母", "官鬼", "兄弟"),
            chart.lines.map { it.relative.label },
        )
        assertEquals(
            listOf("青龙", "朱雀", "勾陈", "螣蛇", "白虎", "玄武"),
            chart.lines.map { it.spirit.label },
        )
        assertEquals(6, chart.lines.count { it.changed != null })
        assertEquals(listOf(1), chart.lines.filter { it.value.isMoving }.map { it.position })
        assertEquals("丁卯", chart.lines[1].changed?.naJia?.label)
        assertEquals(SixRelative.CHILD, chart.lines[1].changed?.relative)
        assertTrue(chart.lines[1].isShi)
        assertTrue(chart.lines[4].isYing)
        val hidden = chart.lines[2].hidden.single()
        assertEquals(SixRelative.WEALTH, hidden.relative)
        assertEquals("戊午", hidden.naJia.label)
        assertEquals(
            listOf("孙寅", "官辰", "财午", "父申", "官戌", "兄子"),
            chart.lines.map { line ->
                line.hidden.single().let { it.relative.shortLabel + it.naJia.branch.label }
            },
        )
    }

    @Test
    fun `手动干支依据只影响对应盘面字段且时间保持不变`() {
        val basis = GanzhiBasis(
            monthBranch = EarthlyBranch.WU,
            dayStem = HeavenlyStem.GUI,
            dayBranch = EarthlyBranch.HAI,
        )
        val request = ChartRequest(
            hexagram = HexagramValue.of(List(6) { LineValue.YOUNG_YANG }),
            castAt = sampleTime,
            zoneId = shanghai,
            source = ChartSource.MANUAL,
            ganzhi = basis,
        )
        val chart = ChartEngine.chart(request)
        assertEquals(sampleTime, chart.request.castAt)
        assertEquals(basis, chart.request.ganzhi)
        assertEquals("甲辰", chart.calendar.fourPillars.year.label)
        assertEquals("庚午", chart.calendar.fourPillars.month.label)
        assertEquals("癸亥", chart.calendar.fourPillars.day.label)
        assertEquals("戊午", chart.calendar.fourPillars.hour.label)
        assertEquals(EarthlyBranch.WU, chart.calendar.monthBranch)
        assertEquals(EarthlyBranch.HAI, chart.calendar.dayBranch)
        assertEquals("子丑", chart.calendar.voidBranches.joinToString("") { it.label })
        assertEquals(
            listOf("玄武", "青龙", "朱雀", "勾陈", "螣蛇", "白虎"),
            chart.lines.map { it.spirit.label },
        )
    }

    @Test
    fun `手动选择不配对的日干日支仍可排盘且旬空留空`() {
        val request = ChartRequest(
            hexagram = HexagramValue.of(List(6) { LineValue.YOUNG_YANG }),
            castAt = sampleTime,
            zoneId = shanghai,
            source = ChartSource.MANUAL,
            ganzhi = GanzhiBasis(
                monthBranch = EarthlyBranch.YIN,
                dayStem = HeavenlyStem.JIA,
                dayBranch = EarthlyBranch.CHOU,
            ),
        )
        val chart = ChartEngine.chart(request)
        assertEquals("甲丑", chart.calendar.fourPillars.day.label)
        assertTrue(chart.calendar.voidBranches.isEmpty())
        assertEquals("青龙", chart.lines.first().spirit.label)
        assertEquals("乾为天", chart.original.name)
    }
}
