package com.xingsen.rainmusic

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.xingsen.rainmusic.data.AppLanguage
import com.xingsen.rainmusic.data.MediaStoreRepository
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.ShortcutAction
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.DetailScreen
import com.xingsen.rainmusic.ui.RainMusicApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * 单 Activity 容器。
 *
 * T04：库页面（列表/专辑/艺术家/搜索）+ 播放页 + 更多操作。
 * 系统状态栏与手势线由系统绘制（enableEdgeToEdge + WindowInsets 避让，不自绘）。
 */
class MainActivity : ComponentActivity() {

    private lateinit var playback: PlaybackController

    /** 快捷方式要求打开的页面；消费后立即清掉 intent extra，避免配置变更重建时重复压栈 */
    private var shortcutDetail by mutableStateOf<DetailScreen?>(null)

    /**
     * 每次消费快捷方式递增。只靠 DetailScreen 对象判断不够：连续点同一个快捷方式时
     * 值不变，Compose 不会重跑 LaunchedEffect。
     */
    private var shortcutTick by mutableLongStateOf(0L)

    private val requestPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* 权限结果由各页面按需查询；拒绝时对应功能显示空态 */ }

    /**
     * 冷启动与 recreate 时都要把语言偏好套到 Configuration 上，否则第一帧会闪一下系统语言。
     *
     * 这里用 runBlocking 同步读 DataStore：attachBaseContext 早于所有生命周期与协程作用域，
     * 只能同步取。DataStore 首次读取是磁盘 IO（毫秒级），且只在进程启动/语言切换时发生，
     * 不会出现在滚动等高频路径。读失败一律回退系统语言，绝不因配置损坏卡住启动。
     */
    override fun attachBaseContext(newBase: Context) {
        val base = runCatching {
            val language = runBlocking { SettingsRepository(newBase).state.first() }.language
            applyLanguage(newBase, language)
        }.getOrElse { newBase }
        super.attachBaseContext(base)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        playback = PlaybackController(this)
        playback.connect()
        shortcutDetail = null
        consumeShortcut(intent)

        setContent {
            RainMusicApp(
                controller = playback,
                initialDetail = shortcutDetail,
                shortcutTick = shortcutTick
            )
        }

        if (!hasAudioPermission()) {
            requestPermissions.launch(requiredPermissions())
        }
    }

    /**
     * 从桌面快捷方式热启动：Activity 已在后台时系统会走 onNewIntent 而不是 onCreate。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeShortcut(intent)
    }

    /**
     * 解析并消费快捷方式动作。
     *
     * 播放类动作走 [PlaybackController.runWhenConnected]：冷启动时控制器还在异步连服务，
     * 直接调用会静默丢失。队列为空时补一次媒体库扫描，否则冷启动点"开始/暂停"没反应。
     */
    private fun consumeShortcut(intent: Intent) {
        val action = ShortcutAction.fromName(intent.getStringExtra(ShortcutAction.EXTRA_ACTION))
            ?: return
        intent.removeExtra(ShortcutAction.EXTRA_ACTION)

        when (action) {
            ShortcutAction.PLAY_PAUSE -> playback.runWhenConnected {
                if (playback.queue.value.songs.isEmpty()) {
                    lifecycleScope.launch {
                        val songs = MediaStoreRepository(this@MainActivity).scanSongs()
                        if (songs.isNotEmpty()) playback.play(songs, 0)
                    }
                } else {
                    playback.togglePlayPause()
                }
            }

            ShortcutAction.NEXT -> playback.runWhenConnected { playback.next() }
            ShortcutAction.SEARCH -> shortcutDetail = DetailScreen.Search
        }
        shortcutTick++
    }

    override fun onDestroy() {
        playback.release()
        super.onDestroy()
    }

    companion object {
        /**
         * 用 createConfigurationContext 包一层，而不是修改全局 Resources：
         * 前者只影响本 Activity，服务的媒体通知与系统栏不受污染。
         * 跟随系统时传空 LocaleList，让系统按设备语言走。
         */
        private fun applyLanguage(context: Context, language: AppLanguage): Context {
            val locale = language.locale ?: return context
            val config = android.content.res.Configuration(context.resources.configuration)
            config.setLocale(locale)
            // 24-32 上 setLocale 已足够；33+ 显式写 LocaleList 兼容 per-app locale 语义
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                config.setLocales(LocaleList(locale))
            }
            return context.createConfigurationContext(config)
        }
    }

    private fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    private fun hasAudioPermission(): Boolean {
        val audio = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(this, audio) == PackageManager.PERMISSION_GRANTED
    }
}
