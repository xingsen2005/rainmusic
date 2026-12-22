package com.xingsen.rainmusic.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.EffectLevel
import com.xingsen.rainmusic.data.MaterialLevel
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.StepSlider
import com.xingsen.rainmusic.ui.common.StepSliderLabels
import com.xingsen.rainmusic.ui.common.TrackedLazyColumn
import com.xingsen.rainmusic.ui.theme.GlassTierSpec
import com.xingsen.rainmusic.ui.theme.Radius
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 高级视觉动效（原型：高级材质.png）。
 *
 * 三张卡片：**动画效果** → **材质效果** → **材质效果演示**，底下一段说明。
 *
 * 两条硬规矩：
 * 1. 两个滑块都**只有 5 档**，无级调节不允许（理由见 [com.xingsen.rainmusic.ui.common.StepSlider]）；
 * 2. 档位是**全局**的：动画档换算成 `Motion` 的时长系数，影响全应用所有走 token 的动画；
 *    材质档分成**独立枚举**（[MaterialLevel]），驱动全应用玻璃件的模糊 / 折射 / 光学件强度。
 *
 * 演示卡片不是"以后再放个图"的占位：它按材质档**实时**变——关闭档是没有任何光学效果的
 * 半透明块，极致档有完整的顶高光、边缘亮线与大散射投影。这样用户调完立刻能看到"这档是什么"，
 * 而不必等到材质铺到主界面才知道自己选了什么。
 */
@Composable
fun AdvancedVisualEffectsScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 这里**必须**用可空初值，不能拿 SettingsUiState() 占位。
    // DataStore 首读是异步的：给默认值就意味着进页面时两条滑块先按"极致"（默认档）
    // 画一帧，真实档位一到（比如"均衡"）就 animateFloatAsState 回落一大截——
    // 用户看到的是"每次进这个页面，滑块都要从极致滑回去"。读不到就先不画卡片，
    // 首次发射通常只有 1～2 帧，肉眼只会看到卡片跟着页面转场一起淡入。
    val loaded by settings.state
        .map { it as SettingsUiState? }
        .collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val effects = loaded?.visualEffects

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(title = stringResource(R.string.ui_motion), onBack = onBack)

        if (effects == null) {
            Box(modifier = Modifier.fillMaxSize())
        } else {
            TrackedLazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues( top = 4.dp, bottom = LocalBottomInset.current + 8.dp )
            ) {
                item {
                    LevelCard(
                        label = stringResource(R.string.visual_animation_label),
                        levels = EffectLevel.entries,
                        selected = effects.animation,
                        labelRes = { it.labelRes },
                        onSelect = { scope.launch { settings.setAnimationLevel(it) } }
                    )
                }
                item {
                    LevelCard(
                        label = stringResource(R.string.visual_material_label),
                        levels = MaterialLevel.entries,
                        selected = effects.material,
                        labelRes = { it.labelRes },
                        onSelect = { scope.launch { settings.setMaterialLevel(it) } }
                    )
                }
                item { MaterialDemoCard(level = effects.material) }
                item { UiHint(stringResource(R.string.visual_effects_hint)) }
            }
        }
    }
}

/**
 * 一张"标签 + 5 档滑块 + 档位名"的卡片。
 *
 * 档位名与落点一一对齐（[StepSliderLabels] 自己排），所以卡片里不需要再显示"当前值"的文字：
 * 滑块停在哪一格、下面的字就在哪一格的正下方，多写一遍数字反而是噪音。
 *
 * 泛型而不是写死 [EffectLevel]：动画档与材质档是**两个独立的枚举**（档位语义不同、
 * 存档格式也不同），但这张卡片的结构完全一样，没必要抄两遍。
 */
@Composable
private fun <T> LevelCard(
    label: String,
    levels: List<T>,
    selected: T,
    labelRes: (T) -> Int,
    onSelect: (T) -> Unit
) {
    UiCard {
        Column(
            modifier = Modifier.padding(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = 10.dp
            )
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            StepSlider(
                index = levels.indexOf(selected),
                count = levels.size,
                onIndexChange = { index -> onSelect(levels[index]) },
                modifier = Modifier.padding(top = 6.dp)
            )
            StepSliderLabels(
                labels = levels.map { stringResource(labelRes(it)) },
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/**
 * 材质效果演示：一张蓝色渐变背景 + 一颗玻璃胶囊。
 *
 * 胶囊的"光学件"按 [MaterialLevel.tier] 逐档加，与真机上的档位语义**一一对应**：
 * 0 = 纯色板（什么光学件都没有）；1 = 静态磨砂；2 起进入液态玻璃（面变透 + 折射环出现），
 * 3/4 再加色散与更满的折射环。
 *
 * 演示卡是**静态**的，画不出真折射（那需要采样真实内容），
 * 所以它用"面更透 + 折射环更宽更亮"来表达同一件事：折射越强，面越透。
 * 数值取自 [GlassTierSpec]，与真机同源——演示卡不会和实际效果对不上。
 */
@Composable
private fun MaterialDemoCard(level: MaterialLevel) {
    val tier = level.tier
    val spec = remember(level) { GlassTierSpec.of(tier) }
    // 每档的强度表：面 / 亮线 / 高光 / 投影
    val faceTop = listOf(
        Color.White.copy(alpha = 0.08f),
        Color.White.copy(alpha = 0.14f),
        Color.White.copy(alpha = 0.20f),
        Color.White.copy(alpha = 0.26f),
        Color.White.copy(alpha = 0.32f)
    )[tier]
    val faceBottom = faceTop.copy(alpha = (faceTop.alpha * 0.72f))
    val lineAlpha = listOf(0.06f, 0.20f, 0.32f, 0.44f, 0.55f)[tier]
    val highlightAlpha = listOf(0f, 0.20f, 0.36f, 0.52f, 0.65f)[tier]
    val shadowDp = listOf(0, 6, 10, 14, 18)[tier].dp
    // 折射环：档 2 起才出现（与真机的"档 2 才进液态玻璃"同一条界线）
    val rimAlpha = if (spec.refractionEnabled) 0.30f + 0.12f * (tier - 2) else 0f
    val pillShape = RoundedCornerShape(percent = 50)

    UiCard {
        Column(
            modifier = Modifier.padding(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = 14.dp
            )
        ) {
            Text(
                text = stringResource(R.string.visual_material_demo),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    // 原图 960×188，比例约 5.1:1；按比例给高度，任何屏宽都不会压扁胶囊
                    .aspectRatio(960f / 188f)
                    .clip(RoundedCornerShape(Radius.small))
            ) {
                Image(
                    painter = painterResource(R.drawable.visual_material_demo),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // 玻璃胶囊：宽度取图片的 72%、高度约图高的 44%（照原型量的比例）
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(0.72f)
                        .height(30.dp)
                        .shadow(
                            elevation = shadowDp,
                            shape = pillShape,
                            clip = false,
                            // 深蓝的投影：玻璃下面是蓝色渐变，用纯黑会把边缘染灰
                            ambientColor = Color(0x40101830),
                            spotColor = Color(0x40101830)
                        )
                        .clip(pillShape)
                        .background(
                            Brush.verticalGradient(listOf(faceTop, faceBottom))
                        )
                        .border(1.dp, Color.White.copy(alpha = lineAlpha), pillShape)
                        // 折射环：真机上它是"边缘被掰弯"的那圈亮边，
                        // 静态卡片上用一条内侧渐变描边来代表
                        .then(
                            if (rimAlpha > 0f) {
                                Modifier.border(1.5.dp, Color.White.copy(alpha = rimAlpha), pillShape)
                            } else {
                                Modifier
                            }
                        )
                        .topHighlight(
                            Color.White.copy(alpha = highlightAlpha)
                        )
                )
            }
        }
    }
}

/**
 * 顶部 1dp 高光：等价于 `inset 0 1px 0 rgba(255,255,255,α)`。
 *
 * 与 `GlassSurface` 里那个同名修饰符是同一套做法（1dp 垂直渐变而不是纯色线，
 * 纯色线在圆角处会断出一个直角块），只是这里的底色是照片、透明度要按档位给，
 * 所以没有复用——`GlassSurface` 的高光色来自 `LocalGlass`，不接外部透明度。
 */
private fun Modifier.topHighlight(color: Color): Modifier =
    this.then(
        Modifier.drawWithContent {
            drawContent()
            if (color.alpha <= 0f) return@drawWithContent
            val h = 1.dp.toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(color, Color.Transparent),
                    startY = 0f,
                    endY = h
                ),
                topLeft = Offset(0f, 0f),
                size = GeometrySize(size.width, h)
            )
        }
    )
