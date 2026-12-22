package com.xingsen.rainmusic.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.xingsen.rainmusic.data.gesture.GestureAction
import com.xingsen.rainmusic.data.gesture.GestureId
import com.xingsen.rainmusic.data.ShortcutAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")


enum class ThemeMode { SYSTEM, LIGHT, DARK }
/**
 * 列表排序字段。
 *
 * 与方向（升序/降序）分开存：字段决定"比什么"，`listSortDescending` 决定"哪头在前"。
 * 七个字段 × 两个方向如果都做成枚举项就是 14 项，菜单里翻两屏才选得完。
 */
enum class SortMode {
    TITLE, ALBUM, ARTIST, DATE_ADDED, FILE_SIZE, DURATION, PLAY_COUNT,

    /**
     * 自定义：顺序由用户拖出来，存在 [SettingsUiState.customOrder]，与这里的比较器无关。
     *
     * 放进同一个枚举而不是单独一个开关：排序方式是**单选**的语义，多开一个"自定义模式"
     * 布尔量就会出现"自定义开着、排序字段是标题"这种自相矛盾的状态。
     */
    CUSTOM;

    /**
     * 这个字段是否产生字母序——决定右侧 A-Z/# 索引条出不出来。
     *
     * 按大小/时长/次数排的时候，"点一下 B 跳到 B 开头的歌"没有意义，
     * 索引条只会误导；按名称的三个字段才显示（降序时显示 Z-A/#）。
     */
    val alphabetical: Boolean
        get() = this == TITLE || this == ALBUM || this == ARTIST

    companion object {
        /** 兼容旧值：第一版叫 TITLE_ASC，语义就是"按标题" */
        fun fromName(raw: String?): SortMode = when (raw) {
            null -> TITLE
            "TITLE_ASC" -> TITLE
            else -> runCatching { valueOf(raw) }.getOrDefault(TITLE)
        }
    }
}

/** 设置状态唯一事实源（DataStore Preferences） */
data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val dynamicColor: Boolean = false,
    val listSortMode: SortMode = SortMode.TITLE,
    val listSortDescending: Boolean = false,
    /**
     * 「自定义」排序下的歌曲 id 顺序。
     *
     * 存 id 不存下标：删掉一首歌之后，其余歌的相对顺序不该跟着错位。
     * 统计口径与随机顺序一致——现存歌按这张表排，表里没有的新歌追加到末尾。
     */
    val customOrder: List<Long> = emptyList(),
    val disabledEntryNoticeShown: Boolean = false,
    val quickButtons: QuickButtonConfig = QuickButtonConfig.Default,
    val shortcuts: ShortcutConfig = ShortcutConfig.Default,
    val appearance: LyricAppearance = LyricAppearance.Default,
    val nav: NavConfig = NavConfig.Default,
    val moreActions: MoreActionsConfig = MoreActionsConfig.Default,
    val audio: AudioConfig = AudioConfig.Default,
    val mediaSource: MediaSourceConfig = MediaSourceConfig.Default,
    /**
     * 「额外权限申请与声明」里用户勾选的两项。
     *
     * 与系统授权状态分开存：这里记的是**用户当时的意愿**（我要不要用联网功能 / 我要不要申请
     * 全盘读写），系统那边给没给是另一件事（[ExtraPermissions.hasAllFilesAccess] 现算）。
     * 两者混为一谈的话，"用户在声明页关掉网络"会被系统随时回来的授权状态覆盖掉。
     */
    val extraPermissions: ExtraPermissionConfig = ExtraPermissionConfig.Default,
    /** 高级视觉动效的两项档位（动画 / 材质），默认都是「极致」 */
    val visualEffects: VisualEffectConfig = VisualEffectConfig.Default
)

/**
 * 设置状态仓库（进程级单例）。
 *
 * 历史问题：每个 `SettingsRepository(context)` 都新建一个冷 `state` Flow，而类被 10+ 处各自 new
 * （RainMusicApp、PlaybackController、LibraryViewModel、MainActivity、MusicService…），
 * 每个 collector 各自跑一遍完整 `map{...}`，其中 `customOrder` 每次都重新解析整份 CSV。
 * 现在改为进程单例 + 共享一份 `stateIn`：
 * - 一次设置变更只解析一次，所有 collector 拿到同一个对象；
 * - `customOrder` 的解析结果按原始字符串做 key 缓存（相同串不重复 split/map）。
 */
class SettingsRepository private constructor(private val context: Context) {

    // 冷启动同步镜像（SharedPreferences 小文件）：语言 / 声明标记。
    // context 始终是 applicationContext，getSharedPreferences 不会返回 null，所以用非空类型
    private val bootPrefs: android.content.SharedPreferences =
        context.applicationContext.getSharedPreferences(BOOT_PREFS_NAME, Context.MODE_PRIVATE)

    /** 「自定义排序」顺序表（T-MEM-05）：独立分块文件，不再占 `settings` 的整份重写 */
    private val customOrderStore = CustomOrderStore(context)

    // 单例的共享上游作用域：StateFlow 需要常驻收集，Eagerly 保证首个订阅者拿到最新值
    private val shareScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // 顺序表在后台先读进内存，state 的 combine 拿它的 StateFlow 当前值；
        // 新文件为空时顺手把旧版本留在 settings 里的顺序表搬过来（只跑一次）
        shareScope.launch {
            runCatching {
                customOrderStore.load()
                if (customOrderStore.order.value.isEmpty()) migrateCustomOrderIfNeeded()
            }
        }
    }

    /** 冷 Flow：每次订阅都读一次真实设置（读盘 + 顺序表），供 [snapshot] / [state] 共用 */
    private val rawState: Flow<SettingsUiState> = combine(
        context.settingsDataStore.data,
        customOrderStore.order
    ) { prefs, order ->
        SettingsUiState(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[KEY_THEME_MODE] ?: ThemeMode.SYSTEM.name)
            }.getOrDefault(ThemeMode.SYSTEM),
            language = AppLanguage.fromName(prefs[KEY_LANGUAGE]),
            dynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: false,
            listSortMode = SortMode.fromName(prefs[KEY_SORT_MODE]),
            listSortDescending = prefs[KEY_SORT_DESCENDING] ?: false,
            customOrder = order,
            disabledEntryNoticeShown = prefs[KEY_DISABLED_NOTICE] ?: false,
            quickButtons = readQuickButtons(prefs),
            shortcuts = readShortcuts(prefs),
            appearance = readAppearance(prefs),
            nav = readNav(prefs),
            moreActions = readMoreActions(prefs),
            audio = readAudio(prefs),
            mediaSource = readMediaSource(prefs),
            extraPermissions = ExtraPermissionConfig(
                networkAllowed = prefs[KEY_NETWORK_ALLOWED] ?: true,
                allFilesRequested = prefs[KEY_ALL_FILES_REQUESTED]
                    ?: ExtraPermissionConfig.Default.allFilesRequested,
                notificationAllowed = prefs[KEY_NOTIFICATION_ALLOWED]
                    ?: ExtraPermissionConfig.Default.notificationAllowed,
                motionAllowed = prefs[KEY_MOTION_ALLOWED]
                    ?: ExtraPermissionConfig.Default.motionAllowed,
                declared = prefs[KEY_EXTRA_DECLARED] ?: false
            ),
            visualEffects = readVisualEffects(prefs)
        )
    }.distinctUntilChanged()

    /**
     * 共享状态流（UI 订阅用）。
     *
     * 注意：它是 `stateIn(Eagerly, initialValue = SettingsUiState())` 的热 StateFlow，
     * 首次读盘完成前 `value` 就是那个**默认初值**。因此绝不能用 `state.first()` 取"当前设置"——
     * 那会立刻拿到初值（语言 SYSTEM、媒体来源默认、declared=false……），DataStore 还没读完。
     * 需要等待真实设置时用 [snapshot]。
     */
    val state: Flow<SettingsUiState> = rawState.stateIn(
        scope = shareScope,
        started = SharingStarted.Eagerly,
        initialValue = SettingsUiState()
    )

    /**
     * 等待一份**真实**设置快照（完成一次读盘 + 顺序表读取）。
     * 供一次性读取用（恢复默认、快捷方式扫描、权限兜底等）；与 `state.first()` 不同，它会等到真实值。
     */
    suspend fun snapshot(): SettingsUiState = rawState.first()

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[KEY_THEME_MODE] = mode.name }
    suspend fun setLanguage(language: AppLanguage) {
        edit { it[KEY_LANGUAGE] = language.name }
        // 同步镜像到小文件（T-LOD-01 / T-LOD-08）：attachBaseContext 与首帧读它，能同步取
        bootPrefs.edit().putString(KEY_BOOT_LANGUAGE, language.name).apply()
    }
    suspend fun setDynamicColor(enabled: Boolean) = edit { it[KEY_DYNAMIC_COLOR] = enabled }
    suspend fun setSortMode(mode: SortMode) = edit { it[KEY_SORT_MODE] = mode.name }
    suspend fun setSortDescending(descending: Boolean) =
        edit { it[KEY_SORT_DESCENDING] = descending }

    /**
     * 保存「自定义」排序的整张顺序表。
     *
     * 一次写全表而不是增量打补丁：拖一次可能连带几十行的相对位置变化，
     * 增量写迟早会与界面上的顺序错开一格，而全表写是幂等的。
     *
     * 落盘侧是分块的（见 [CustomOrderStore]）：全表写进来，但只有内容真正变化的
     * 那几块会真正被写到磁盘——既保留幂等语义，又让写盘字节量与曲库规模解耦（T-MEM-05）。
     */
    suspend fun setCustomOrder(songIds: List<Long>) {
        customOrderStore.save(songIds)
        // 顺手清掉旧版本留在 settings 里的两个大键（迁移收尾）
        edit { prefs ->
            prefs.remove(KEY_CUSTOM_ORDER)
            prefs.remove(KEY_CUSTOM_ORDER_SET)
            prefs.remove(KEY_CUSTOM_ORDER_ORDER)
        }
    }

    /**
     * 迁移旧版本的顺序表（升级路径）。
     *
     * 旧版把它存在 `settings` 里的单键 CSV / 顺序串，搬到 [CustomOrderStore] 之后
     * 就只剩这一处读取：搬迁完成即删除旧键，之后冷启动不再碰。
     */
    private suspend fun migrateCustomOrderIfNeeded() {
        val legacy = context.settingsDataStore.data.first()
        val raw = legacy[KEY_CUSTOM_ORDER_ORDER] ?: legacy[KEY_CUSTOM_ORDER] ?: return
        val parsed = raw.split(',').mapNotNull { it.trim().toLongOrNull() }
        if (parsed.isNotEmpty()) customOrderStore.save(parsed)
        edit { prefs ->
            prefs.remove(KEY_CUSTOM_ORDER)
            prefs.remove(KEY_CUSTOM_ORDER_SET)
            prefs.remove(KEY_CUSTOM_ORDER_ORDER)
        }
    }
    suspend fun markDisabledNoticeShown() = edit { it[KEY_DISABLED_NOTICE] = true }

    // ---------- 侧边快捷功能按钮 ----------

    suspend fun setQuickButtonsEnabled(enabled: Boolean) =
        edit { it[KEY_QUICK_ENABLED] = enabled }

    /**
     * 设置左侧或右侧槽位的动作。
     *
     * 这里**不**强行互斥校验，而是靠调用方（选择器）过滤掉另一侧已占用的动作；
     * 落盘前统一 [QuickButtonConfig.sanitized]，防止旧数据或并发写入留下两个相同按钮。
     */
    suspend fun setQuickAction(leftSide: Boolean, action: QuickAction) = edit { prefs ->
        prefs[if (leftSide) KEY_QUICK_LEFT else KEY_QUICK_RIGHT] = action.name
    }

    // ---------- 桌面长按快捷菜单 ----------

    suspend fun setShortcutsEnabled(enabled: Boolean) =
        edit { it[KEY_SHORTCUTS_ENABLED] = enabled }

    suspend fun setShortcutOrder(order: List<ShortcutAction>) =
        edit { it[KEY_SHORTCUTS_ORDER] = order.joinToString(",") { action -> action.name } }

    // ---------- 主题色与歌词外观 ----------

    suspend fun setThemeColor(argb: Long) = edit { it[KEY_APPEARANCE_THEME] = argb }

    suspend fun setUncoveredColor(argb: Long) = edit { it[KEY_APPEARANCE_UNCOVERED] = argb }

    suspend fun setCoveredColor(argb: Long) = edit { it[KEY_APPEARANCE_COVERED] = argb }

    suspend fun setLyricStrokeEnabled(enabled: Boolean) =
        edit { it[KEY_APPEARANCE_STROKE_ENABLED] = enabled }

    suspend fun setStrokeColor(argb: Long) = edit { it[KEY_APPEARANCE_STROKE_COLOR] = argb }

    suspend fun setStrokeAlpha(alpha: Float) = edit {
        it[KEY_APPEARANCE_STROKE_ALPHA] = alpha.coerceIn(0f, 1f)
    }

    // ---------- 底栏 Tab 顺序与可见性 ----------

    /** 整体写入（排序页每次拖拽落定后调用一次，避免 order / visible 分两次写出现中间态） */
    suspend fun setNavConfig(config: NavConfig) = edit { prefs ->
        val safe = config.sanitized()
        prefs[KEY_NAV_ORDER] = safe.order.joinToString(",") { it.name }
        prefs[KEY_NAV_VISIBLE] = safe.visible.map { it.name }.toSet()
    }

    // ---------- 「更多操作」顺序与可见性 ----------

    /** 整体写入：拖拽落定一次写完 order 与 hidden，避免两次写之间出现中间态 */
    suspend fun setMoreActionsConfig(config: MoreActionsConfig) = edit { prefs ->
        val safe = config.sanitized()
        prefs[KEY_MORE_ACTIONS_ORDER] = safe.order.joinToString(",") { it.name }
        prefs[KEY_MORE_ACTIONS_HIDDEN] = safe.order
            .filter { it !in safe.visible }
            .joinToString(",") { it.name }
    }

    // ---------- 播放模式 ----------

    /** 播放模式单独暴露，避免切歌模式变化触发整页设置重组 */
    val playMode: Flow<PlayMode> = context.settingsDataStore.data.map { prefs ->
        PlayMode.fromName(prefs[KEY_PLAY_MODE]) ?: PlayMode.LIST_LOOP
    }

    suspend fun setPlayMode(mode: PlayMode) = edit { it[KEY_PLAY_MODE] = mode.name }

    // ---------- 音频设置 ----------

    suspend fun setReplayGainEnabled(enabled: Boolean) =
        edit { it[KEY_AUDIO_REPLAY_GAIN] = enabled }

    suspend fun setOutputFormat(format: AudioOutputFormat) =
        edit { it[KEY_AUDIO_OUTPUT_FORMAT] = format.name }

    suspend fun setSampleRate(rate: AudioSampleRate) =
        edit { it[KEY_AUDIO_SAMPLE_RATE] = rate.name }

    suspend fun setFadeOnPause(enabled: Boolean) = edit { it[KEY_AUDIO_FADE_PAUSE] = enabled }

    suspend fun setFadeOnTrackChange(enabled: Boolean) =
        edit { it[KEY_AUDIO_FADE_TRACK] = enabled }

    /**
     * 输出后端与采样率单独暴露成 Flow：播放服务要监听它来重建播放器，
     * 但不能因为用户拨了「淡入淡出」开关就把播放器拆一次。
     */
    val audioOutput: Flow<Pair<AudioOutputFormat, AudioSampleRate>> =
        context.settingsDataStore.data.map { prefs ->
            (AudioOutputFormat.fromName(prefs[KEY_AUDIO_OUTPUT_FORMAT]) ?: AudioOutputFormat.AUDIO_TRACK) to
                AudioSampleRate.fromName(prefs[KEY_AUDIO_SAMPLE_RATE])
        }


    // ---------- 媒体来源 ----------

    suspend fun setUseMediaStore(enabled: Boolean) = edit { it[KEY_MEDIA_USE_STORE] = enabled }

    suspend fun setIgnoreShortAudio(enabled: Boolean) =
        edit { it[KEY_MEDIA_IGNORE_SHORT] = enabled }

    /** 整表写入：添加/移除/排序都改这张清单，分项写反而会出现"少一个多一个"的中间态 */
    suspend fun setCustomFolders(folders: List<CustomFolder>) =
        edit { it[KEY_MEDIA_FOLDERS] = CustomFolder.encode(folders) }

    /** 整表写入：声明页一次确认写全，避免"网络关了但没记下已声明"这种中间态 */
    suspend fun setExtraPermissions(config: ExtraPermissionConfig) {
        edit { prefs ->
            prefs[KEY_NETWORK_ALLOWED] = config.networkAllowed
            prefs[KEY_ALL_FILES_REQUESTED] = config.allFilesRequested
            prefs[KEY_NOTIFICATION_ALLOWED] = config.notificationAllowed
            prefs[KEY_MOTION_ALLOWED] = config.motionAllowed
            prefs[KEY_EXTRA_DECLARED] = config.declared
        }
        // 声明标记同步镜像（T-LOD-08）：首帧据此判定，不再先闪一发声明页外壳
        bootPrefs.edit().putBoolean(KEY_BOOT_DECLARED, config.declared).apply()
    }

    /**
     * 释放某个自定义文件夹的持久化读权限。
     *
     * 必须显式释放：`takePersistableUriPermission` 授予的权限会跨重启保留，
     * 用户移除文件夹后系统侧仍记着这条授权，累积下去会撞上单应用 128 条的上限。
     * 释放失败（权限已被系统回收）不算错误，忽略即可。
     */
    fun releaseFolderPermission(treeUri: String) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                android.net.Uri.parse(treeUri),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    /**
     * 手势绑定（9 项，缺省值来自原型）。单独暴露成 Flow，避免手势改动触发整页重组。
     *
     * 读盘只认 `GestureId.entries` 里的项：表外的键（历史遗留的 `gesture_swipe_left` /
     * `gesture_swipe_right`）直接不读、不迁移，也不报错。
     */
    val gestures: Flow<Map<GestureId, GestureAction>> =
        context.settingsDataStore.data.map { prefs -> readGestures(prefs) }
    suspend fun setGesture(id: GestureId, action: GestureAction) {
        // 拦截非法组合：读盘时也会再校验一次，防止历史数据或手工改库带进无效绑定
        if (!id.supports(action)) return
        edit { it[GESTURE_KEYS.getValue(id)] = action.name }
    }

    /** 恢复默认设置：只重置设置项，不动收藏与媒体库 */
    suspend fun resetToDefaults() {
        // SAF 授权是 DataStore 之外的状态，必须在清键之前读出来单独释放，
        // 而且不能放进 edit {} 里——那一段会被 DataStore 当事务重试，副作用会重复执行
        val staleFolders = snapshot().mediaSource.customFolders
        edit { prefs ->
            prefs.remove(KEY_THEME_MODE)
            prefs.remove(KEY_LANGUAGE)
            prefs.remove(KEY_DYNAMIC_COLOR)
            prefs.remove(KEY_SORT_MODE)
            prefs.remove(KEY_SORT_DESCENDING)
            prefs.remove(KEY_CUSTOM_ORDER)
            prefs.remove(KEY_CUSTOM_ORDER_SET)
            prefs.remove(KEY_CUSTOM_ORDER_ORDER)
            prefs.remove(KEY_MORE_ACTIONS_ORDER)
            prefs.remove(KEY_MORE_ACTIONS_HIDDEN)
            prefs.remove(KEY_DISABLED_NOTICE)
            prefs.remove(KEY_QUICK_ENABLED)
            prefs.remove(KEY_QUICK_LEFT)
            prefs.remove(KEY_QUICK_RIGHT)
            prefs.remove(KEY_SHORTCUTS_ENABLED)
            prefs.remove(KEY_SHORTCUTS_ORDER)
            prefs.remove(KEY_APPEARANCE_THEME)
            prefs.remove(KEY_APPEARANCE_UNCOVERED)
            prefs.remove(KEY_APPEARANCE_COVERED)
            prefs.remove(KEY_APPEARANCE_STROKE_ENABLED)
            prefs.remove(KEY_APPEARANCE_STROKE_COLOR)
            prefs.remove(KEY_APPEARANCE_STROKE_ALPHA)
            prefs.remove(KEY_NETWORK_ALLOWED)
            prefs.remove(KEY_ALL_FILES_REQUESTED)
            prefs.remove(KEY_NOTIFICATION_ALLOWED)
            prefs.remove(KEY_MOTION_ALLOWED)
            prefs.remove(KEY_EXTRA_DECLARED)
            prefs.remove(KEY_NAV_ORDER)
            prefs.remove(KEY_NAV_VISIBLE)
            prefs.remove(KEY_PLAY_MODE)
            prefs.remove(KEY_AUDIO_REPLAY_GAIN)
            prefs.remove(KEY_AUDIO_OUTPUT_FORMAT)
            prefs.remove(KEY_AUDIO_SAMPLE_RATE)
            prefs.remove(KEY_AUDIO_FADE_PAUSE)
            prefs.remove(KEY_AUDIO_FADE_TRACK)
            prefs.remove(KEY_MEDIA_USE_STORE)
            prefs.remove(KEY_MEDIA_IGNORE_SHORT)
            prefs.remove(KEY_MEDIA_FOLDERS)
            GESTURE_KEYS.values.forEach { prefs.remove(it) }
        }
        customOrderStore.clear()
        bootPrefs.edit().clear().apply()
        staleFolders.forEach { releaseFolderPermission(it.treeUri) }
    }

    private fun readMediaSource(prefs: Preferences): MediaSourceConfig {
        val d = MediaSourceConfig.Default
        return MediaSourceConfig(
            useMediaStore = prefs[KEY_MEDIA_USE_STORE] ?: d.useMediaStore,
            ignoreShortAudio = prefs[KEY_MEDIA_IGNORE_SHORT] ?: d.ignoreShortAudio,
            customFolders = CustomFolder.decode(prefs[KEY_MEDIA_FOLDERS])
        )
    }

    // ---------- 高级视觉动效 ----------

    /**
     * 动画 / 材质两项档位。
     *
     * 默认「极致」：旧存档里根本没有这两个键，`fromName` 对 null 回落到极致，
     * 于是升级后观感与升级前完全一致 —— 不需要迁移，也不会突然把用户的全应用动效改快或改慢。
     *
     * **材质档的存档格式换过一次**：上一版存的是动画枚举的名字（`LESS` / `MORE` 等），
     * 现在存的是 [MaterialLevel] 的名字。旧的 `LESS` / `MORE` 由
     * [MaterialLevel.fromName] 显式映射，不认识的旧值回落到极致。
     */
    suspend fun setAnimationLevel(level: EffectLevel) =
        edit { it[KEY_VISUAL_ANIMATION] = level.name }

    suspend fun setMaterialLevel(level: MaterialLevel) =
        edit { it[KEY_VISUAL_MATERIAL] = level.name }

    private fun readVisualEffects(prefs: Preferences): VisualEffectConfig = VisualEffectConfig(
        animation = EffectLevel.fromName(prefs[KEY_VISUAL_ANIMATION]),
        material = MaterialLevel.fromName(prefs[KEY_VISUAL_MATERIAL])
    )

    private fun readAudio(prefs: Preferences): AudioConfig {
        val d = AudioConfig.Default
        return AudioConfig(
            replayGainEnabled = prefs[KEY_AUDIO_REPLAY_GAIN] ?: d.replayGainEnabled,
            outputFormat = AudioOutputFormat.fromName(prefs[KEY_AUDIO_OUTPUT_FORMAT])
                ?: d.outputFormat,
            sampleRate = AudioSampleRate.fromName(prefs[KEY_AUDIO_SAMPLE_RATE]),
            fadeOnPause = prefs[KEY_AUDIO_FADE_PAUSE] ?: d.fadeOnPause,
            fadeOnTrackChange = prefs[KEY_AUDIO_FADE_TRACK] ?: d.fadeOnTrackChange
        )
    }

    private fun readGestures(prefs: Preferences): Map<GestureId, GestureAction> {
        val defaults = GestureId.defaults()
        return GestureId.entries.associateWith { id ->
            val stored = GestureAction.fromName(prefs[GESTURE_KEYS.getValue(id)])
            if (stored != null && id.supports(stored)) stored else defaults.getValue(id)
        }
    }

    private fun readAppearance(prefs: Preferences): LyricAppearance {
        val d = LyricAppearance.Default
        return LyricAppearance(
            themeColor = prefs[KEY_APPEARANCE_THEME] ?: d.themeColor,
            uncoveredColor = prefs[KEY_APPEARANCE_UNCOVERED] ?: d.uncoveredColor,
            coveredColor = prefs[KEY_APPEARANCE_COVERED] ?: d.coveredColor,
            strokeEnabled = prefs[KEY_APPEARANCE_STROKE_ENABLED] ?: d.strokeEnabled,
            strokeColor = prefs[KEY_APPEARANCE_STROKE_COLOR] ?: d.strokeColor,
            strokeAlpha = prefs[KEY_APPEARANCE_STROKE_ALPHA] ?: d.strokeAlpha
        )
    }

    private fun readShortcuts(prefs: Preferences): ShortcutConfig {
        val defaults = ShortcutConfig.Default
        val stored = prefs[KEY_SHORTCUTS_ORDER]
        val order = if (stored.isNullOrBlank()) {
            defaults.order
        } else {
            stored.split(',').mapNotNull(ShortcutAction::fromName)
        }
        return ShortcutConfig(
            enabled = prefs[KEY_SHORTCUTS_ENABLED] ?: defaults.enabled,
            order = order
        ).sanitized()
    }

    /**
     * 读底栏配置。
     *
     * 顺序键缺失（老版本升级上来）时用默认顺序；可见集合键缺失时用默认可见集合。
     * 两者任一为脏数据都交给 [NavConfig.sanitized] 兜底，不让"底栏空了"成为可能。
     */
    private fun readNav(prefs: Preferences): NavConfig {
        val defaults = NavConfig.Default
        val storedOrder = prefs[KEY_NAV_ORDER]
        val order = if (storedOrder.isNullOrBlank()) {
            defaults.order
        } else {
            storedOrder.split(',').mapNotNull(NavTab::fromName)
        }
        val storedVisible = prefs[KEY_NAV_VISIBLE]
        val visible = if (storedVisible.isNullOrEmpty()) {
            defaults.visible
        } else {
            storedVisible.mapNotNull(NavTab::fromName).toSet()
        }
        return NavConfig(order = order, visible = visible).sanitized()
    }

    /**
     * 「更多操作」配置。
     *
     * 存「被隐藏的项」而不是「可见的项」：以后往弹窗里加新菜单项时，
     * 老用户的存档里没有它 → 自然就是可见的，不需要再做一次"补齐"迁移。
     */
    private fun readMoreActions(prefs: Preferences): MoreActionsConfig {
        val defaults = MoreActionsConfig.Default
        val storedOrder = prefs[KEY_MORE_ACTIONS_ORDER]
        val order = if (storedOrder.isNullOrBlank()) {
            defaults.order
        } else {
            storedOrder.split(',').mapNotNull(MoreAction::fromName)
        }
        val storedHidden = prefs[KEY_MORE_ACTIONS_HIDDEN]
        val hidden = if (storedHidden.isNullOrBlank()) {
            emptySet()
        } else {
            storedHidden.split(',').mapNotNull(MoreAction::fromName).toSet()
        }
        val visible = MoreAction.entries.toSet() - hidden
        return MoreActionsConfig(order = order, visible = visible).sanitized()
    }

    private fun readQuickButtons(prefs: Preferences): QuickButtonConfig {
        val defaults = QuickButtonConfig.Default
        return QuickButtonConfig(
            enabled = prefs[KEY_QUICK_ENABLED] ?: defaults.enabled,
            left = QuickAction.fromName(prefs[KEY_QUICK_LEFT]) ?: defaults.left,
            right = QuickAction.fromName(prefs[KEY_QUICK_RIGHT]) ?: defaults.right
        ).sanitized()
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.settingsDataStore.edit { prefs -> block(prefs) }
    }

    companion object {
        @Volatile
        private var INSTANCE: SettingsRepository? = null

        private const val BOOT_PREFS_NAME = "rainmusic_boot"
        private const val KEY_BOOT_LANGUAGE = "language"
        private const val KEY_BOOT_DECLARED = "extra_permissions_declared"

        /**
         * 同步读语言偏好（T-LOD-01）：来自独立的小 SharedPreferences 文件，不碰 DataStore，
         * 可在 attachBaseContext 里直接调用。文件里没有（首次安装 / 旧版本升级）时回退到
         * `null`，由调用方再走异步的 DataStore 兜底。
         */
        fun syncLanguage(context: Context): AppLanguage? {
            val raw = context.applicationContext
                .getSharedPreferences(BOOT_PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_BOOT_LANGUAGE, null) ?: return null
            return AppLanguage.fromName(raw)
        }

        /**
         * 补写语言镜像（T-LOD-01 第二轮核验缺口）：
         * `onCreate` 的异步兜底发现 DataStore 里有非系统语言、而镜像缺失（升级前用户）时，
         * 先把值写进小文件，这样下一次冷启动 `attachBaseContext` 就能同步命中，不再先按系统语言出首帧。
         * 不等 `apply()` 落盘——它会在 `recreate()` 重建 Activity 前落盘（主线程排队）。
         */
        fun writeSyncLanguage(context: Context, language: AppLanguage) {
            context.applicationContext
                .getSharedPreferences(BOOT_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_BOOT_LANGUAGE, language.name)
                .apply()
        }

        /**
         * 同步读「声明页是否走过」（T-LOD-08）：首帧直接拿确定值，不再先渲染 null 外壳再切换。
         * `null` = 小文件里没有（首次安装或升级前已声明过，需异步兜底）。
         */
        fun syncDeclared(context: Context): Boolean? {
            val p = context.applicationContext
                .getSharedPreferences(BOOT_PREFS_NAME, Context.MODE_PRIVATE)
            if (!p.contains(KEY_BOOT_DECLARED)) return null
            return p.getBoolean(KEY_BOOT_DECLARED, false)
        }

        /**
         * 直接读 DataStore 里存的语言（T-LOD-01 兜底）。
         *
         * **不能**用 `get(context).state.first()`：`state` 是
         * `stateIn(scope, Eagerly, initialValue = SettingsUiState())`，`first()` 会立刻
         * 返回那个初值（`language = SYSTEM`），DataStore 还没读完就已经被当成"用户选的是跟随系统"——
         * 兜底判断于是永远落空。这里绕开共享 Flow，直接等一次 `data.first()`。
         *
         * 返回 `null` = 这个键根本不存在（全新安装，用户从没选过语言）。
         */
        suspend fun readStoredLanguage(context: Context): AppLanguage? {
            val prefs = context.applicationContext.settingsDataStore.data.first()
            val raw = prefs[KEY_LANGUAGE] ?: return null
            return AppLanguage.fromName(raw)
        }

        /** 进程级单例（首次调用时创建） */
        fun get(context: Context): SettingsRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: SettingsRepository(context.applicationContext).also { INSTANCE = it }
            }

        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_LANGUAGE = stringPreferencesKey("language")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_SORT_MODE = stringPreferencesKey("sort_mode")
        private val KEY_SORT_DESCENDING = booleanPreferencesKey("sort_descending")
        private val KEY_CUSTOM_ORDER = stringPreferencesKey("custom_order")
        private val KEY_CUSTOM_ORDER_SET = stringSetPreferencesKey("custom_order_set")
        private val KEY_CUSTOM_ORDER_ORDER = stringPreferencesKey("custom_order_order")
        private val KEY_MORE_ACTIONS_ORDER = stringPreferencesKey("more_actions_order")
        private val KEY_MORE_ACTIONS_HIDDEN = stringPreferencesKey("more_actions_hidden")
        private val KEY_DISABLED_NOTICE = booleanPreferencesKey("disabled_notice_shown")
        private val KEY_QUICK_ENABLED = booleanPreferencesKey("quick_buttons_enabled")
        private val KEY_QUICK_LEFT = stringPreferencesKey("quick_button_left")
        private val KEY_QUICK_RIGHT = stringPreferencesKey("quick_button_right")
        private val KEY_SHORTCUTS_ENABLED = booleanPreferencesKey("shortcuts_enabled")
        private val KEY_SHORTCUTS_ORDER = stringPreferencesKey("shortcuts_order")
        private val KEY_APPEARANCE_THEME = longPreferencesKey("appearance_theme_color")
        private val KEY_APPEARANCE_UNCOVERED = longPreferencesKey("appearance_uncovered_color")
        private val KEY_APPEARANCE_COVERED = longPreferencesKey("appearance_covered_color")
        private val KEY_APPEARANCE_STROKE_ENABLED =
            booleanPreferencesKey("appearance_stroke_enabled")
        private val KEY_APPEARANCE_STROKE_COLOR = longPreferencesKey("appearance_stroke_color")
        private val KEY_APPEARANCE_STROKE_ALPHA = floatPreferencesKey("appearance_stroke_alpha")
        private val KEY_NETWORK_ALLOWED = booleanPreferencesKey("network_allowed")
        private val KEY_ALL_FILES_REQUESTED = booleanPreferencesKey("all_files_requested")
        private val KEY_NOTIFICATION_ALLOWED = booleanPreferencesKey("notification_allowed")
        private val KEY_MOTION_ALLOWED = booleanPreferencesKey("motion_allowed")
        private val KEY_EXTRA_DECLARED = booleanPreferencesKey("extra_permissions_declared")
        private val KEY_NAV_ORDER = stringPreferencesKey("nav_order")
        private val KEY_NAV_VISIBLE = stringSetPreferencesKey("nav_visible")
        private val KEY_PLAY_MODE = stringPreferencesKey("play_mode")
        private val KEY_AUDIO_REPLAY_GAIN = booleanPreferencesKey("audio_replay_gain")
        private val KEY_AUDIO_OUTPUT_FORMAT = stringPreferencesKey("audio_output_format")
        private val KEY_AUDIO_SAMPLE_RATE = stringPreferencesKey("audio_sample_rate")
        private val KEY_AUDIO_FADE_PAUSE = booleanPreferencesKey("audio_fade_pause")
        private val KEY_AUDIO_FADE_TRACK = booleanPreferencesKey("audio_fade_track")
        private val KEY_MEDIA_USE_STORE = booleanPreferencesKey("media_use_store")
        private val KEY_MEDIA_IGNORE_SHORT = booleanPreferencesKey("media_ignore_short")
        private val KEY_MEDIA_FOLDERS = stringPreferencesKey("media_custom_folders")
        private val KEY_VISUAL_ANIMATION = stringPreferencesKey("visual_animation_level")
        private val KEY_VISUAL_MATERIAL = stringPreferencesKey("visual_material_level")

        /** 手势 → 存储键，一次性建好，避免每次读盘都新建 Key 对象 */
        private val GESTURE_KEYS: Map<GestureId, Preferences.Key<String>> =
            GestureId.entries.associateWith { stringPreferencesKey("gesture_${it.storageKey}") }
    }
}
