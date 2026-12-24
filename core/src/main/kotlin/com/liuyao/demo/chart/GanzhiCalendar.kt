package com.liuyao.demo.chart

import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 六爻排盘用的干支历。
 *
 * 口径：年以立春换年；月以十二「节」换月；日以子初（本地 23:00）换日。
 * 月柱、时柱分别按五虎遁、五鼠遁起。节气时刻先固化为 UTC 秒，再按请求时区比较。
 */
object GanzhiCalendar {
    private const val JIA_ZI_DAY_EPOCH = 10963L // 2000-01-07 为甲子日

    fun of(local: LocalDateTime, zone: ZoneId): CalendarChart {
        require(local.year in ChartRules.YEAR_MIN..ChartRules.YEAR_MAX) {
            "排盘时间支持 ${ChartRules.YEAR_MIN}–${ChartRules.YEAR_MAX} 年"
        }
        val validOffsets = zone.rules.getValidOffsets(local)
        require(validOffsets.isNotEmpty()) { "该本地时间不存在（夏令时跳变），请另选时间" }
        // 夏令时回拨出现重复本地时间时，采用较早的那个绝对瞬间。
        val instant = local.toInstant(validOffsets.maxBy { it.totalSeconds })
        val solarYear = solarYear(instant.epochSecond, local.year)
        val yearPillar = pillarOf(Math.floorMod(solarYear - 4, 60))

        val monthTerm = latestJie(instant.epochSecond, local.year)
        val monthBranchIndex = (monthTerm.indexInYear + 1) % 12
        val monthBranch = EarthlyBranch.entries[monthBranchIndex]
        val monthOffsetFromYin = Math.floorMod(monthBranchIndex - EarthlyBranch.YIN.ordinal, 12)
        val monthStemIndex = ((yearPillar.stem.ordinal % 5) * 2 + 2 + monthOffsetFromYin) % 10
        val monthPillar = Pillar(HeavenlyStem.entries[monthStemIndex], monthBranch)

        val effectiveDate = if (local.hour == 23) local.toLocalDate().plusDays(1) else local.toLocalDate()
        val dayOrdinal = Math.floorMod(effectiveDate.toEpochDay() - JIA_ZI_DAY_EPOCH, 60L).toInt()
        val dayPillar = pillarOf(dayOrdinal)

        val hourBranchIndex = ((local.hour + 1) / 2) % 12
        val hourBranch = EarthlyBranch.entries[hourBranchIndex]
        val hourStemIndex = ((dayPillar.stem.ordinal % 5) * 2 + hourBranchIndex) % 10
        val hourPillar = Pillar(HeavenlyStem.entries[hourStemIndex], hourBranch)

        val voidBranches = voidBranches(dayOrdinal)
        return CalendarChart(
            fourPillars = FourPillars(yearPillar, monthPillar, dayPillar, hourPillar),
            monthBranch = monthBranch,
            dayBranch = dayPillar.branch,
            voidBranches = voidBranches,
        )
    }

    /** 从时间换算初始的三项干支依据。调整时间时调用。 */
    fun basisOf(local: LocalDateTime, zone: ZoneId): GanzhiBasis = of(local, zone).toBasis()

    fun CalendarChart.toBasis(): GanzhiBasis =
        GanzhiBasis(monthBranch = monthBranch, dayStem = fourPillars.day.stem, dayBranch = dayBranch)

    /**
     * 用三项干支依据重算月柱、日柱、时干与旬空；年柱仍取自起卦时间。
     *
     * 日干、日支由用户独立选择，因此可能不成正式六十甲子。此时旬空无定义，返回空表，
     * 其余盘面照常计算。时间不参与这里的月支、日干、日支取用。
     */
    fun applyBasis(calendar: CalendarChart, basis: GanzhiBasis): CalendarChart {
        val yearPillar = calendar.fourPillars.year
        val monthOffset = Math.floorMod(basis.monthBranch.ordinal - EarthlyBranch.YIN.ordinal, 12)
        val monthStemIndex = ((yearPillar.stem.ordinal % 5) * 2 + 2 + monthOffset) % 10
        val monthPillar = Pillar(HeavenlyStem.entries[monthStemIndex], basis.monthBranch)

        val dayPillar = Pillar(basis.dayStem, basis.dayBranch)
        val hourBranch = calendar.fourPillars.hour.branch
        val hourStemIndex = ((basis.dayStem.ordinal % 5) * 2 + hourBranch.ordinal) % 10
        val hourPillar = Pillar(HeavenlyStem.entries[hourStemIndex], hourBranch)
        return CalendarChart(
            fourPillars = FourPillars(
                year = yearPillar,
                month = monthPillar,
                day = dayPillar,
                hour = hourPillar,
            ),
            monthBranch = basis.monthBranch,
            dayBranch = basis.dayBranch,
            voidBranches = voidBranchesFor(basis.dayStem, basis.dayBranch),
        )
    }

    /** 日干、日支组成六十甲子时返回旬空；阴阳不配则返回空表。 */
    fun voidBranchesFor(dayStem: HeavenlyStem, dayBranch: EarthlyBranch): List<EarthlyBranch> {
        val ordinal = (0 until 60).firstOrNull {
            it % 10 == dayStem.ordinal && it % 12 == dayBranch.ordinal
        } ?: return emptyList()
        return voidBranches(ordinal)
    }

    internal fun pillarOf(index: Int): Pillar {
        val normalized = Math.floorMod(index, 60)
        return Pillar(
            stem = HeavenlyStem.entries[normalized % 10],
            branch = EarthlyBranch.entries[normalized % 12],
        )
    }

    internal fun voidBranches(dayOrdinal: Int): List<EarthlyBranch> {
        val xunStartBranch = ((Math.floorMod(dayOrdinal, 60) / 10) * 10) % 12
        return listOf(
            EarthlyBranch.entries[(xunStartBranch + 10) % 12],
            EarthlyBranch.entries[(xunStartBranch + 11) % 12],
        )
    }

    private fun solarYear(epochSeconds: Long, localYear: Int): Int {
        val liChun = termSeconds(localYear, 1)
        return if (epochSeconds < liChun) localYear - 1 else localYear
    }

    private data class FoundTerm(val tableYear: Int, val indexInYear: Int, val epochSeconds: Long)

    private fun latestJie(epochSeconds: Long, localYear: Int): FoundTerm {
        var latest: FoundTerm? = null
        for (year in localYear - 1..localYear) {
            for (index in 0 until SolarTermTable.TERMS_PER_YEAR) {
                val value = termSeconds(year, index)
                if (value <= epochSeconds) {
                    val current = latest
                    if (current == null || value >= current.epochSeconds) {
                        latest = FoundTerm(year, index, value)
                    }
                }
            }
        }
        return latest ?: error("找不到 $localYear 年之前的节令")
    }

    private fun termSeconds(year: Int, indexInYear: Int): Long {
        require(year in SolarTermTable.FIRST_YEAR..ChartRules.YEAR_MAX) {
            "节气表不含 $year 年"
        }
        val offset = (year - SolarTermTable.FIRST_YEAR) * SolarTermTable.TERMS_PER_YEAR + indexInYear
        return SolarTermTable.EPOCH_SECONDS[offset]
    }
}
