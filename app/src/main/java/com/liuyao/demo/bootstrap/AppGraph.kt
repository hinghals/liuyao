package com.liuyao.demo.bootstrap

import android.content.Context
import android.hardware.SensorManager
import android.util.Log
import com.liuyao.demo.AndroidCommitExecutor
import com.liuyao.demo.CaptureDependencies
import com.liuyao.demo.CaptureViewModel
import com.liuyao.demo.ImpactHaptics
import com.liuyao.demo.LiveRunner
import com.liuyao.demo.ReadingPreferences
import com.liuyao.demo.ReadingViewModel
import com.liuyao.demo.application.CastUseCase
import com.liuyao.demo.application.PhysicsApi
import com.liuyao.demo.application.ThrowCache
import com.liuyao.demo.capture.SensorManagerSource
import com.liuyao.demo.physics.Params
import com.liuyao.demo.reading.ReadingSession
import com.liuyao.demo.solver.StubSolver
import com.liuyao.demo.trace.SessionStore
import com.liuyao.demo.trace.TraceStore
import com.liuyao.demo.util.SystemTimeSource
import java.io.File

/**
 * Android 组合根：唯一知道“用哪个实现装配哪个用例”的地方。
 *
 * 依赖方向：bootstrap → app 适配器 / ViewModel → core 用例与端口。
 * core 不反向依赖 bootstrap；ViewModel 只接收已装配依赖。每次创建页面
 * ViewModel 都新建一次性资源（线程、队列、在线模型），关闭时生命周期一致，
 * 不会因 Activity 真正销毁后重建而拿到已关闭的对象。
 */
class AppGraph(private val context: Context) {

    private val params = Params()
    private val traceDirectory = File(context.filesDir, "traces")

    fun newCaptureViewModel(): CaptureViewModel {
        val traces = TraceStore(traceDirectory)
        val sessions = SessionStore(context.filesDir)
        val live = LiveRunner(params)
        val throwCache = ThrowCache()
        val cast = CastUseCase(
            traces = traces,
            sessions = sessions,
            params = params,
            simulate = { trace, model, index ->
                // 在线结果必须与最终落盘轨迹是同一份；forceFinish/时序错位产生别的指纹时
                // 宁可丢弃并走离线回放，也不能把一个轨迹的卦抄到另一条轨迹名下。
                live.takeResult()?.takeIf { it.inputSha256 == PhysicsApi.fingerprint(trace) }
                    ?.also { Log.d("Liuyao", "cast from live") }
                    ?: throwCache.get(trace, index)?.also { Log.d("Liuyao", "cast hit settle cache") }
                    ?: PhysicsApi.evaluateThrow(trace, model, index).also {
                        Log.d("Liuyao", "cast miss cache → simulate")
                        throwCache.put(trace, index, it)
                    }
            },
        )
        val dependencies = CaptureDependencies(
            params = params,
            traces = traces,
            cast = cast,
            throwCache = throwCache,
            live = live,
            haptics = ImpactHaptics(context),
            commitExecutor = AndroidCommitExecutor(),
            source = SensorManagerSource(context.getSystemService(SensorManager::class.java)),
            solver = StubSolver(),
            clock = SystemTimeSource(),
        )
        return CaptureViewModel(dependencies)
    }

    fun newReadingViewModel(): ReadingViewModel =
        ReadingViewModel(ReadingSession(ReadingPreferences(context)))
}
