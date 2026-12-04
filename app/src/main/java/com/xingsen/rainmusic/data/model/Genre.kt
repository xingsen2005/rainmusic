package com.xingsen.rainmusic.data.model

/**
 * 流派领域模型。
 *
 * [songCount] 是 MediaStore 侧的成员数，可能与当前可见歌曲数不一致
 * （隐藏歌曲、扫描过滤都会减少实际可播放数量），列表页展示的是它，
 * 详情页则以交集结果为准。
 */
data class Genre(
    val id: Long,
    val name: String,
    val songCount: Int,
    val sortKey: String,
    val initial: String
)
