package com.liuyao.demo.ui

import com.liuyao.demo.capture.Sample
import com.liuyao.demo.capture.StreamKind
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 传感器判据的纯数学：判静、判动、给界面的读数。
 *
 * 从 [CaptureController] 抽出来，一是让状态机留在 400 行以内，二是这些阈值
 * 可以被单独测；控制器只负责"什么时候问"。
 */
internal object MotionMath {

    /** 标准重力，m/s²。 */
    const val GRAVITY = 9.80665f

    /** 判静阈值：角速度模长（rad/s）。 */
    const val QUIET_GYRO = 0.35f

    /** 比力偏离，以 g 为单位（陀螺样本返回 0）。 */
    fun deviationG(sample: Sample): Float {
        if (sample.kind != StreamKind.ACCEL) return 0f
        val mag = sqrt(sample.x * sample.x + sample.y * sample.y + sample.z * sample.z)
        return abs(mag - GRAVITY) / GRAVITY
    }

    /** 角速度模长（加速度样本返回 0）。 */
    fun gyroNorm(sample: Sample): Float {
        if (sample.kind != StreamKind.GYRO) return 0f
        return sqrt(sample.x * sample.x + sample.y * sample.y + sample.z * sample.z)
    }

    /** 判静用的同一个阈值：这里反过来判断"是不是动了"。 */
    fun isMotion(sample: Sample): Boolean {
        val mag = sqrt(sample.x * sample.x + sample.y * sample.y + sample.z * sample.z)
        return when (sample.kind) {
            StreamKind.ACCEL -> abs(mag - GRAVITY) >= 0.25f * GRAVITY
            StreamKind.GYRO -> mag >= QUIET_GYRO
        }
    }

    /** 判静：比力接近 1g 且角速度接近 0。 */
    fun isQuiet(sample: Sample): Boolean {
        val mag = sqrt(sample.x * sample.x + sample.y * sample.y + sample.z * sample.z)
        return when (sample.kind) {
            StreamKind.ACCEL -> abs(mag - GRAVITY) < 0.25f * GRAVITY
            StreamKind.GYRO -> mag < QUIET_GYRO
        }
    }

    /** 把最新读数带进状态（铜钱动画用它）。 */
    fun readout(sample: Sample, current: MotionReadout): MotionReadout = when (sample.kind) {
        StreamKind.ACCEL -> current.copy(ax = sample.x, ay = sample.y, az = sample.z)
        StreamKind.GYRO -> current.copy(gx = sample.x, gy = sample.y, gz = sample.z)
    }
}
