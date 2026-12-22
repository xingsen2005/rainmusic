package com.xingsen.rainmusic.ui.startup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.common.AppButton
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Space

/**
 * 首次启动的欢迎页（原型：首次启动.png）。
 *
 * 它存在的意义不是"再道一声欢迎"，而是**给权限声明页一个上一级**：
 * 声明页因此可以带返回箭头，和设置里那些子页（`SettingsTopBar`）长得一模一样；
 * 没有这一页，声明页要么缺返回键、标题位置和别人不一样，要么能被人退到空主界面。
 *
 * 版式照原型：浅底 + 居中偏上的图标块 + 一行标题（无副文案），
 * 底部一个通栏主按钮「下一步」。
 */
@Composable
fun FirstLaunchScreen(
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        // 上下按 1 : 1.6 分空：整块落在屏幕 38% 处（量自原型），
        // 用两个 weight 而不是 Arrangement.Center —— 居中会掉到 46%，比原型低一截，
        // 换成 magic padding 又会在不同屏高上跑偏
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = Space.gutter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(1f))
            // 图标是固定配色的位图（深灰音符 + 黄符头），不能跟着主题走：
            // 深色下把底板换成 surface 会变成"深灰压深灰"，音符直接糊掉。
            // 所以底板在两种模式下都给浅色（深色模式略压一点，免得刺眼）。
            val plate = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
                MaterialTheme.colorScheme.surface
            } else {
                Color(0xFFE9E9E9)
            }
            Box(
                modifier = Modifier
                    .size(100.dp)
                    .clip(RoundedCornerShape(Radius.card))
                    .background(plate),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_app_note),
                    contentDescription = null,
                    modifier = Modifier.size(70.dp)
                )
            }
            Text(
                text = stringResource(R.string.first_launch_welcome),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 32.dp)
            )
            Spacer(Modifier.weight(1.62f))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = Space.gutter,
                    end = Space.gutter,
                    bottom = LocalBottomInset.current + 12.dp
                )
        ) {
            AppButton(
                text = stringResource(R.string.first_launch_next),
                fillWidth = true,
                onClick = onNext
            )
        }
    }
}
