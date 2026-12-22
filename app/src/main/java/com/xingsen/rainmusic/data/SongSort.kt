package com.xingsen.rainmusic.data

import com.xingsen.rainmusic.data.model.Song

/**
 * 歌曲列表的排序比较器。
 *
 * 从 `SongListScreen` 的私有实现移到这里，供 ViewModel 的排序结果缓存复用：
 * Tab 切换会销毁页面组合，排序留在组合期就意味着每切回来一次都要重排 631 首。
 *
 * 口径与原先逐项一致：
 * - 名称类字段中文与英文混排 A-Z，其它语言收在末尾 `#` 段；
 * - `descending` 只翻段内顺序，段顺序恒为升序；
 * - 标题 / 专辑 / 艺术家优先读扫描期算好的 `Song.sortKey`，避免逐字符转拼音。
 */
fun SortMode.songComparator(
    descending: Boolean,
    playCounts: Map<Long, Int>
): Comparator<Song> {
    // 名称类字段：中文与英文混排成一段 A-Z（中文走拼音键），其它语言收在末尾的 # 段。
    // 段顺序恒为升序，descending 只翻段内——否则 # 段会在降序时被顶到最前面。
    fun byName(nameOf: (Song) -> String): Comparator<Song> {
        val tier = compareBy<Song> { SortKeyUtil.tierOf(nameOf(it)).ordinal }
        return if (descending) {
            tier.thenByDescending { SortKeyUtil.secondaryKey(nameOf(it)) }
        } else {
            tier.thenBy { SortKeyUtil.secondaryKey(nameOf(it)) }
        }
    }

    // 与 byName 等价，但段内键直接读扫描期算好的 Song.sortKey，避免比较器里逐字符转拼音：
    //   • 标题：Song.sortKey 就是 sortKey(title)
    //   • 专辑/艺术家：名称为空时会兜底成"未知专辑/未知艺术家"，兜底名不在扫描期算过，
    //     这两处走原算法（SortKeyUtil.secondaryKey）一次；非空时 displayAlbum == album、
    //     displayArtist == artist，与 Song.sortKey 天然对齐。
    fun byNameFast(
        nameOf: (Song) -> String,
        keyOf: (Song) -> String
    ): Comparator<Song> {
        val tier = compareBy<Song> { SortKeyUtil.tierOf(nameOf(it)).ordinal }
        return if (descending) {
            tier.thenByDescending { SortKeyUtil.secondaryKeyFrom(keyOf(it), nameOf(it)) }
        } else {
            tier.thenBy { SortKeyUtil.secondaryKeyFrom(keyOf(it), nameOf(it)) }
        }
    }

    fun byValue(value: (Song) -> Long): Comparator<Song> =
        if (descending) compareByDescending(value) else compareBy(value)

    return when (this) {
        SortMode.TITLE -> byNameFast({ it.title }, { it.sortKey })
            .thenBy { it.title.lowercase() }
        SortMode.ALBUM -> byNameFast(
            { it.displayAlbum },
            {
                if (it.album.isBlank()) {
                    SortKeyUtil.secondaryKey(Song.UNKNOWN_ALBUM)
                } else {
                    SortKeyUtil.secondaryKeyFrom(it.sortKey, it.album)
                }
            }
        )
            .thenBy { it.track }
            .thenBy { it.sortKey.lowercase() }
        SortMode.ARTIST -> byNameFast(
            { it.displayArtist },
            {
                if (it.artist.isBlank()) {
                    SortKeyUtil.secondaryKey(Song.UNKNOWN_ARTIST)
                } else {
                    SortKeyUtil.secondaryKeyFrom(it.sortKey, it.artist)
                }
            }
        )
            .thenBy { it.displayAlbum.lowercase() }
            .thenBy { it.track }
            .thenBy { it.sortKey.lowercase() }
        SortMode.DATE_ADDED -> byValue { it.dateAddedSec }
        SortMode.FILE_SIZE -> byValue { it.sizeBytes }
        SortMode.DURATION -> byValue { it.durationMs }
        // 从没播过的按 0 排：升序时它们在最前，降序时在最后（"最常听的"排最前）
        SortMode.PLAY_COUNT -> byValue { (playCounts[it.id] ?: 0).toLong() }
        // 自定义顺序不经过比较器：ViewModel 的排序缓存与页面都会单独处理 CUSTOM。
        // 这里给一个"按 id 升序"的兜底只是为了 when 穷尽，保证结果确定。
        SortMode.CUSTOM -> compareBy { it.id }
    }
}
