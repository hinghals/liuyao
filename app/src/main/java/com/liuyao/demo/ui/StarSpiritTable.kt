package com.liuyao.demo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.liuyao.demo.chart.StarSpiritValue

/** 星煞表属于阴·隐层，内部再分：星名 GoldLight Medium（扬），破折号 Muted Normal 与地支 Moon Normal（扬中之藏/亮）。 */
@Composable
internal fun StarSpiritTable(spirits: List<StarSpiritValue>) {
    Column(Modifier.fillMaxWidth()) {
        spirits.chunked(4).forEach { rowItems ->
            Row(
                Modifier.fillMaxWidth().height(ChartDuality.Yin.RowHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ChartDuality.Space.StarColumn),
            ) {
                val cellModifier = if (rowItems.size == 1) Modifier else Modifier.weight(1f)
                rowItems.forEach { item ->
                    Row(
                        cellModifier,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            item.spirit.label,
                            color = ChartDuality.Yin.Bright.GoldInk,
                            fontSize = ChartDuality.Yin.TextSize,
                            lineHeight = ChartDuality.Yin.LineHeight,
                            fontWeight = ChartDuality.Yin.Bright.Weight,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            "—",
                            color = ChartDuality.Yin.Quiet.QuietInk,
                            fontSize = ChartDuality.Yin.TextSize,
                            lineHeight = ChartDuality.Yin.LineHeight,
                            fontWeight = ChartDuality.Yin.Quiet.Weight,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            item.branchesLabel,
                            color = ChartDuality.Yin.Bright.MoonInk,
                            fontSize = ChartDuality.Yin.TextSize,
                            lineHeight = ChartDuality.Yin.LineHeight,
                            fontWeight = ChartDuality.Yin.Quiet.Weight,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (rowItems.size > 1) repeat(4 - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
