package com.xingsen.rainmusic

import android.app.Application
import com.xingsen.rainmusic.ui.common.agsl.AgslWarmup

/**
 * 应用入口：承载 Application 生命周期与进程级自检。
 */
class RainMusicApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // 预留：DataStore / 通知渠道 / 全局异常日志
        //
        // AGSL 预热（T-LOD-06）：在后台低优先级线程先把全部 program 编译好、塞进
        // `Agsl.kt` 的缓存，主线程首次绘制时直接命中，不再在用户盯着的那一帧当场编译。
        // debug 构建顺带把启动自检也放到这条后台线程里跑（语法错 / uniform 名拼错只有
        // "设一次值"才会暴露，暴露点否则是 API 33 真机首次绘制的一片黑）。
        AgslWarmup.warmUp(alsoSelfCheck = BuildConfig.DEBUG)
    }
}
