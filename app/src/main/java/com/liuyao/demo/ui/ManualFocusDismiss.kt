package com.liuyao.demo.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** 观察整屏手势但不拦截：手指在输入框外抬起时，清除焦点并收起键盘。 */
internal fun Modifier.clearFocusOnTapOutside(
    focusManager: FocusManager,
    fieldBounds: () -> Rect,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var finalChange = down
        do {
            val event = awaitPointerEvent(PointerEventPass.Final)
            finalChange = event.changes.firstOrNull { it.id == down.id } ?: break
        } while (finalChange.pressed)
        if (!fieldBounds().contains(finalChange.position)) focusManager.clearFocus()
    }
}
