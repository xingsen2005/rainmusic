package com.xingsen.rainmusic.data

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 永久删除歌曲文件。
 *
 * 两个来源的删除路径完全不同，不能合并成一句 `resolver.delete`：
 *
 * - **MediaStore 行**：Android 11 起必须走 `MediaStore.createDeleteRequest`，由系统弹窗让用户确认。
 *   应用自己 `delete` 会抛 `RecoverableSecurityException`——这是有意的设计，防止应用偷偷删掉用户的音乐。
 *   Android 10 没有 `createDeleteRequest`，只能直删，被拒时同样要靠 `RecoverableSecurityException`
 *   里带的 `IntentSender` 申请授权。Android 9 及以下直删即可（需 WRITE_EXTERNAL_STORAGE）。
 * - **SAF 文档**：我们持有用户授权并持久化的 tree 权限，`DocumentsContract.deleteDocument` 直接生效，
 *   系统不会二次确认——用户授权整个目录那一刻已经确认过了。
 *
 * 判断依据是 `SyntheticId`：合成 ID 只可能来自 SAF 扫描，天然区分两个来源，
 * 不需要再存一个 "source" 字段。
 */
class SongDeleter(context: Context) {

    private val resolver = context.applicationContext.contentResolver

    sealed interface Result {
        /** 文件已经删掉了（SAF 直删，或 Android 9 及以下直删成功） */
        data object Done : Result

        /** 需要系统弹窗确认：调用方拿 intentSender 起一个 Activity 等结果 */
        data class NeedsConsent(val intentSender: IntentSender) : Result

        /** 删除失败（无权限、文件已被别处删掉、ROM 拒绝） */
        data object Failed : Result
    }

    suspend fun delete(song: Song): Result = withContext(Dispatchers.IO) {
        if (SyntheticId.isSynthetic(song.id)) deleteDocument(song) else deleteMediaRow(song)
    }

    private fun deleteDocument(song: Song): Result = try {
        if (DocumentsContract.deleteDocument(resolver, song.uri)) Result.Done else Result.Failed
    } catch (e: Exception) {
        // 授权被用户撤销、目录被移除、或 provider 不支持删除，都走这里
        Log.w(TAG, "delete document failed: ${song.uri}", e)
        Result.Failed
    }

    private fun deleteMediaRow(song: Song): Result = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // intentSender 必须由 Activity 启动，ContentResolver 自己弹不出系统确认框
            Result.NeedsConsent(MediaStore.createDeleteRequest(resolver, listOf(song.uri)).intentSender)
        } else {
            if (resolver.delete(song.uri, null, null) > 0) Result.Done else Result.Failed
        }
    } catch (e: Exception) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
            Result.NeedsConsent(e.userAction.actionIntent.intentSender)
        } else {
            Log.w(TAG, "delete media row failed: ${song.uri}", e)
            Result.Failed
        }
    }

    private companion object {
        const val TAG = "RainMusicDelete"
    }
}
