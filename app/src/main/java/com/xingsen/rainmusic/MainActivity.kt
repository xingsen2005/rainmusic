package com.xingsen.rainmusic

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.xingsen.rainmusic.data.AppLanguage
import com.xingsen.rainmusic.data.MediaLibraryScanner
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.ShortcutAction
import com.xingsen.rainmusic.data.permission.RuntimePermissions
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.DetailScreen
import com.xingsen.rainmusic.ui.RainMusicApp
import com.xingsen.rainmusic.ui.rememberReduceMotion
import kotlinx.coroutines.launch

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

    /**
     * 权限授予时递增，触发一次强制重扫。
     *
     * 首次运行必然如此：权限对话框是在 onCreate 末尾弹出的，而界面组合比它更早，
     * 那一次扫描一定扫空（MediaStore 查询直接抛 SecurityException）。不发这个信号，
     * 用户点完"允许"只能看到空列表，得自己去设置里手动扫一次——正是要被修掉的故障。
     */
    private var permissionTick by mutableLongStateOf(0L)

    /** 上一次已知的音频权限状态，用于识别"去系统设置授权后返回"这一路 */
    private var audioGranted = false

    private val requestPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = hasAudioPermission()
        if (!granted && result.values.any { it }) {
            Log.w(TAG, "permission callbacks reported grant but check failed, wait for resume")
        }
        if (granted && !audioGranted) {
            audioGranted = true
            permissionTick++
        }
    }

    /**
     * 冷启动与 recreate 时都要把语言偏好套到 Configuration 上，否则第一帧会闪一下系统语言。
     *
     * T-LOD-01：这里只同步读独立小文件镜像（[SettingsRepository.syncLanguage]，不碰 DataStore、
     * 无 runBlocking）。镜像尚未写入（首次安装 / 升级前）时先用跟随系统兜底，并在
     * [onCreate] 里异步核对一次——DataStore 里有非系统语言就重建补上。读失败回退系统语言。
     */
    override fun attachBaseContext(newBase: Context) {
        val base = runCatching {
            // 只同步读小文件镜像（T-LOD-01）：不碰 DataStore、无 runBlocking。
            // 镜像尚未写入（首次安装 / 旧版本升级）时回退成跟随系统（不覆盖 locale）——
            // 之后 setLanguage 会补写镜像，下次启动即命中；绝不在 attachBaseContext 里同步等 DataStore。
            val language = SettingsRepository.syncLanguage(newBase) ?: AppLanguage.SYSTEM
            applyLanguage(newBase, language)
        }.getOrElse { newBase }
        super.attachBaseContext(base)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 兜底（T-LOD-01）：镜像文件缺失、DataStore 里却有非系统语言（升级前的用户）时，
        // 首帧会先按系统语言渲染。这里异步核对一次：**先补写镜像**再重建 Activity——
        // 否则每次冷启动都走这条兜底、每次都闪一次系统语言（第二轮核验的缺口）。
        // 补写后下一次冷启动 attachBaseContext 同步命中，闪动只发生这一次。
        //
        // 必须用 readStoredLanguage 而不是 `get(this).state.first()`：后者是
        // `stateIn(Eagerly, initialValue = SettingsUiState())`，first() 立刻拿到初值
        // （language = SYSTEM），DataStore 还没读完，判断永远落空。
        if (SettingsRepository.syncLanguage(this) == null) {
            lifecycleScope.launch {
                val stored = SettingsRepository.readStoredLanguage(this@MainActivity)
                if (stored != null && stored != AppLanguage.SYSTEM &&
                    stored != SettingsRepository.syncLanguage(this@MainActivity)
                ) {
                    SettingsRepository.writeSyncLanguage(this@MainActivity, stored)
                    recreate()
                }
            }
        }
        playback = PlaybackController(this)
        playback.connect()
        shortcutDetail = null
        consumeShortcut(intent)
        audioGranted = hasAudioPermission()

        setContent {
            // 动效开关在最外层提供：任何页面、任何动效都用同一个来源，
            // 避免每处自己读 Settings.Global（那样还会漏掉运行中切换开关的情况）
            val reduceMotion = rememberReduceMotion()
            androidx.compose.runtime.CompositionLocalProvider(
                com.xingsen.rainmusic.ui.theme.LocalReduceMotion provides reduceMotion
            ) {
                RainMusicApp(
                    controller = playback,
                    initialDetail = shortcutDetail,
                    shortcutTick = shortcutTick,
                    permissionTick = permissionTick
                )
            }
        }

        // 没走过「额外权限申请与声明」的新用户不在这里弹：那一步由声明页的「确认」发起。
        // 两个发起方同时开火时，后弹的权限对话框会把前一个顶掉（一次只允许存在一个），
        // 表现就是"点了完成却什么都没问"。
        lifecycleScope.launch {
            val config = SettingsRepository.get(this@MainActivity).snapshot().extraPermissions
            if (config.declared && (!hasAudioPermission() ||
                    (config.notificationAllowed && !RuntimePermissions.hasNotificationPermission(this@MainActivity)) ||
                    (config.motionAllowed && !RuntimePermissions.hasMotionPermission(this@MainActivity)))
            ) {
                requestPermissions.launch(
                    RuntimePermissions.required(
                        includeNotification = config.notificationAllowed,
                        includeMotion = config.motionAllowed
                    )
                )
            }
        }
    }

    /**
     * 用户拒绝后跑去「系统设置 → 权限」手动打开，再回到应用时不会再有任何回调，
     * 只能靠 onResume 对比前后状态补一次重扫。
     */
    override fun onResume() {
        super.onResume()
        if (!audioGranted && hasAudioPermission()) {
            audioGranted = true
            permissionTick++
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
                        // 桌面快捷方式可能在主界面还没扫完时就被点：这里独立扫一次，
                        // 必须用当前媒体来源配置，否则关掉系统媒体库的用户会"点了没反应"
                        val config = SettingsRepository.get(this@MainActivity).snapshot().mediaSource
                        val songs = MediaLibraryScanner(this@MainActivity).scan(config)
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
        private const val TAG = "RainMusicMain"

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

    private fun hasAudioPermission(): Boolean = RuntimePermissions.hasAudioPermission(this)
}
