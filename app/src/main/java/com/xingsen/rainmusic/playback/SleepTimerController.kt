package com.xingsen.rainmusic.playback

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * 定时停止控制器：倒计时到点暂停播放（用户确认 MVP 必做）。
 *
 * 由 UI 传入停止动作（controller::pause），控制器只负责计时与剩余时间状态。
 */
class SleepTimerController(private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main)) {

    private val _remainingMs = MutableStateFlow(0L)
    val remainingMs: StateFlow<Long> = _remainingMs.asStateFlow()

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private var job: Job? = null

    fun schedule(durationMs: Long, onTimeUp: () -> Unit) {
        if (durationMs <= 0) return
        cancel()
        _active.value = true
        _remainingMs.value = durationMs
        job = scope.launch {
            val deadline = System.currentTimeMillis() + durationMs
            while (System.currentTimeMillis() < deadline) {
                delay(1000)
                _remainingMs.value = (deadline - System.currentTimeMillis()).coerceAtLeast(0)
            }
            _active.value = false
            _remainingMs.value = 0
            onTimeUp()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _active.value = false
        _remainingMs.value = 0
    }
}
