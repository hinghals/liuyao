package com.liuyao.demo.bootstrap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.liuyao.demo.CaptureViewModel
import com.liuyao.demo.ReadingViewModel

/** 把 ViewModel 的创建交给组合根，同时保留 ViewModel 的配置变更存活语义。 */
class LiuYaoViewModelFactory(
    private val graph: AppGraph,
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(CaptureViewModel::class.java) ->
            graph.newCaptureViewModel() as T

        modelClass.isAssignableFrom(ReadingViewModel::class.java) ->
            graph.newReadingViewModel() as T

        else -> throw IllegalArgumentException("未知 ViewModel：${modelClass.name}")
    }
}
