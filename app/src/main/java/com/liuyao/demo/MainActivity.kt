package com.liuyao.demo

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.liuyao.demo.bootstrap.LiuYaoViewModelFactory
import com.liuyao.demo.ui.theme.LiuYaoTheme

/**
 * 唯一的 Android 装配点：只持有 ViewModel、转发生命周期、渲染。
 *
 * 采集控制器、LiveRunner、CastUseCase、提交线程都在 [CaptureViewModel] 里，
 * Activity 重建不会把它们和正在录的轨迹一起销毁。
 */
class MainActivity : ComponentActivity() {

    private val viewModelFactory by lazy {
        LiuYaoViewModelFactory((application as LiuYaoApplication).graph)
    }
    private val viewModel: CaptureViewModel by viewModels { viewModelFactory }
    private val readingViewModel: ReadingViewModel by viewModels { viewModelFactory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        val vm = viewModel // 确保 ViewModel 在 setContent 之前完成初始化
        val readingVm = readingViewModel
        setContent {
            LiuYaoTheme {
                LiuYaoApp(captureVm = vm, readingVm = readingVm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 软件在前台期间一直亮着：阻止自动息屏与随之进入的休眠；退到后台由 onPause 撤销。
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // 从后台回来：系统可能已经回收了监听器，这里先探一次（内部有相位与存活判断）
        viewModel.onScreenResumed()
    }

    override fun onPause() {
        viewModel.onScreenPaused()
        // 只在本软件最前台期间常亮，不让后台窗口继续占着屏幕。
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onPause()
    }
}
