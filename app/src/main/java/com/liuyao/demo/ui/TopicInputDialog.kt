package com.liuyao.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liuyao.demo.ui.theme.LiuYaoColors
import kotlinx.coroutines.delay

/** 首页的“所问”入口：未填写时是引导语，填写后显示所问之事；点击可打开输入框。 */
@Composable
internal fun TopicPrompt(
    topic: String,
    onClick: () -> Unit,
    placeholder: String = "凝神，输入所问之事",
    placeholderStyle: TextStyle = MaterialTheme.typography.titleLarge,
    placeholderColor: Color = LiuYaoColors.JadeSoft,
    filledStyle: TextStyle = MaterialTheme.typography.titleMedium,
    filledColor: Color = LiuYaoColors.Moon,
    widthFraction: Float = 1f,
) {
    val hasTopic = topic.isNotBlank()
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .fillMaxWidth(widthFraction)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(LiuYaoColors.GlassTop.copy(alpha = 0.62f), LiuYaoColors.GlassBottom.copy(alpha = 0.78f))))
            .border(0.8.dp, LiuYaoColors.Jade.copy(alpha = 0.24f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (hasTopic) "所问：$topic" else placeholder,
            style = if (hasTopic) filledStyle else placeholderStyle,
            color = if (hasTopic) filledColor else placeholderColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 手动指定页顶部的常驻所问输入框：多行自动换行、框内可滚，与首页共用同一份 topic。 */
@Composable
internal fun InlineTopicField(
    topic: String,
    onTopicChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .fillMaxWidth()
            .height(120.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(LiuYaoColors.GlassTop, LiuYaoColors.GlassBottom)))
            .border(if (focused) 1.dp else 0.8.dp, if (focused) LiuYaoColors.Jade.copy(alpha = 0.65f) else LiuYaoColors.GlassBorder, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.TopStart,
    ) {
        if (topic.isEmpty()) {
            Text("输入所问之事", style = MaterialTheme.typography.titleMedium, color = LiuYaoColors.Mist.copy(alpha = 0.70f))
        }
        BasicTextField(
            value = topic,
            onValueChange = { if (it.length <= 80) onTopicChange(it) },
            modifier = Modifier.fillMaxSize(),
            textStyle = MaterialTheme.typography.titleMedium.copy(color = LiuYaoColors.Moon),
            singleLine = false,
            cursorBrush = SolidColor(LiuYaoColors.JadeSoft),
            interactionSource = interaction,
        )
    }
}

/** 输入所占之事：自动聚焦、支持多行，标题里的入口和这里共用同一份 topic。 */
@Composable
internal fun TopicInputDialog(
    initialTopic: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    title: String = "输入所问之事",
    placeholder: String = "所占何事？",
    hint: String = "写上所占之事，凝神专注于这一问。",
    maxLength: Int = 80,
) {
    var draft by remember(initialTopic) { mutableStateOf(initialTopic) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(120)
        try {
            focusRequester.requestFocus()
        } catch (_: Exception) {
            // Dialog may already be dismissed before focus is granted.
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LiuYaoColors.Deep,
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 0.dp,
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = LiuYaoColors.GoldLight) },
        text = {
            Column {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= maxLength) draft = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    placeholder = { Text(placeholder, color = LiuYaoColors.Mist.copy(alpha = 0.72f)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = LiuYaoColors.Moon),
                    shape = RoundedCornerShape(16.dp),
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LiuYaoColors.Jade,
                        unfocusedBorderColor = LiuYaoColors.GlassBorder,
                        cursorColor = LiuYaoColors.JadeSoft,
                        focusedContainerColor = LiuYaoColors.GlassBottom.copy(alpha = 0.72f),
                        unfocusedContainerColor = LiuYaoColors.GlassBottom.copy(alpha = 0.72f),
                    ),
                )
                if (hint.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = LiuYaoColors.Mist)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(draft.trim()) }) { Text("确定", color = LiuYaoColors.JadeSoft) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = LiuYaoColors.Mist) }
        },
    )
}
