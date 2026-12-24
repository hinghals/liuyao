package com.liuyao.demo

import com.liuyao.demo.application.CastUseCase
import com.liuyao.demo.application.ThrowCache
import com.liuyao.demo.application.port.TraceRepository
import com.liuyao.demo.capture.SensorManagerSource
import com.liuyao.demo.physics.Params
import com.liuyao.demo.solver.Solver
import com.liuyao.demo.util.TimeSource

/**
 * `CaptureViewModel` 需要的已装配依赖。
 *
 * 这里只声明 ViewModel 真正使用的对象；具体构造集中在 `bootstrap.AppGraph`，
 * 因此 ViewModel 不再知道文件仓库、在线物理模型与 Android 适配器如何创建。
 */
data class CaptureDependencies(
    val params: Params,
    val traces: TraceRepository,
    val cast: CastUseCase,
    val throwCache: ThrowCache,
    val live: LiveRunner,
    val haptics: ImpactHaptics,
    val commitExecutor: AndroidCommitExecutor,
    val source: SensorManagerSource,
    val solver: Solver,
    val clock: TimeSource,
)
