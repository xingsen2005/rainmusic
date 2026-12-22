package com.xingsen.rainmusic.ui.player

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.common.AppSnackbar
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.data.tag.CoverUpdate
import com.xingsen.rainmusic.data.tag.MetadataEditor
import com.xingsen.rainmusic.data.tag.TagValues
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AppButton
import com.xingsen.rainmusic.ui.common.AppButtonVariant
import com.xingsen.rainmusic.ui.common.pressScale
import com.xingsen.rainmusic.ui.common.sheetContentInset
import com.xingsen.rainmusic.ui.common.songCoverUri
import com.xingsen.rainmusic.ui.common.trackVerticalScroll
import com.xingsen.rainmusic.ui.theme.DividerColor
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.util.FileInfoReader
import com.xingsen.rainmusic.util.LocalizedDate
import com.xingsen.rainmusic.util.TimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「编辑元数据」表单。
 *
 * 语义边界写在界面上，而不是只写在文档里：**能改的是文字标签与封面，改不了的是编码事实**。
 * 时长/比特率/采样率/位深/大小/格式由音频数据本身决定，改它们等于重编码，所以放在
 * 底部的「只读区」里，并明确加一句说明——否则用户会在标题框旁边找"时长"输入框，找不到
 * 就以为是 bug。
 *
 * 视觉上移植了两个元素：
 * - **Lucian #025** 的浮动标签输入框：聚焦时边框由 1.5dp 变 2dp 并转为主色（这里用 M3 的
 *   focus 态描边代替，标签抬升动画由 M3 自身承担，语义一致）；
 * - **Lucian #432** 的虚线投放区：封面位是 1.5dp 虚线框 + 底色 2.5% 淡染，提示"这里可以换图"。
 *
 * 写入是异步的，且可能被系统拦下来要授权，所以按钮有 [saving] 态；授权回来的结果用
 * `IntentSenderRequest` 接住，成功后自动重试一次写入（[MetadataEditor.write] 的
 * `retryAfterConsent`），不会弹第二次授权框。
 */
@Composable
fun MetadataEditForm(
    song: Song,
    initialGenre: String?,
    modifier: Modifier = Modifier,
    onSaved: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val editor = remember { MetadataEditor(context) }
    val reader = remember { FileInfoReader(context) }
    val scope = rememberCoroutineScope()

    var title by remember(song.id) { mutableStateOf(song.title) }
    // 未知艺术家/未知专辑只是展示兜底，不能当成标签值带进编辑框，否则一保存就往文件里写死 "未知艺术家"
    var artist by remember(song.id) { mutableStateOf(song.artist) }
    var album by remember(song.id) { mutableStateOf(song.album) }
    var genre by remember(song.id) { mutableStateOf(initialGenre.orEmpty()) }
    var year by remember(song.id) { mutableStateOf(song.year.takeIf { it > 0 }?.toString().orEmpty()) }

    var coverUpdate by remember(song.id) { mutableStateOf<CoverUpdate>(CoverUpdate.Keep) }
    var coverPreview by remember(song.id) { mutableStateOf<ImageBitmap?>(null) }
    var info by remember(song.id) { mutableStateOf<com.xingsen.rainmusic.util.AudioFileInfo?>(null) }

    var saving by remember { mutableStateOf(false) }
    var pendingValues by remember { mutableStateOf<TagValues?>(null) }
    var yearError by remember { mutableStateOf(false) }

    LaunchedEffect(song.id) {
        info = reader.read(song)
        // 进表单时如果 Song 里没有流派（扫描不读流派），用文件标签补齐初值
        if (genre.isBlank()) genre = info?.genre.orEmpty()
    }

    fun toast(text: String) = AppSnackbar.show(context, text)

    // 系统授权回来后重试写入
    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val values = pendingValues
        if (result.resultCode == Activity.RESULT_OK && values != null) {
            scope.launch {
                when (val retried = editor.write(song, values, retryAfterConsent = true)) {
                    is MetadataEditor.Result.Done -> {
                        saving = false
                        toast(context.getString(R.string.edit_meta_done))
                        onSaved()
                    }
                    else -> {
                        saving = false
                        toast(
                            context.getString(
                                R.string.edit_meta_failed,
                                (retried as? MetadataEditor.Result.Failed)?.detail ?: "?"
                            )
                        )
                    }
                }
                pendingValues = null
            }
        } else {
            saving = false
            pendingValues = null
            toast(context.getString(R.string.edit_meta_consent_needed))
        }
    }

    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
            }
            if (bytes == null) {
                toast(context.getString(R.string.edit_meta_cover_failed))
                return@launch
            }
            val prepared = editor.prepareCover(bytes)
            if (prepared == null) {
                toast(context.getString(R.string.edit_meta_cover_failed))
                return@launch
            }
            coverUpdate = prepared
            coverPreview = BitmapFactory
                .decodeByteArray(prepared.jpeg, 0, prepared.jpeg.size)
                ?.asImageBitmap()
        }
    }

    fun submit() {
        val digits = year.trim().filter { it.isDigit() }
        if (year.isNotBlank() && digits.length != 4) {
            yearError = true
            return
        }
        yearError = false
        val values = TagValues(
            title = title,
            artist = artist,
            album = album,
            genre = genre,
            year = digits,
            cover = coverUpdate
        )
        pendingValues = values
        saving = true
        scope.launch {
            when (val result = editor.write(song, values)) {
                is MetadataEditor.Result.Done -> {
                    saving = false
                    toast(context.getString(R.string.edit_meta_done))
                    onSaved()
                }
                is MetadataEditor.Result.NeedsConsent -> {
                    consentLauncher.launch(
                        IntentSenderRequest.Builder(result.intentSender).build()
                    )
                }
                is MetadataEditor.Result.Unsupported -> {
                    saving = false
                    toast(context.getString(R.string.edit_meta_unsupported, song.formatLabelForUi()))
                }
                is MetadataEditor.Result.VerifyFailed -> {
                    saving = false
                    toast(context.getString(R.string.edit_meta_verify_failed))
                }
                is MetadataEditor.Result.Failed -> {
                    saving = false
                    toast(context.getString(R.string.edit_meta_failed, result.detail ?: "?"))
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .trackVerticalScroll()
            // 与面板顶栏按钮的外沿对齐（悬浮面板的同心内缩）
            .padding(start = sheetContentInset(), end = sheetContentInset(), bottom = 12.dp)
    ) {
        CoverSection(
            song = song,
            preview = coverPreview,
            hasCustomCover = coverUpdate != CoverUpdate.Keep,
            onPick = {
                pickImage.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onClear = {
                coverUpdate = CoverUpdate.Clear
                coverPreview = null
            }
        )

        Spacer(Modifier.height(18.dp))

        Field(label = stringResource(R.string.songinfo_title), value = title, onChange = { title = it })
        Spacer(Modifier.height(10.dp))
        Field(
            label = stringResource(R.string.songinfo_artist),
            value = artist,
            onChange = { artist = it }
        )
        Spacer(Modifier.height(10.dp))
        Field(label = stringResource(R.string.songinfo_album), value = album, onChange = { album = it })
        Spacer(Modifier.height(10.dp))
        Field(
            label = stringResource(R.string.songinfo_genre),
            value = genre,
            onChange = { genre = it }
        )
        Spacer(Modifier.height(10.dp))
        Field(
            label = stringResource(R.string.edit_meta_year),
            value = year,
            onChange = {
                year = it.filter { ch -> ch.isDigit() }.take(4)
                yearError = false
            },
            keyboardType = KeyboardType.Number,
            isError = yearError,
            errorText = if (yearError) stringResource(R.string.edit_meta_year_invalid) else null
        )

        Spacer(Modifier.height(22.dp))
        Text(
            text = stringResource(R.string.edit_meta_readonly),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))

        val createdDate = remember(song.dateAddedSec) {
            if (song.dateAddedSec > 0) LocalizedDate.format(song.dateAddedSec * 1000) else null
        }
        val readonly = buildList {
            add(stringResource(R.string.songinfo_duration) to TimeFormatter.duration(song.durationMs))
            add(stringResource(R.string.songinfo_bitrate) to info?.bitrateKbps?.let { "$it kbps" })
            add(stringResource(R.string.songinfo_sample_rate) to info?.sampleRateHz?.let { "$it Hz" })
            add(stringResource(R.string.songinfo_bit_depth) to info?.bitDepth?.let { "$it bit" })
            add(stringResource(R.string.songinfo_size) to TimeFormatter.fileSize(song.sizeBytes))
            add(stringResource(R.string.songinfo_format) to (info?.formatName ?: song.formatLabelForUi()))
            add(stringResource(R.string.songinfo_created) to createdDate)
        }.filter { !it.second.isNullOrBlank() }

        readonly.forEachIndexed { index, (label, value) ->
            if (index > 0) HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 9.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(88.dp)
                )
                Text(
                    text = value.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(
                    if (saving) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.primary
                )
                .pressScale(pressedScale = 0.97f, enabled = !saving)
                .clickable(enabled = !saving) { submit() },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (saving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.edit_meta_saving),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
            } else {
                Icon(
                    imageVector = AppIcons.check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.edit_meta_save),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
            }
        }

        AppButton(
            text = stringResource(R.string.action_cancel),
            variant = AppButtonVariant.Text,
            fillWidth = true,
            enabled = !saving,
            onClick = onClose
        )
    }
}

/**
 * 封面区：虚线投放区（移植 Lucian #432）。
 *
 * 拖动投放在这里没有意义（手机端单选一张图），保留的是那块**虚线框 + 淡底**的视觉语义：
 * 虚线本身就在说"这里可以放东西进来"。按下时整体缩到 0.98（该元素里是拖入放大 1.03，
 * 手机上没有拖入过程，按压反馈用方向相反的微缩更符合触屏习惯）。
 */
@Composable
private fun CoverSection(
    song: Song,
    preview: ImageBitmap?,
    hasCustomCover: Boolean,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    val dashColor = MaterialTheme.colorScheme.outline
    val fill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.025f)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .pressScale(pressedScale = 0.98f)
                .clickable(onClick = onPick)
                .clip(RoundedCornerShape(22.dp))
                .background(fill)
                .drawBehind {
                    drawRoundRect(
                        color = dashColor,
                        cornerRadius = CornerRadius(22.dp.toPx()),
                        style = Stroke(
                            width = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(9.dp.toPx(), 6.dp.toPx())
                            )
                        )
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (preview != null) {
                androidx.compose.foundation.Image(
                    bitmap = preview,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(22.dp))
                )
            } else if (!hasCustomCover) {
                CoverImage(
                    uri = songCoverUri(song),
                    kind = CoverKind.ALBUM,
                    contentDescription = null,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(22.dp))
                )
            } else {
                Icon(
                    imageVector = AppIcons.imageClear,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        Spacer(Modifier.width(16.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.edit_meta_cover),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.edit_meta_cover_change),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .pressScale()
                    .clickable(onClick = onPick)
                    .padding(vertical = 4.dp)
            )
            Text(
                text = stringResource(R.string.edit_meta_cover_clear),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .pressScale()
                    .clickable(onClick = onClear)
                    .padding(vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    isError: Boolean = false,
    errorText: String? = null
) {
    Column {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            singleLine = true,
            isError = isError,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier.fillMaxWidth()
        )
        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 14.dp, top = 4.dp)
            )
        }
    }
}

/** 面向用户的格式名：拿不到扩展名就退回 MIME 的后半段，绝不显示空串 */
private fun Song.formatLabelForUi(): String {
    val ext = uri.lastPathSegment.orEmpty().substringAfterLast('.', "")
    if (ext.isNotBlank() && ext.length <= 5) return ext.uppercase()
    return mimeType.substringAfter('/', "").uppercase().ifBlank { "?" }
}
