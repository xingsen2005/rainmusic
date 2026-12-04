package com.xingsen.rainmusic.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xingsen.rainmusic.data.GenreRepository
import com.xingsen.rainmusic.data.HiddenSongsRepository
import com.xingsen.rainmusic.data.MediaStoreRepository
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.model.Album
import com.xingsen.rainmusic.data.model.Artist
import com.xingsen.rainmusic.data.model.Genre
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 音乐库 ViewModel：持有歌曲/专辑/艺术家/流派列表与各 Tab 滚动位置。
 *
 * 隐藏歌曲的过滤放在这一层而不是各个列表页：专辑与艺术家的分组是基于歌曲集合算出来的，
 * 如果只在「歌曲列表」里过滤，用户会看到一张专辑写着 10 首、点进去只有 8 首。
 * 所以 [allSongs] 保存扫描原集，[songs] 是过滤后的可见集，专辑/艺术家从可见集重新分组。
 */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val mediaStore = MediaStoreRepository(application)
    private val settings = SettingsRepository(application)
    private val hiddenRepo = HiddenSongsRepository(application)
    private val genreRepo = GenreRepository(application)

    /** MediaStore 扫描原集（含隐藏歌曲）—— 隐藏歌曲页需要它才能展示"被隐藏了什么" */
    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())
    val allSongs: StateFlow<List<Song>> = _allSongs.asStateFlow()

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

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
    }

    fun loadLibrary() {
        viewModelScope.launch {
            _allSongs.value = mediaStore.scanSongs()
            rebuild()
            _genres.value = genreRepo.scanGenres()
        }
    }

    /** 用当前隐藏集合把扫描原集重算成三张可见表 */
    private fun rebuild() {
        val hidden = _hiddenIds.value
        val visible = _allSongs.value.filter { it.id !in hidden }
        _songs.value = visible
        val albums = mediaStore.groupAlbums(visible)
        _albums.value = albums
        _artists.value = mediaStore.groupArtists(visible, albums)
    }

    /** 某流派下的歌曲。与可见集求交集，隐藏歌曲不会从这里漏出来 */
    suspend fun songsOfGenre(genreId: Long): List<Song> {
        val ids = genreRepo.songIdsOf(genreId)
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

    fun saveScrollPosition(tab: String, index: Int, offset: Int) {
        _scrollPositions.value = _scrollPositions.value + (tab to (index to offset))
    }

    fun scrollPositionFor(tab: String): Pair<Int, Int> =
        _scrollPositions.value[tab] ?: (0 to 0)

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }
}
