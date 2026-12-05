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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class SortMode { TITLE_ASC, ALBUM, ARTIST, DATE_ADDED }

/** 设置状态唯一事实源（DataStore Preferences） */
data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val dynamicColor: Boolean = false,
    val listSortMode: SortMode = SortMode.TITLE_ASC,
    val disabledEntryNoticeShown: Boolean = false,
    val quickButtons: QuickButtonConfig = QuickButtonConfig.Default,
    val shortcuts: ShortcutConfig = ShortcutConfig.Default,
    val appearance: LyricAppearance = LyricAppearance.Default,
    val nav: NavConfig = NavConfig.Default,
    val audio: AudioConfig = AudioConfig.Default,
    val mediaSource: MediaSourceConfig = MediaSourceConfig.Default
)

class SettingsRepository(private val context: Context) {

    val state: Flow<SettingsUiState> = context.settingsDataStore.data.map { prefs ->
        SettingsUiState(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[KEY_THEME_MODE] ?: ThemeMode.SYSTEM.name)
            }.getOrDefault(ThemeMode.SYSTEM),
            language = AppLanguage.fromName(prefs[KEY_LANGUAGE]),
            dynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: false,
            listSortMode = runCatching {
                SortMode.valueOf(prefs[KEY_SORT_MODE] ?: SortMode.TITLE_ASC.name)
            }.getOrDefault(SortMode.TITLE_ASC),
            disabledEntryNoticeShown = prefs[KEY_DISABLED_NOTICE] ?: false,
            quickButtons = readQuickButtons(prefs),
            shortcuts = readShortcuts(prefs),
            appearance = readAppearance(prefs),
            nav = readNav(prefs),
            audio = readAudio(prefs),
            mediaSource = readMediaSource(prefs)
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[KEY_THEME_MODE] = mode.name }
    suspend fun setLanguage(language: AppLanguage) = edit { it[KEY_LANGUAGE] = language.name }
    suspend fun setDynamicColor(enabled: Boolean) = edit { it[KEY_DYNAMIC_COLOR] = enabled }
    suspend fun setSortMode(mode: SortMode) = edit { it[KEY_SORT_MODE] = mode.name }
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

    /** 手势绑定（11 项，缺省值来自原型）。单独暴露成 Flow，避免手势改动触发整页重组 */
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
        val staleFolders = state.first().mediaSource.customFolders
        edit { prefs ->
            prefs.remove(KEY_THEME_MODE)
            prefs.remove(KEY_LANGUAGE)
            prefs.remove(KEY_DYNAMIC_COLOR)
            prefs.remove(KEY_SORT_MODE)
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
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_LANGUAGE = stringPreferencesKey("language")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_SORT_MODE = stringPreferencesKey("sort_mode")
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

        /** 手势 → 存储键，一次性建好，避免每次读盘都新建 Key 对象 */
        private val GESTURE_KEYS: Map<GestureId, Preferences.Key<String>> =
            GestureId.entries.associateWith { stringPreferencesKey("gesture_${it.storageKey}") }
    }
}
