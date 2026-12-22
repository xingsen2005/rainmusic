package com.xingsen.rainmusic.ui.common

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xingsen.rainmusic.data.model.Song

/**
 * 自定义排序的拖拽重排状态。
 *
 * 原先每换一格就整体替换一份 `List<Long>` id 表 → `sorted` 的 remember key 变化 →
 * 全表重建 + `itemsIndexed` 拿到全新列表比对全部 key，拖拽时整表顿挫。
 *
 * 这里把"槽位表"与"条目"分开，并用不可变的 [StableIntList] 作为槽位键：
 *  - Lazy 列表的 `key = { slots[index] }`：普通 `Map`/`List` 下标查表不是 Compose 快照读，
 *    不会让 content lambda 失效；`items` 里的歌曲引用不变（只有被移动的两首换 `rowTag`），
 *    因此拖一格只重排两个 key —— 既不做全表重建，也不会让整屏行重组。
 *  - 语义与原先的 `ids: List<Long>` 完全等价：`orderedBy(displaySongs, ids)` 把 id 映射回歌曲、
 *    表里没有的歌按扫描顺序追加到末尾。槽位键用 `id.hashCode()`，新加入的歌以自身 id 补位。
 */
@Stable
class SongDragState(initial: List<Song>) {

    private var source: List<Song> by mutableStateOf(initial)
    private var slotsState: StableIntList by mutableStateOf(StableIntList.EMPTY)
    private var itemsState: List<Song> by mutableStateOf(emptyList())
    private var tagStamp = 0

    /** 当前槽位键（每格一个 Int，与 [items] 等长；喂给 Lazy 列表的 key） */
    val slots: StableIntList get() = slotsState

    /** 按槽位顺序映射出的歌曲 */
    val items: List<Song> get() = itemsState

    /** 外部（扫描结果 / 取消隐藏 / 切列表）替换了歌曲源 */
    fun updateSource(songs: List<Song>) {
        if (songs === source) return
        if (songs == source && itemsState.size == slotsState.size) {
            source = songs
            return
        }
        source = songs
        rebuild(slotsState)
    }

    /**
     * 用一张落盘的 id 顺序表重置槽位。
     * [ids] 为空表示"没有自定义顺序"，等同于源列表的扫描顺序。
     */
    fun resetToIds(ids: List<Long>) {
        if (ids.isEmpty()) {
            slotsState = StableIntList.EMPTY
            itemsState = source
            return
        }
        val byId = source.associateBy { it.id }
        val restored = ids.mapNotNull { byId[it] }
        val taken = restored.mapTo(HashSet()) { it.id }
        val all = restored + source.filterNot { it.id in taken }
        slotsState = StableIntList.of(IntArray(all.size) { keyOf(all[it]) })
        itemsState = all
    }

    /** 当前槽位对应的 id 顺序（落盘用） */
    fun currentIds(): List<Long> = itemsState.map { it.id }

    /**
     * 把槽位 [from] 换到 [to]（[from] 与 [to] 之间的条目顺移，等价于原来的 moveItem）。
     * 只重排列表里的 key，并给换过位置的歌曲换 `rowTag`，其余歌曲引用不变。
     */
    fun move(from: Int, to: Int) {
        if (from == to) return
        val items = itemsState
        if (from !in items.indices || to !in items.indices) return
        val slots = slotsState.toIntArray()
        val newItems = items.toMutableList()
        val lo = minOf(from, to)
        val hi = maxOf(from, to)
        // 区间内的歌都换一次 rowTag（引用变 → SongRow 参数比较为 false → 只有这几行重组）
        for (i in lo..hi) newItems[i] = newItems[i].copy(rowTag = ++tagStamp)
        val movedSong = newItems.removeAt(from)
        newItems.add(to, movedSong)
        // 槽位键同样顺移，与新的歌曲位置一一对应
        val keySlice = slots.copyOfRange(lo, hi + 1)
        if (from < to) {
            slots[from] = keySlice[0]
            for (i in from + 1..to) slots[i] = keySlice[i - from]
        } else {
            for (i in to until from) slots[i] = keySlice[i - to + 1]
            slots[from] = keySlice[keySlice.size - 1]
        }
        slotsState = StableIntList.of(slots)
        itemsState = newItems
    }

    private fun rebuild(slots: StableIntList) {
        if (slots.isEmpty()) {
            itemsState = source
            return
        }
        val byId = source.associateBy { it.id }
        val slotOf = HashMap<Int, Int>(slots.size * 2)
        for (i in 0 until slots.size) slotOf.putIfAbsent(slots[i], i)
        val placed = arrayOfNulls<Song>(slots.size)
        val taken = HashSet<Long>()
        val rest = ArrayList<Song>()
        for (s in source) {
            val slot = slotOf[keyOf(s)]
            if (slot != null && placed[slot] == null && taken.add(s.id)) {
                placed[slot] = s
            } else {
                rest += s
            }
        }
        val result = ArrayList<Song>(source.size)
        val keys = IntArray(source.size)
        var n = 0
        for (i in slots.indices) {
            placed[i]?.let {
                result += it
                keys[n++] = slots[i]
            }
        }
        for (s in rest) {
            result += s
            keys[n++] = keyOf(s)
        }
        slotsState = StableIntList.of(keys)
        itemsState = result
    }

    private companion object {
        /** 槽位键 = 歌曲 id 的低 32 位（曲库规模远小于 2^31，不会碰撞） */
        fun keyOf(song: Song): Int = song.id.hashCode()
    }
}
