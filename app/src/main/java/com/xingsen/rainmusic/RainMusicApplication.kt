package com.xingsen.rainmusic

import android.app.Application

/**
 * 应用入口：T01 阶段仅承载 Application 生命周期。
 * T02 将在此初始化 DataStore，T03 初始化通知渠道。
 */
class RainMusicApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // 预留：DataStore / 通知渠道 / 全局异常日志
    }
}
