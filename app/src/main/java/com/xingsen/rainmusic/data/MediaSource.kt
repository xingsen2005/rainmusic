package com.xingsen.rainmusic.data

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * 自定义音乐文件夹（用户经 SAF 授权的目录）。
 *
 * 只保存 tree Uri 而不保存真实路径去读文件：Android 10+ 分区存储下裸路径读不到别人的目录，
 * 必须靠 [treeUri] 与持久化授权。`path` 纯粹是给人看的参考（原型里的一行灰色副标题），
 * 不参与任何文件访问。
 */
data class CustomFolder(
    /** SAF tree Uri 字符串，形如 `content://com.android.externalstorage.documents/tree/primary%3AQQMusic` */
    val treeUri: String,
    /** 目录显示名，如 `QQMusic` */
    val displayName: String,
    /** 人类可读路径，如 `/storage/emulated/0/QQMusic`；仅展示 */
    val path: String
) {
    /** 稳定标识，用于列表去重与拖拽排序的 key */
    val key: String get() = treeUri

    companion object {

        fun encode(folders: List<CustomFolder>): String {
            val array = JSONArray()
            folders.forEach { folder ->
                array.put(
                    JSONObject()
                        .put("treeUri", folder.treeUri)
                        .put("displayName", folder.displayName)
                        .put("path", folder.path)
                )
            }
            return array.toString()
        }

        /** 解析失败或字段缺失时跳过该项，不让一条脏数据把整张清单吞掉 */
        fun decode(raw: String?): List<CustomFolder> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val treeUri = item.optString("treeUri")
                        if (treeUri.isBlank()) continue
                        add(
                            CustomFolder(
                                treeUri = treeUri,
                                displayName = item.optString("displayName").ifBlank {
                                    displayNameOf(treeUri)
                                },
                                path = item.optString("path").ifBlank { readablePath(treeUri) }
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        /** 从 tree 文档 ID 推一个可读目录名，SAF 查询失败时兜底 */
        fun displayNameOf(treeUri: String): String {
            val docId = runCatching { android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(treeUri)) }
                .getOrNull()
                .orEmpty()
            return docId.substringAfterLast(':').substringAfterLast('/').ifBlank { docId }
        }

        /**
         * tree 文档 ID → 人类可读路径。
         *
         * `primary:Music/QQ` 是内部存储，`1A2B-3C4D:Music` 是外置 SD 卡。
         * 拿不到就退回文档 ID 本身——宁可显示得难看一点，也不要显示一个假路径。
         */
        fun readablePath(treeUri: String): String {
            val docId = runCatching { android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(treeUri)) }
                .getOrNull()
                ?: return treeUri
            val volume = docId.substringBefore(':', "")
            val relative = docId.substringAfter(':', "")
            if (volume.isEmpty()) return docId
            val root = if (volume.equals("primary", ignoreCase = true)) {
                "/storage/emulated/0"
            } else {
                "/storage/$volume"
            }
            return if (relative.isEmpty()) root else "$root/$relative"
        }
    }
}

/**
 * 媒体来源配置（DataStore 唯一事实源）。
 *
 * 两个开关是**并列的取数口径**，不是互斥关系：
 * - [useMediaStore] 关掉后只扫自定义文件夹，用于"系统媒体库里混进了大量语音/播客"的场景；
 * - [customFolders] 为空且 [useMediaStore] 也关掉时，媒体库就是空的——上层要给出明确引导，
 *   而不是显示一个"播放列表为空"这种看不出原因的空白页。
 */
data class MediaSourceConfig(
    val useMediaStore: Boolean = true,
    /** 原型上的「不扫描 30 秒以下的音频」，默认开：铃声、提示音、语音条都在这个门槛之下 */
    val ignoreShortAudio: Boolean = true,
    val customFolders: List<CustomFolder> = emptyList()
) {
    /** 是否还有任何可用的取数来源 */
    val hasAnySource: Boolean get() = useMediaStore || customFolders.isNotEmpty()

    /** 30 秒门槛；`ignoreShortAudio` 关闭时不生效 */
    val effectiveMinDurationMs: Long
        get() = if (ignoreShortAudio) MIN_DURATION_MS else 0L

    fun containsFolder(treeUri: String): Boolean =
        customFolders.any { it.treeUri == treeUri }

    fun withFolder(folder: CustomFolder): MediaSourceConfig =
        if (containsFolder(folder.treeUri)) this
        else copy(customFolders = customFolders + folder)

    fun withoutFolder(treeUri: String): MediaSourceConfig =
        copy(customFolders = customFolders.filterNot { it.treeUri == treeUri })

    fun withFolderOrder(folders: List<CustomFolder>): MediaSourceConfig =
        copy(customFolders = folders)

    companion object {
        val Default = MediaSourceConfig()

        /** 30 秒 */
        const val MIN_DURATION_MS = 30_000L
    }
}
