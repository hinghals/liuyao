package com.liuyao.demo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.liuyao.demo.ui.theme.LiuYaoColors

/** 首页底部等距布局里的文字按钮；水平内边距与“已录”状态相同，保证视觉间隔一致。 */
@Composable
internal fun CaptureFooterAction(
    text: String,
    enabled: Boolean,
    color: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (enabled) color else color.copy(alpha = 0.38f),
            maxLines = 1,
        )
    }
}

/** “已录 n / 6”与两个文字动作使用同样的内边距，在 SpaceEvenly 下呈等间隔。 */
@Composable
internal fun CaptureRecordedCount(recorded: Int) {
    Box(
        Modifier.heightIn(min = 44.dp).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "已录 $recorded / 6",
            style = MaterialTheme.typography.labelSmall,
            color = LiuYaoColors.Muted,
            maxLines = 1,
        )
    }
}
