package com.xingsen.rainmusic.ui.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.LicenseLibrary
import com.xingsen.rainmusic.data.LicensesRepository
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.ui.theme.Elevation

/**
 * 开放源代码许可页。
 *
 * 数据来自构建期生成的真实依赖清单（运行时依赖 + POM 元数据），
 * 点击条目跳转至该项目的项目主页（POM 的 <url>，缺失时由构建期退化为 GitHub 搜索页）。
 * AOSP / AndroidX 条目在构建期已过滤，这里不再二次判断。
 */
@Composable
fun LicensesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bundle = remember { LicensesRepository(context).load() }

    fun openProject(lib: LicenseLibrary) {
        if (lib.projectUrl.isBlank()) {
            Toast.makeText(context, R.string.license_no_project_url, Toast.LENGTH_SHORT).show()
            return
        }
        val launched = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(lib.projectUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
        if (!launched) {
            Toast.makeText(context, R.string.license_no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(title = stringResource(R.string.settings_licenses), onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 4.dp,
                bottom = LocalBottomInset.current + 8.dp
            )
        ) {
            item {
                FloatingSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.gutter, vertical = 5.dp),
                    shape = RoundedCornerShape(Radius.card),
                    shadow = Elevation.card
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = bundle.intro.ifBlank {
                                stringResource(R.string.licenses_intro)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(
                                R.string.settings_licenses_hint,
                                bundle.libraries.size
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            if (bundle.libraries.isEmpty()) {
                // 构建产物缺失（例如 assets 未生成）时给出明确空态，而不是只剩一句引言
                item {
                    Text(
                        text = stringResource(R.string.license_data_missing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Space.gutter, vertical = 24.dp)
                    )
                }
            }

            if (bundle.libraries.isNotEmpty()) {
                item {
                    FloatingSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Space.gutter, vertical = 4.dp),
                        shape = RoundedCornerShape(Radius.card),
                        shadow = Elevation.card
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            bundle.libraries.forEachIndexed { index, lib ->
                                LibraryRow(lib = lib, onClick = { openProject(lib) })
                                if (index != bundle.libraries.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 16.dp),
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun LibraryRow(lib: LicenseLibrary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = lib.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(lib.author.ifBlank { stringResource(R.string.license_author_missing) })
                    if (lib.version.isNotBlank()) append(" · v${lib.version}")
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // 许可证标识右对齐成一个干净的窄列，长项目名不会把标签挤成参差的锯齿
        Text(
            text = lib.license,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 64.dp)
        )
    }
}
