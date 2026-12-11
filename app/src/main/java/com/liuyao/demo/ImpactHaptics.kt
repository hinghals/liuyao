package com.liuyao.demo

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.liuyao.demo.ui.ImpactCurve

/**
 * 撞击触感：铜钱撞到盒壁时震一下。
 *
 * 强度来自模型：`Stepper.lastImpactSpeed` 是"刚刚撞上墙那一步的接近速度"（m/s）。
 * 映射规则在 [ImpactCurve]（线性、有上下界、时长固定），这里只负责下发。
 *
 * 节流 55ms：见下方说明（设备的实际脉冲比请求的更长）。
 */
class ImpactHaptics(context: Context) {

    private val vibrator: Vibrator? = run {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
    }?.takeIf { it.hasVibrator() }

    private var lastMs = 0L

    fun fire(impactSpeed: Float) {
        val amplitude = ImpactCurve.amplitude(impactSpeed)
        if (amplitude <= 0) return
        val v = vibrator ?: return
        val now = SystemClock.uptimeMillis()
        if (now - lastMs < MIN_GAP_MS) return
        lastMs = now

        try {
            v.vibrate(VibrationEffect.createOneShot(ImpactCurve.DURATION_MS, amplitude))
        } catch (_: Exception) {
            // 振动失败不影响卦象；有的设备/系统会拒绝短脉冲
        }
    }

    private companion object {
        /**
         * 间隔 55ms：ColorOS 会把 `createOneShot` 映射成预烘焙波形，**实际时长 36–40ms**。
         * 间隔必须大于它，否则每次新振动都会把上一次掐断（`cancelled_superseded`），
         * 能量送不完——这正是"又轻又糊"的根因。
         */
        const val MIN_GAP_MS = 55L
    }
}
