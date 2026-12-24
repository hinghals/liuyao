package com.liuyao.demo

import com.liuyao.demo.divination.ChartSource
import com.liuyao.demo.reading.ReadingPage
import com.liuyao.demo.reading.ReadingUiState

/**
 * 一帧可以完整渲染的界面快照。
 *
 * `captureComplete` 不是业务数据副本，只用来判断首页此刻是摇卦还是叠在上面的卦成；
 * 真正渲染仍读取当前 CaptureUiState，避免每次传感器采样都复制一份动画状态。
 */
internal data class ScreenSnapshot(
    val reading: ReadingUiState,
    val showResultOverlay: Boolean,
    val captureComplete: Boolean,
) {
    val overlayVisible: Boolean
        get() = reading.page == ReadingPage.HOME && captureComplete && showResultOverlay

    fun routeKey(): String = "${reading.page}:${if (overlayVisible) "RESULT" else "MAIN"}"
}

/** 左→右回退的预览目标；返回 null 表示这里是根/没有上一界面。 */
internal fun previewBackTarget(snapshot: ScreenSnapshot): ScreenSnapshot? {
    val reading = snapshot.reading
    return when (reading.page) {
        ReadingPage.HOME -> if (snapshot.overlayVisible) snapshot.copy(showResultOverlay = false) else null
        ReadingPage.MANUAL, ReadingPage.CAST_CONFIRM -> snapshot.copy(
            reading = reading.copy(page = ReadingPage.HOME),
            showResultOverlay = if (snapshot.captureComplete) true else snapshot.showResultOverlay,
        )
        ReadingPage.CHART -> when (reading.request?.source) {
            ChartSource.MANUAL -> snapshot.copy(reading = reading.copy(page = ReadingPage.MANUAL))
            else -> snapshot.copy(
                reading = reading.copy(page = ReadingPage.HOME),
                showResultOverlay = if (snapshot.captureComplete) true else snapshot.showResultOverlay,
            )
        }
    }
}

/** 右→左直达旧排盘的预览目标；没有完整 request 或当前已在排盘页时返回 null。 */
internal fun previewForwardTarget(snapshot: ScreenSnapshot): ScreenSnapshot? {
    val reading = snapshot.reading
    if (reading.page == ReadingPage.CHART) return null
    val request = reading.request ?: return null
    val chart = reading.chart ?: return null
    return snapshot.copy(reading = reading.copy(page = ReadingPage.CHART, chart = chart))
}
