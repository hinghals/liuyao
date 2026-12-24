package com.liuyao.demo.ui

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liuyao.demo.ui.theme.LiuYaoColors
import com.liuyao.demo.ui.theme.LiuYaoSerif

/**
 * 排盘页的递归二分模型（不是把页面压成两档黑白）。
 *
 * 排盘信息
 * ├─ 显（阳｜读卦主干）  大行37dp
 * │  ├─ 文书：Noto Serif SC SemiBold 20sp/26sp；本卦名、变卦名、月日
 * │  ├─ 本（静）：Noto Sans SC Medium 18sp/23sp Moon；静六亲
 * │  └─ 变（动）：GoldLight/JadeSoft/Cinnabar；动六亲、金形爻画、变卦、动之机
 * └─ 隐（阴｜参照与语境）16sp/21sp · 小行22dp
 *    ├─ 扬（隐而显）：Medium + GoldLight/Moon/GoldLabel；日期、四柱、卦题、备注、星煞名与地支
 *    └─ 藏（隐而隐）：Normal + Mist/Muted；六神、伏藏、性质、卦辞次行、旬空、破折号与标签
 *
 * 每一支内部再按需要二分：隐层先分「扬/藏」，再在扬里分金/月，在藏里分雾/墨；
 * 显层先分「本/变」，变里再分「动因/变果」。分层可继续细分，根上始终只有显与隐。
 */
internal object ChartDuality {
    /** 阳·显：读卦的主干。 */
    object Yang {
        val TextSize = 18.sp
        val LineHeight = 23.sp
        val Weight = FontWeight.Medium
        val RowHeight = 37.dp

        /** 阳·文书：卦名与日月用项目内置宋体（SemiBold），比数据层多一层书卷气。 */
        val DisplayFamily = LiuYaoSerif
        val DisplaySize = 20.sp
        val DisplayLineHeight = 26.sp
        val DisplayWeight = FontWeight.SemiBold

        /** 本·静：本卦名、静六亲、月日。 */
        val FocusInk = LiuYaoColors.Moon

        /** 动/金形：本卦动爻的六亲、金性爻画。 */
        val WarmInk = LiuYaoColors.GoldLight

        /** 变果：变卦名、变六亲、变爻、动爻箭头。 */
        val ChangeInk = LiuYaoColors.JadeSoft

        /** 动机：动爻的圆与叉；整页唯一的朱砂。 */
        val MotionInk = LiuYaoColors.Cinnabar

        /** 附于显层行内的最小印记（世/应）。 */
        val BadgeSize = 14.sp
        val BadgeLineHeight = 17.sp
    }

    /** 阴·隐：参照与语境；这一层内部还要再二分，不能压成一片。 */
    object Yin {
        val TextSize = 16.sp
        val LineHeight = 21.sp
        val RowHeight = 22.dp

        /** 隐中之扬：小字里的重点。字号仍服从阴层，只以 Medium 与暖墨提出名字。 */
        object Bright {
            val Weight = FontWeight.Medium
            val GoldInk = LiuYaoColors.GoldLight
            val MoonInk = LiuYaoColors.Moon
            val LabelInk = LiuYaoColors.Gold.copy(alpha = 0.88f)
        }

        /** 隐中之藏：靠近底色的正文、注脚、破折号与空值。 */
        object Quiet {
            val Weight = FontWeight.Normal
            val Ink = LiuYaoColors.Mist
            val QuietInk = LiuYaoColors.Muted
        }

        /** 未另行点亮的阴层正文默认归入“藏”。 */
        val Ink get() = Quiet.Ink
        val QuietInk get() = Quiet.QuietInk
        val Weight get() = Quiet.Weight
    }

    /** 空也分两级：段呼吸与行内呼吸；每一级再有主/从两档。 */
    object Space {
        /** 显段到隐段的呼吸：8dp。 */
        val Section = 8.dp

        /** 隐段之后与显段之间的内部呼吸：6dp。 */
        val Inner = 6.dp

        /** 隐层星列之间：4dp。 */
        val StarColumn = 4.dp

        /** 月与日两个主字之间：24dp。 */
        val MonthDay = 24.dp

        /** 日与旬空旁附小字之间：10dp。 */
        val DayVoid = 10.dp

        /** 双列卦辞的最小安全间隔：6dp。 */
        val TitleGap = 6.dp

        /** 卦辞距卡边的安全内边距：3dp。 */
        val TitleInset = 3.dp

        /** 无序的备注区：无框、自动换行；以四行六神文本为纵向视窗，超出后上下拖动查看。 */
        val NoteMaxHeight = 84.dp
    }
}
