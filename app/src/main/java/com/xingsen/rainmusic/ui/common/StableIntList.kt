package com.xingsen.rainmusic.ui.common

import androidx.compose.runtime.Immutable

/**
 * 不可变、带稳定 equals 的整型列表。
 *
 * Compose 的强跳过模式要求参数"稳定"：普通的 `MutableList<Int>` / `ArrayList<Int>` 被当作
 * 不稳定类型，凡是接收它的 Composable 都无法跳过。这里用 `@Immutable` 包装一个只读的 IntArray，
 * equals/hashCode 按内容比较，供 [Song] 的投影与拖拽重排列表传递。
 */
@Immutable
class StableIntList
private constructor(
    private val values: IntArray,
    private val hashCodeCache: Int
) : AbstractList<Int>(), RandomAccess {

    override val size: Int get() = values.size

    override fun get(index: Int): Int = values[index]

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is List<*>) return false
        if (other.size != size) return false
        for (i in 0 until size) {
            if (values[i] != other[i]) return false
        }
        return true
    }

    override fun hashCode(): Int = hashCodeCache

    companion object {
        val EMPTY = StableIntList(IntArray(0), 1)

        fun of(source: IntArray): StableIntList =
            if (source.isEmpty()) EMPTY else StableIntList(source.copyOf(), source.contentHashCode())

        fun ofList(source: List<Int>): StableIntList {
            if (source.isEmpty()) return EMPTY
            val arr = IntArray(source.size) { source[it] }
            return StableIntList(arr, arr.contentHashCode())
        }
    }
}
