package com.liuyao.demo.chart

/** 一爻的纳甲干支。 */
data class NaJia(val stem: HeavenlyStem, val branch: EarthlyBranch) {
    val label: String get() = "${stem.label}${branch.label}"
}

/**
 * 京房纳甲：三爻卦的内卦、外卦分别纳哪些干支。
 *
 * 每条记录都是初爻 → 三爻或四爻 → 上爻的顺序。
 */
object NaJiaTable {
    private data class Pairing(val inner: List<NaJia>, val outer: List<NaJia>)

    private fun pair(vararg values: NaJia): List<NaJia> = values.toList()

    private val byTrigram: Map<Trigram, Pairing> = mapOf(
        Trigram.QIAN to Pairing(
            inner = pair(
                NaJia(HeavenlyStem.JIA, EarthlyBranch.ZI),
                NaJia(HeavenlyStem.JIA, EarthlyBranch.YIN),
                NaJia(HeavenlyStem.JIA, EarthlyBranch.CHEN),
            ),
            outer = pair(
                NaJia(HeavenlyStem.REN, EarthlyBranch.WU),
                NaJia(HeavenlyStem.REN, EarthlyBranch.SHEN),
                NaJia(HeavenlyStem.REN, EarthlyBranch.XU),
            ),
        ),
        Trigram.KUN to Pairing(
            inner = pair(
                NaJia(HeavenlyStem.YI, EarthlyBranch.WEI),
                NaJia(HeavenlyStem.YI, EarthlyBranch.SI),
                NaJia(HeavenlyStem.YI, EarthlyBranch.MAO),
            ),
            outer = pair(
                NaJia(HeavenlyStem.GUI, EarthlyBranch.CHOU),
                NaJia(HeavenlyStem.GUI, EarthlyBranch.HAI),
                NaJia(HeavenlyStem.GUI, EarthlyBranch.YOU),
            ),
        ),
        Trigram.ZHEN to Pairing(
            inner = pair(
                NaJia(HeavenlyStem.GENG, EarthlyBranch.ZI),
                NaJia(HeavenlyStem.GENG, EarthlyBranch.YIN),
                NaJia(HeavenlyStem.GENG, EarthlyBranch.CHEN),
            ),
            outer = pair(
                NaJia(HeavenlyStem.GENG, EarthlyBranch.WU),
                NaJia(HeavenlyStem.GENG, EarthlyBranch.SHEN),
                NaJia(HeavenlyStem.GENG, EarthlyBranch.XU),
            ),
        ),
        Trigram.XUN to Pairing(
            inner = pair(
                NaJia(HeavenlyStem.XIN, EarthlyBranch.CHOU),
                NaJia(HeavenlyStem.XIN, EarthlyBranch.HAI),
                NaJia(HeavenlyStem.XIN, EarthlyBranch.YOU),
            ),
            outer = pair(
                NaJia(HeavenlyStem.XIN, EarthlyBranch.WEI),
                NaJia(HeavenlyStem.XIN, EarthlyBranch.SI),
                NaJia(HeavenlyStem.XIN, EarthlyBranch.MAO),
            ),
        ),
        Trigram.KAN to Pairing(
            inner = pair(
                NaJia(HeavenlyStem.WU, EarthlyBranch.YIN),
                NaJia(HeavenlyStem.WU, EarthlyBranch.CHEN),
                NaJia(HeavenlyStem.WU, EarthlyBranch.WU),
            ),
            outer = pair(
                NaJia(HeavenlyStem.WU, EarthlyBranch.SHEN),
                NaJia(HeavenlyStem.WU, EarthlyBranch.XU),
                NaJia(HeavenlyStem.WU, EarthlyBranch.ZI),
            ),
        ),
        Trigram.LI to Pairing(
            inner = pair(
                NaJia(HeavenlyStem.JI, EarthlyBranch.MAO),
                NaJia(HeavenlyStem.JI, EarthlyBranch.CHOU),
                NaJia(HeavenlyStem.JI, EarthlyBranch.HAI),
            ),
            outer = pair(
                NaJia(HeavenlyStem.JI, EarthlyBranch.YOU),
                NaJia(HeavenlyStem.JI, EarthlyBranch.WEI),
                NaJia(HeavenlyStem.JI, EarthlyBranch.SI),
            ),
        ),
        Trigram.GEN to Pairing(
            inner = pair(
                NaJia(HeavenlyStem.BING, EarthlyBranch.CHEN),
                NaJia(HeavenlyStem.BING, EarthlyBranch.WU),
                NaJia(HeavenlyStem.BING, EarthlyBranch.SHEN),
            ),
            outer = pair(
                NaJia(HeavenlyStem.BING, EarthlyBranch.XU),
                NaJia(HeavenlyStem.BING, EarthlyBranch.ZI),
                NaJia(HeavenlyStem.BING, EarthlyBranch.YIN),
            ),
        ),
        Trigram.DUI to Pairing(
            inner = pair(
                NaJia(HeavenlyStem.DING, EarthlyBranch.SI),
                NaJia(HeavenlyStem.DING, EarthlyBranch.MAO),
                NaJia(HeavenlyStem.DING, EarthlyBranch.CHOU),
            ),
            outer = pair(
                NaJia(HeavenlyStem.DING, EarthlyBranch.HAI),
                NaJia(HeavenlyStem.DING, EarthlyBranch.YOU),
                NaJia(HeavenlyStem.DING, EarthlyBranch.WEI),
            ),
        ),
    )

    /** 按初爻 → 上爻，返回该卦六爻的纳甲干支。 */
    fun forHexagram(info: HexagramInfo): List<NaJia> = forHexagram(info.lower, info.upper)

    fun forHexagram(lower: Trigram, upper: Trigram): List<NaJia> =
        byTrigram.getValue(lower).inner + byTrigram.getValue(upper).outer
}
