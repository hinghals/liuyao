package com.liuyao.demo.chart

/** 实用型星煞，顺序与《古筮真诠》总论篇所列十三星煞一致。 */
enum class StarSpirit(val label: String) {
    NOBLEMAN("贵人"),
    LU_SHEN("禄神"),
    YANG_BLADE("羊刃"),
    WENCHANG("文昌"),
    TRAVEL_HORSE("驿马"),
    PEACH_BLOSSOM("桃花"),
    GENERAL("将星"),
    ROBBERY("劫煞"),
    CANOPY("华盖"),
    PLAN("谋星"),
    HEAVENLY_DOCTOR("天医"),
    HEAVENLY_JOY("天喜"),
    DISASTER("灾煞"),
}

data class StarSpiritValue(
    val spirit: StarSpirit,
    val branches: List<EarthlyBranch>,
) {
    val branchesLabel: String get() = branches.joinToString("") { it.label }
    val display: String get() = "${spirit.label}—$branchesLabel"
}

/**
 * 十三个实用型星煞的取法。
 *
 * 贵人、禄神、羊刃、文昌以日干为标尺；驿马、桃花、将星、劫煞、华盖、谋星、灾煞以日支三合局为标尺；
 * 天医取月支前一位；天喜按季节取支。所有输入都来自排盘取得的日月干支，不读取系统时间。
 */
object StarSpirits {
    fun of(calendar: CalendarChart): List<StarSpiritValue> =
        of(calendar.fourPillars.day.stem, calendar.fourPillars.day.branch, calendar.monthBranch)

    fun of(
        dayStem: HeavenlyStem,
        dayBranch: EarthlyBranch,
        monthBranch: EarthlyBranch,
    ): List<StarSpiritValue> {
        val group = groupOf(dayBranch)
        return listOf(
            StarSpiritValue(StarSpirit.LU_SHEN, listOf(luShen(dayStem))),
            StarSpiritValue(StarSpirit.YANG_BLADE, listOf(yangBlade(dayStem))),
            StarSpiritValue(StarSpirit.WENCHANG, listOf(wenchang(dayStem))),
            StarSpiritValue(StarSpirit.TRAVEL_HORSE, listOf(group.travelHorse)),
            StarSpiritValue(StarSpirit.CANOPY, listOf(group.canopy)),
            StarSpiritValue(StarSpirit.ROBBERY, listOf(group.robbery)),
            StarSpiritValue(StarSpirit.DISASTER, listOf(group.disaster)),
            StarSpiritValue(StarSpirit.PEACH_BLOSSOM, listOf(group.peachBlossom)),
            StarSpiritValue(StarSpirit.PLAN, listOf(group.plan)),
            StarSpiritValue(StarSpirit.GENERAL, listOf(group.general)),
            StarSpiritValue(StarSpirit.HEAVENLY_DOCTOR, listOf(heavenlyDoctor(monthBranch))),
            StarSpiritValue(StarSpirit.HEAVENLY_JOY, listOf(heavenlyJoy(monthBranch))),
            StarSpiritValue(StarSpirit.NOBLEMAN, nobleman(dayStem)),
        )
    }

    private fun nobleman(stem: HeavenlyStem): List<EarthlyBranch> = when (stem) {
        HeavenlyStem.JIA, HeavenlyStem.WU -> branchOrder(EarthlyBranch.CHOU, EarthlyBranch.WEI)
        HeavenlyStem.YI, HeavenlyStem.JI -> branchOrder(EarthlyBranch.ZI, EarthlyBranch.SHEN)
        HeavenlyStem.BING, HeavenlyStem.DING -> branchOrder(EarthlyBranch.HAI, EarthlyBranch.YOU)
        HeavenlyStem.GENG, HeavenlyStem.XIN -> branchOrder(EarthlyBranch.WU, EarthlyBranch.YIN)
        HeavenlyStem.REN, HeavenlyStem.GUI -> branchOrder(EarthlyBranch.MAO, EarthlyBranch.SI)
    }

    /** 双支按子丑寅卯…亥的圆周顺序排列；跨亥子的相邻两支保留“亥子”。 */
    internal fun branchOrder(first: EarthlyBranch, second: EarthlyBranch): List<EarthlyBranch> =
        if (setOf(first, second) == setOf(EarthlyBranch.HAI, EarthlyBranch.ZI)) {
            listOf(EarthlyBranch.HAI, EarthlyBranch.ZI)
        } else {
            listOf(first, second).sortedBy { it.ordinal }
        }

    private fun luShen(stem: HeavenlyStem): EarthlyBranch = when (stem) {
        HeavenlyStem.JIA -> EarthlyBranch.YIN
        HeavenlyStem.YI -> EarthlyBranch.MAO
        HeavenlyStem.BING, HeavenlyStem.WU -> EarthlyBranch.SI
        HeavenlyStem.DING, HeavenlyStem.JI -> EarthlyBranch.WU
        HeavenlyStem.GENG -> EarthlyBranch.SHEN
        HeavenlyStem.XIN -> EarthlyBranch.YOU
        HeavenlyStem.REN -> EarthlyBranch.HAI
        HeavenlyStem.GUI -> EarthlyBranch.ZI
    }

    private fun yangBlade(stem: HeavenlyStem): EarthlyBranch = when (stem) {
        HeavenlyStem.JIA -> EarthlyBranch.MAO
        HeavenlyStem.YI -> EarthlyBranch.YIN
        HeavenlyStem.BING, HeavenlyStem.WU -> EarthlyBranch.WU
        HeavenlyStem.DING, HeavenlyStem.JI -> EarthlyBranch.SI
        HeavenlyStem.GENG -> EarthlyBranch.YOU
        HeavenlyStem.XIN -> EarthlyBranch.SHEN
        HeavenlyStem.REN -> EarthlyBranch.ZI
        HeavenlyStem.GUI -> EarthlyBranch.HAI
    }

    private fun wenchang(stem: HeavenlyStem): EarthlyBranch = when (stem) {
        HeavenlyStem.JIA -> EarthlyBranch.SI
        HeavenlyStem.YI -> EarthlyBranch.WU
        HeavenlyStem.BING, HeavenlyStem.WU -> EarthlyBranch.SHEN
        HeavenlyStem.DING, HeavenlyStem.JI -> EarthlyBranch.YOU
        HeavenlyStem.GENG -> EarthlyBranch.HAI
        HeavenlyStem.XIN -> EarthlyBranch.ZI
        HeavenlyStem.REN -> EarthlyBranch.YIN
        HeavenlyStem.GUI -> EarthlyBranch.MAO
    }

    private fun heavenlyDoctor(monthBranch: EarthlyBranch): EarthlyBranch =
        EarthlyBranch.entries[(monthBranch.ordinal + 11) % 12]

    private fun heavenlyJoy(monthBranch: EarthlyBranch): EarthlyBranch = when (monthBranch) {
        EarthlyBranch.YIN, EarthlyBranch.MAO, EarthlyBranch.CHEN -> EarthlyBranch.XU
        EarthlyBranch.SI, EarthlyBranch.WU, EarthlyBranch.WEI -> EarthlyBranch.CHOU
        EarthlyBranch.SHEN, EarthlyBranch.YOU, EarthlyBranch.XU -> EarthlyBranch.CHEN
        EarthlyBranch.HAI, EarthlyBranch.ZI, EarthlyBranch.CHOU -> EarthlyBranch.WEI
    }

    private fun groupOf(branch: EarthlyBranch): DayGroup = when (branch) {
        EarthlyBranch.SHEN, EarthlyBranch.ZI, EarthlyBranch.CHEN -> DayGroup.SHEN_ZI_CHEN
        EarthlyBranch.SI, EarthlyBranch.YOU, EarthlyBranch.CHOU -> DayGroup.SI_YOU_CHOU
        EarthlyBranch.YIN, EarthlyBranch.WU, EarthlyBranch.XU -> DayGroup.YIN_WU_XU
        EarthlyBranch.HAI, EarthlyBranch.MAO, EarthlyBranch.WEI -> DayGroup.HAI_MAO_WEI
    }

    private enum class DayGroup(
        val travelHorse: EarthlyBranch,
        val peachBlossom: EarthlyBranch,
        val general: EarthlyBranch,
        val robbery: EarthlyBranch,
        val canopy: EarthlyBranch,
        val plan: EarthlyBranch,
        val disaster: EarthlyBranch,
    ) {
        SHEN_ZI_CHEN(
            travelHorse = EarthlyBranch.YIN,
            peachBlossom = EarthlyBranch.YOU,
            general = EarthlyBranch.ZI,
            robbery = EarthlyBranch.SI,
            canopy = EarthlyBranch.CHEN,
            plan = EarthlyBranch.XU,
            disaster = EarthlyBranch.WU,
        ),
        SI_YOU_CHOU(
            travelHorse = EarthlyBranch.HAI,
            peachBlossom = EarthlyBranch.WU,
            general = EarthlyBranch.YOU,
            robbery = EarthlyBranch.YIN,
            canopy = EarthlyBranch.CHOU,
            plan = EarthlyBranch.WEI,
            disaster = EarthlyBranch.MAO,
        ),
        YIN_WU_XU(
            travelHorse = EarthlyBranch.SHEN,
            peachBlossom = EarthlyBranch.MAO,
            general = EarthlyBranch.WU,
            robbery = EarthlyBranch.HAI,
            canopy = EarthlyBranch.XU,
            plan = EarthlyBranch.CHEN,
            disaster = EarthlyBranch.ZI,
        ),
        HAI_MAO_WEI(
            travelHorse = EarthlyBranch.SI,
            peachBlossom = EarthlyBranch.ZI,
            general = EarthlyBranch.MAO,
            robbery = EarthlyBranch.SHEN,
            canopy = EarthlyBranch.WEI,
            plan = EarthlyBranch.CHOU,
            disaster = EarthlyBranch.YOU,
        ),
    }
}
