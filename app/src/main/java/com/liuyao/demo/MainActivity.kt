package com.liuyao.demo

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liuyao.demo.ui.CaptureScreen
import com.liuyao.demo.ui.theme.LiuYaoTheme

/**
 * 唯一的 Android 装配点：只持有 ViewModel、转发生命周期、渲染。
 *
 * 采集控制器、LiveRunner、CastUseCase、提交线程都在 [CaptureViewModel] 里，
 * Activity 重建不会把它们和正在录的轨迹一起销毁。
 */
class MainActivity : ComponentActivity() {

    private val viewModel: CaptureViewModel by lazy {
        ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application),
        )[CaptureViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val vm = viewModel // 确保 ViewModel 在 setContent 之前完成初始化
        setContent {
            LiuYaoTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val state by vm.state.collectAsStateWithLifecycle()
                    val seats by vm.seats.collectAsStateWithLifecycle()

                    CaptureScreen(
                        state = state,
                        seats = seats,
                        poses = { vm.poses },
                        coinRadius = vm.coinRadius,
                        holeRatio = vm.holeRatio,
                        onStart = vm::start,
                        canStart = !state.complete && state.sensorReady &&
                            !state.solving && !state.committing && !state.resetting &&
                            !state.pendingCast,
                        onResetSession = vm::resetSession,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 从后台回来：系统可能已经回收了监听器，这里先探一次（内部有相位与存活判断）
        viewModel.onScreenResumed()
    }

    override fun onPause() {
        viewModel.onScreenPaused()
        super.onPause()
    }
}
