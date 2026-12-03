package com.xingsen.rainmusic.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xingsen.rainmusic.data.MediaStoreRepository
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.model.Album
import com.xingsen.rainmusic.data.model.Artist
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 音乐库 ViewModel：持有歌曲/专辑/艺术家列表与各 Tab 滚动位置。
 *
 * 滚动位置存活配置变化（旋转/折叠）由 ViewModel 生命周期保证；
 * T04 的真实列表页直接读取 scrollPositions 恢复 LazyListState。
 */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val mediaStore = MediaStoreRepository(application)
    private val settings = SettingsRepository(application)

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    private val _albums = MutableStateFlow<List<Album>>(emptyList())
    val albums: StateFlow<List<Album>> = _albums.asStateFlow()

    private val _artists = MutableStateFlow<List<Artist>>(emptyList())
    val artists: StateFlow<List<Artist>> = _artists.asStateFlow()

    /** 各 Tab 的滚动位置（firstVisibleItemIndex, firstVisibleItemScrollOffset） */
    private val _scrollPositions = MutableStateFlow<Map<String, Pair<Int, Int>>>(emptyMap())
    val scrollPositions: StateFlow<Map<String, Pair<Int, Int>>> = _scrollPositions.asStateFlow()

    /** 搜索词（配置变化后保留） */
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun loadLibrary() {
        viewModelScope.launch {
            val songs = mediaStore.scanSongs()
            _songs.value = songs
            _albums.value = mediaStore.groupAlbums(songs)
            _artists.value = mediaStore.groupArtists(songs, _albums.value)
        }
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
