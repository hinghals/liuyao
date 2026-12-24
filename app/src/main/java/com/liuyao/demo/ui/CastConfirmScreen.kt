package com.liuyao.demo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.liuyao.demo.chart.ChartRequest
import com.liuyao.demo.chart.EarthlyBranch
import com.liuyao.demo.chart.HeavenlyStem
import com.liuyao.demo.ui.theme.LiuYaoColors
import java.time.LocalDateTime

@Composable
fun CastConfirmScreen(
    request: ChartRequest,
    error: String?,
    onBack: () -> Unit,
    onPickTime: (LocalDateTime) -> Unit,
    onUseCurrentTime: () -> Unit,
    onMonthBranch: (EarthlyBranch) -> Unit,
    onDayStem: (HeavenlyStem) -> Unit,
    onDayBranch: (EarthlyBranch) -> Unit,
    onSubmit: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        AmbientBackground()
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            ReadingTopBar(
                title = "排盘",
                subtitle = "摇卦卦爻只读 · 先确认起卦时间",
                onBack = onBack,
            )
            Spacer(Modifier.height(16.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Column {
                    Text("摇卦已成", style = MaterialTheme.typography.titleLarge, color = LiuYaoColors.GoldLight)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "卦爻是摇卦的原始结果，只用于排盘，不能在这里修改。",
                        style = MaterialTheme.typography.bodySmall,
                        color = LiuYaoColors.Mist,
                    )
                    Spacer(Modifier.height(14.dp))
                    for (position in 5 downTo 0) {
                        val value = request.hexagram.lines[position]
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                yaoPositionLabel(position),
                                style = MaterialTheme.typography.labelSmall,
                                color = LiuYaoColors.Gold,
                                modifier = Modifier.width(36.dp),
                            )
                            YaoBar(
                                isYang = value.isYang,
                                color = if (value.isMoving) LiuYaoColors.Cinnabar else LiuYaoColors.GoldLight,
                                moving = value.isMoving,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "${value.label} · ${if (value.isMoving) "动" else "静"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LiuYaoColors.Moon,
                                modifier = Modifier.weight(1f),
                            )
                            Text("只读", style = MaterialTheme.typography.labelSmall, color = LiuYaoColors.Muted)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                ReadingTimeField(
                    value = request.castAt,
                    zoneId = request.zoneId,
                    onPicked = onPickTime,
                    onUseCurrent = onUseCurrentTime,
                )
            }
            Spacer(Modifier.height(6.dp))
            GanzhiAdjustRow(
                basis = request.ganzhi,
                onMonthBranch = onMonthBranch,
                onDayStem = onDayStem,
                onDayBranch = onDayBranch,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "默认取第六爻记录时间；可在首次排盘前调整。点击开始后，这个时间随请求冻结。",
                style = MaterialTheme.typography.labelSmall,
                color = LiuYaoColors.Muted,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            if (error != null) {
                Spacer(Modifier.height(12.dp))
                ErrorBanner(error)
            }
            Spacer(Modifier.height(18.dp))
            SealButton(text = "开始排盘", enabled = true, onClick = onSubmit, height = 56)
            Spacer(Modifier.height(12.dp))
            ReadingFooter()
            Spacer(Modifier.height(24.dp))
        }
    }
}
