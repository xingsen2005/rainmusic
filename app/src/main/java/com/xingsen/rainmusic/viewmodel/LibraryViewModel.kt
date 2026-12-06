package com.xingsen.rainmusic.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xingsen.rainmusic.data.GenreRepository
import com.xingsen.rainmusic.data.HiddenSongsRepository
import com.xingsen.rainmusic.data.MediaLibraryScanner
import com.xingsen.rainmusic.data.MediaSourceConfig
import com.xingsen.rainmusic.data.Playlist
import com.xingsen.rainmusic.data.PlaylistRepository
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.model.Album
import com.xingsen.rainmusic.data.model.Artist
import com.xingsen.rainmusic.data.model.Genre
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 音乐库 ViewModel：持有歌曲/专辑/艺术家/流派列表与各 Tab 滚动位置。
 *
 * 隐藏歌曲的过滤放在这一层而不是各个列表页：专辑与艺术家的分组是基于歌曲集合算出来的，
 * 如果只在「歌曲列表」里过滤，用户会看到一张专辑写着 10 首、点进去只有 8 首。
 * 所以 [allSongs] 保存扫描原集，[songs] 是过滤后的可见集，专辑/艺术家从可见集重新分组。
 */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = SettingsRepository(application)
    private val hiddenRepo = HiddenSongsRepository(application)
    private val genreRepo = GenreRepository(application)
    private val playlistRepo = PlaylistRepository(application)
    private val scanner = MediaLibraryScanner(application)
    private val mediaStore = scanner

    /** 扫描中状态：设置页要在扫描期间禁用按钮，列表页要显示进度 */
    data class ScanState(
        val running: Boolean = false,
        val scanned: Int = 0,
        val total: Int = 0,
        val found: Int = 0,
        /**
         * 是否至少完成过一次扫描。
         *
         * 没有它就分不清"还没扫"和"扫完了确实没有歌"：两者都是 songs 为空，
         * 列表页会在启动那一瞬间先闪一下「没有找到本地音乐」再变出列表。
         */
        val completed: Boolean = false
    )

    private val _scanState = MutableStateFlow(ScanState())
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    /**
     * 当前媒体来源配置。
     *
     * 列表页要靠它区分两种"空"：没有权限 / 没有音频，还是用户自己把来源全关了。
     * 后者继续提示"请确认已授予媒体权限"等于在误导——权限好好的，是用户主动关的。
     */
    private val _mediaSource = MutableStateFlow(MediaSourceConfig.Default)
    val mediaSource: StateFlow<MediaSourceConfig> = _mediaSource.asStateFlow()

    /** 串行化扫描：配置变化自动重扫与用户手动「扫描全部音乐」可能同时发生 */
    private val scanMutex = Mutex()
    private var autoScanJob: Job? = null
    private var coverJob: Job? = null

    /** 上一次扫描用的配置；与当前配置相同时跳过重复扫描 */
    private var lastScannedConfig: MediaSourceConfig? = null
    private var hasScanned = false

    /** 专辑封面表（albumId → Uri 或 null），扫描时解析一次，列表行与专辑页共用 */
    private val _covers = MutableStateFlow<Map<Long, Uri?>>(emptyMap())
    val covers: StateFlow<Map<Long, Uri?>> = _covers.asStateFlow()

    /** 扫描原集（含隐藏歌曲）—— 隐藏歌曲页需要它才能展示"被隐藏了什么" */
    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())
    val allSongs: StateFlow<List<Song>> = _allSongs.asStateFlow()

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    /** 用户自建列表（不含默认列表——默认列表就是全部可见歌曲） */
    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    /**
     * 列表页当前选中的列表 id。只存在内存里：这是浏览态而不是偏好，
     * 冷启动回到"默认列表"符合直觉，也省一个设置键。
     */
    private val _selectedPlaylistId = MutableStateFlow(Playlist.DEFAULT_ID)
    val selectedPlaylistId: StateFlow<String> = _selectedPlaylistId.asStateFlow()

    /**
     * 每个列表的「随机顺序」：listId → 用户洗出来的歌曲 id 序列。
     *
     * 为什么不能在 `SongListScreen` 里 `remember`：切换 Tab 会销毁组合，
     * 洗出来的顺序一离开列表页就丢了——而用户点随机之后往往正是要切走再切回来。
     *
     * 只存 id 序列而不是存 Song：媒体库重扫后 Song 对象会换新，
     * 存 id 才能按当前数据重建，且被删掉的歌自然消失（`mapNotNull`）。
     */
    private val _shuffleOrders = MutableStateFlow<Map<String, List<Long>>>(emptyMap())
    val shuffleOrders: StateFlow<Map<String, List<Long>>> = _shuffleOrders.asStateFlow()

    /**
     * 当前列表要显示的歌曲（列表页专用）。
     *
     * 与 [songs] 分开：专辑详情、流派、搜索、统计页都以"全部可见歌曲"为准，
     * 把列表筛选做进 [songs] 会让这些页面跟着当前选中的列表变，属于明确的功能错误。
     * 自建列表按用户添加顺序展示，不按标题排序——顺序本身就是用户表达的一部分。
     */
    val displaySongs: StateFlow<List<Song>> =
        combine(_songs, _playlists, _selectedPlaylistId) { songs, lists, selected ->
            if (selected == Playlist.DEFAULT_ID) {
                songs
            } else {
                val playlist = lists.firstOrNull { it.id == selected }
                if (playlist == null) songs else {
                    val byId = songs.associateBy { it.id }
                    playlist.songIds.mapNotNull { byId[it] }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _albums = MutableStateFlow<List<Album>>(emptyList())
    val albums: StateFlow<List<Album>> = _albums.asStateFlow()

    private val _artists = MutableStateFlow<List<Artist>>(emptyList())
    val artists: StateFlow<List<Artist>> = _artists.asStateFlow()

    private val _genres = MutableStateFlow<List<Genre>>(emptyList())
    val genres: StateFlow<List<Genre>> = _genres.asStateFlow()

    private val _hiddenIds = MutableStateFlow<Set<Long>>(emptySet())
    val hiddenIds: StateFlow<Set<Long>> = _hiddenIds.asStateFlow()

    /** 各 Tab 的滚动位置（firstVisibleItemIndex, firstVisibleItemScrollOffset） */
    private val _scrollPositions = MutableStateFlow<Map<String, Pair<Int, Int>>>(emptyMap())
    val scrollPositions: StateFlow<Map<String, Pair<Int, Int>>> = _scrollPositions.asStateFlow()

    /** 搜索词（配置变化后保留） */
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    init {
        // 隐藏集合一变就重算三张表。不能只依赖 loadLibrary：在隐藏页恢复一首歌后，
        // 用户会立刻返回歌曲列表，等下次全量扫描才更新等于"点了没反应"
        viewModelScope.launch {
            hiddenRepo.hiddenIds.collect { ids ->
                _hiddenIds.value = ids
                rebuild()
            }
        }

        // 媒体来源配置一改就重扫：用户在设置页勾掉「使用 Android 媒体库」，
        // 回到列表必须立刻看到变化，而不是等下次冷启动。
        // distinctUntilChanged 是必需的——settings.state 里任何一项（主题色、语言…）变化
        // 都会让整个 state 重新发射，不过滤就会"改个颜色触发一次全库扫描"。
        viewModelScope.launch {
            settings.state
                .map { it.mediaSource }
                .distinctUntilChanged()
                .collect { config ->
                    _mediaSource.value = config
                    autoScanJob = launchScan(config)
                }
        }

        // 自建列表变化要立刻反映到列表页。顺带处理"当前选中的列表被移除"——
        // 不回到默认列表的话，页面会停在一个已经不存在的列表上，标题与内容都失真
        viewModelScope.launch {
            playlistRepo.playlists.collect { list ->
                _playlists.value = list
                val selected = _selectedPlaylistId.value
                if (selected != Playlist.DEFAULT_ID && list.none { it.id == selected }) {
                    _selectedPlaylistId.value = Playlist.DEFAULT_ID
                }
            }
        }
    }

    /**
     * 外部（首次组合、授权返回后）触发的扫描入口。
     *
     * [force] 为 true 时忽略"同配置已扫过"的短路——首次运行就是靠它补救：
     * 权限对话框弹出前的第一次扫描必然扫空，用户点"允许"后必须强制重扫一次。
     */
    fun loadLibrary(force: Boolean = false) {
        viewModelScope.launch {
            doScan(settings.state.first().mediaSource, force = force)
        }
    }

    /**
     * 手动「扫描全部音乐」。挂起直到扫完，返回最终歌曲数，供调用方 Toast 汇报。
     */
    suspend fun rescanNow(): Int {
        autoScanJob?.cancel()
        val config = settings.state.first().mediaSource
        return doScan(config, force = true)
    }

    private fun launchScan(config: MediaSourceConfig): Job =
        viewModelScope.launch { doScan(config, force = false) }

    private suspend fun doScan(config: MediaSourceConfig, force: Boolean): Int = scanMutex.withLock {
        // init 里的配置监听与 Activity 的 loadLibrary 会几乎同时发起第一次扫描，
        // 靠这个判断把重复那次吃掉——否则冷启动要白扫两遍全库
        if (!force && hasScanned && config == lastScannedConfig) {
            return@withLock _allSongs.value.size
        }
        lastScannedConfig = config
        _scanState.value = ScanState(running = true)
        val merged = scanner.scan(config) { progress ->
            _scanState.value = ScanState(
                running = true,
                scanned = progress.scanned,
                total = progress.total,
                found = progress.found
            )
        }

        // 没有音频权限时这次扫描的结果不可信（MediaStore 部分是空的，但自定义文件夹照扫），
        // 不能记成"已扫过"，否则授权之后没有任何东西会再触发扫描
        val permissionOk = !config.useMediaStore || scanner.hasAudioPermission()

        _allSongs.value = merged
        rebuild()
        _genres.value = genreRepo.scanGenres()
        hasScanned = permissionOk
        _scanState.value = ScanState(running = false, found = merged.size, completed = true)
        refreshCoversAsync(merged)
        merged.size
    }

    /**
     * 封面在扫描之后单独解析，不挡扫描完成。
     *
     * 系统封面表能命中的专辑，第一次 [rebuild] 就已经有图（groupAlbums 的兜底分支）；
     * 这里补的是"系统没抽封面"与"自定义文件夹里的歌"——需要逐个文件解内嵌图，
     * 几百首的自定义目录能拖到十几秒，放在扫描关键路径上会让"扫描完成"迟迟不出现。
     */
    private fun refreshCoversAsync(songs: List<Song>) {
        coverJob?.cancel()
        coverJob = viewModelScope.launch {
            val covers = scanner.resolveArtwork(songs)
            _covers.value = covers
            rebuild()
        }
    }

    /**
     * 文件已从设备上删掉：直接从内存清单里摘掉这一首，不重新扫描整库。
     *
     * 重扫最稳，但代价是把整库（几百到上千首）再走一遍，而这一步只是"确认一个 id 不在了"。
     * 代价是自建列表里会留下一个指向已删歌曲的 id——`displaySongs` 按现有歌曲 id 反查，
     * 查不到就跳过，界面上不会出现空行，等下次真实扫描时自然清掉。
     */
    fun removeSongLocally(songId: Long) {
        _allSongs.value = _allSongs.value.filterNot { it.id == songId }
        rebuild()
    }

    /** 用当前隐藏集合把扫描原集重算成三张可见表 */
    private fun rebuild() {        val hidden = _hiddenIds.value
        val visible = _allSongs.value.filter { it.id !in hidden }
        _songs.value = visible
        val albums = mediaStore.groupAlbums(visible, _covers.value)
        _albums.value = albums
        _artists.value = mediaStore.groupArtists(visible, albums)
    }

    // ---------- 自建列表 ----------

    fun selectPlaylist(id: String) {
        _selectedPlaylistId.value = id
    }

    /**
     * 记下洗好的顺序（[songs] 是洗好后的列表，只存 id 序列）。
     *
     * 为什么存 id 不存 Song：媒体库重扫后 Song 对象会换新，存 id 才能按当前数据
     * 重建；被删掉的歌在读取侧 `mapNotNull` 掉，不会留空洞。
     */
    fun applyShuffle(listId: String, songs: List<Song>) {
        _shuffleOrders.value = _shuffleOrders.value + (listId to songs.map { it.id })
    }

    /** 清掉某个列表的随机顺序（用户改排序 / 恢复顺序时） */
    fun clearShuffle(listId: String) {
        if (_shuffleOrders.value.containsKey(listId)) {
            _shuffleOrders.value = _shuffleOrders.value - listId
        }
    }

    /** 某个列表当前的随机顺序（未洗过返回 null） */
    fun shuffleOrderFor(listId: String): List<Long>? = _shuffleOrders.value[listId]

    /** 当前选中的自建列表；默认列表返回 null（它没有对应记录） */
    fun currentPlaylist(): Playlist? =
        _playlists.value.firstOrNull { it.id == _selectedPlaylistId.value }

    /**
     * 新建列表并自动切过去——刚建完还留在原列表上，用户看不到自己刚做的事。
     * 返回 null 表示名称为空或重名。
     */
    suspend fun createPlaylist(name: String, select: Boolean = true): Playlist? =
        playlistRepo.create(name)?.also { if (select) _selectedPlaylistId.value = it.id }

    suspend fun removePlaylist(id: String) = playlistRepo.remove(id)

    /** true = 真的加进去了；false = 这首歌已经在列表里 */
    suspend fun addToPlaylist(playlistId: String, songId: Long): Boolean =
        playlistRepo.addSong(playlistId, songId)

    suspend fun removeFromPlaylist(playlistId: String, songId: Long) =
        playlistRepo.removeSong(playlistId, songId)

    /** 某流派下的歌曲。与可见集求交集，隐藏歌曲不会从这里漏出来 */
    suspend fun songsOfGenre(genreId: Long): List<Song> {        val ids = genreRepo.songIdsOf(genreId)
        return _songs.value.filter { it.id in ids }
    }

    /**
     * 各流派的播放次数合计（只统计当前可见歌曲）。
     *
     * 统计页专用：MediaStore 没有"流派播放次数"这种东西，只能把流派成员逐个取出来
     * 与播放次数表做加权求和。流派数量通常在几十个量级，一次算完缓存到页面状态里，
     * 不必每帧重算。
     */
    suspend fun genrePlayTotals(counts: Map<Long, Int>): List<Pair<Genre, Int>> {
        if (counts.isEmpty() || _genres.value.isEmpty()) return emptyList()
        val visible = _songs.value
        return _genres.value.mapNotNull { genre ->
            val ids = genreRepo.songIdsOf(genre.id)
            val total = visible.sumOf { song ->
                if (song.id in ids) counts[song.id] ?: 0 else 0
            }
            if (total > 0) genre to total else null
        }.sortedByDescending { it.second }
    }

    fun saveScrollPosition(tab: String, index: Int, offset: Int) {        _scrollPositions.value = _scrollPositions.value + (tab to (index to offset))
    }

    fun scrollPositionFor(tab: String): Pair<Int, Int> =
        _scrollPositions.value[tab] ?: (0 to 0)

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }
}
