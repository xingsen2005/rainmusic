package com.xingsen.rainmusic.data.tag

/**
 * 「编辑元数据」表单提交的值。
 *
 * 空串表示**清除**该字段对应的标签帧：用户在标题框里按全删，语义就是"这首不要标题了"，
 * 让读取方回退到文件名，比强行写入一串空白更有意义。
 *
 * 只包含用户可改的字段。时长 / 比特率 / 采样率 / 位深 / 大小 / 格式都是编码决定的物理事实，
 * 改它们等于重编码音频，不在本功能范围内（这也是歌曲信息里那几行永远只读的原因）。
 */
data class TagValues(
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    /** 4 位年份；空串表示清除 */
    val year: String,
    val cover: CoverUpdate
)

/** 封面三种意图：不动 / 清除 / 换一张 */
sealed interface CoverUpdate {

    /** 用户没碰封面 —— 原 APIC / PICTURE 帧逐字节保留，避免"只改标题却顺手重压了封面" */
    data object Keep : CoverUpdate

    data object Clear : CoverUpdate

    /**
     * 换封面。图片在写入前已统一转成 JPEG 并压到合理尺寸：
     * 原图常常是 3000px 的 PNG（几 MB），直接塞进标签会把一首 8MB 的歌顶成 12MB。
     */
    data class Replace(
        val jpeg: ByteArray,
        val mime: String = "image/jpeg",
        val width: Int = 0,
        val height: Int = 0
    ) : CoverUpdate {
        override fun equals(other: Any?): Boolean = this === other
        override fun hashCode(): Int = System.identityHashCode(this)
    }
}

/** 写标签过程中的可预期失败：都带一句能给用户看的原因 */
class TagWriteException(val reason: String, cause: Throwable? = null) : Exception(reason, cause)
