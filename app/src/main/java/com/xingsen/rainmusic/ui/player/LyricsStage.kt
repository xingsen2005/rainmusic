package com.xingsen.rainmusic.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.ui.composable.list.LyricsLazyListState
import com.mocharealm.accompanist.lyrics.ui.composable.list.LyricsScrollChain
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeLyricsView
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsAnchor
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsFade
import com.mocharealm.accompanist.lyrics.ui.profile.DefaultLyricsProfile
import com.mocharealm.accompanist.lyrics.ui.profile.ProfileGroupEffects
import com.mocharealm.accompanist.lyrics.ui.profile.ProfileTextUnit
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.LyricAppearance
import com.xingsen.rainmusic.data.LyricsFailure
import com.xingsen.rainmusic.data.LyricsLoadState
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.util.PlayerPalette
import kotlin.math.roundToInt

/** 全曲一个字号：长句交给库折行，不按行长缩字号 */
private val LyricFontSize = 26.sp
private val LyricLineHeight = 34.sp

/** 库的 `itemSpacing` 是行与行之间的空隙，不是节距 */
private val LyricItemSpacing = 6.5.dp

/** 自动跟随的恢复延迟：手动浏览结束后停留一会儿再回到当前行 */
private const val AutoScrollResumeMillis = 1200L

/** 自动跟随的时长档：走项目动效 token，受「动画效果」档位控制 */
private const val ScrollFollowMillis = 650

/**
 * 交错滚动链（库特性）：
 *
 * 库的自动跟随分两层——**当前行**按 [ScrollFollowMillis] 的曲线走，
 * **后续行**则由这条弹簧链逐个滞后跟随，形成一行错一行的交错滚动。
 * 四个参数分别控制：弹簧刚度、阻尼、对前一行的耦合强度、随距离衰减的速度；
 * `minResponse` 给远处行留一个下限，避免越远越迟钝到像没动。
 *
 * 这里显式给一份配置，而不是依赖库默认值：一是让这个效果成为明确的设计，
 * 二是「动画效果 = 关闭」时能整条链置空（[reduceMotion] 分支），不再有任何弹性滞后。
 * 0.58 的耦合比库默认 0.65 稍低，滞后更明显；`minResponse = 0.30` 保证远处行仍会跟上。
 */
private val RainScrollChain = LyricsScrollChain(
    stiffness = 100f,
    damping = 12f,
    coupling = 0.58f,
    distanceFalloff = 0.30f,
    minResponse = 0.30f
)

/** 链上允许的位移上限：留足交错空间，同时避免相邻行叠在一起 */
private val ChainKeepAliveZone = 120.dp

/**
 * 歌词舞台：加载态、失败态、正常态共用一个入口。
 *
 * 旧方案在这里同时维护"逐字库"与"纯 Compose 自绘"两条路径，外加两套几何、
 * 两套点击判定和一套滚动位置记忆；现在只走 `lyrics-ui` 一条路，
 * 状态由 [LyricsLoadState] 决定，渲染层拿到的永远是一份 `SyncedLyrics`。
 *
 * @param listState 列表状态由页面外持有：歌词页退出/进入不会把滚动位置重置
 * @param onSeek 点击某一行 → 跳到该行起始时间
 * @param onRetry 读取错误时重试
 */
@Composable
fun LyricsStage(
    state: LyricsLoadState,
    positionMs: Long,
    isPlaying: Boolean,
    appearance: LyricAppearance,
    palette: PlayerPalette.Colors,
    listState: LyricsLazyListState,
    modifier: Modifier = Modifier,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit
) {
    when (state) {
        is LyricsLoadState.Loading -> LyricsStatus(
            text = stringResource(R.string.lyrics_loading),
            palette = palette,
            modifier = modifier
        )

        is LyricsLoadState.Failed -> LyricsStatus(
            text = when (state.reason) {
                LyricsFailure.NoSong, LyricsFailure.NoSource -> stringResource(R.string.no_lyrics)
                LyricsFailure.Malformed -> stringResource(R.string.lyrics_bad_format)
                LyricsFailure.ReadError -> stringResource(R.string.lyrics_load_failed)
            },
            palette = palette,
            retry = state.reason == LyricsFailure.ReadError || state.reason == LyricsFailure.Malformed,
            onRetry = onRetry,
            modifier = modifier
        )

        is LyricsLoadState.Ready -> KaraokeStage(
            lyrics = state.lyrics,
            positionMs = positionMs,
            isPlaying = isPlaying,
            appearance = appearance,
            palette = palette,
            listState = listState,
            modifier = modifier,
            onSeek = onSeek
        )
    }
}

@Composable
private fun LyricsStatus(
    text: String,
    palette: PlayerPalette.Colors,
    retry: Boolean = false,
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = palette.secondaryColor())
        if (retry) {
            Button(onClick = onRetry) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
private fun KaraokeStage(
    lyrics: com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics,
    positionMs: Long,
    isPlaying: Boolean,
    appearance: LyricAppearance,
    palette: PlayerPalette.Colors,
    listState: LyricsLazyListState,
    modifier: Modifier,
    onSeek: (Long) -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val clock = rememberLyricsClock(positionMs, isPlaying)
    val density = LocalDensity.current
    val profile = remember { RainLyricsProfile() }

    // 默认配色跟随播放页（固定白）；用户显式选过"已覆盖歌词"颜色时以用户值为准。
    // 未唱行的压暗由库内部负责，外部没有公开旋钮，不再叠一层自绘淡度。
    val textColor = if (appearance.coveredColor == LyricAppearance.Default.coveredColor) {
        palette.lyricColor()
    } else {
        Color(appearance.coveredColor)
    }

    val normalStyle = remember {
        TextStyle(
            fontSize = LyricFontSize,
            lineHeight = LyricLineHeight,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            textMotion = TextMotion.Animated
        )
    }
    val translationStyle = remember { normalStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium) }
    val accompanimentStyle = remember { normalStyle.copy(fontSize = 22.sp, fontWeight = FontWeight.Medium) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // 库的锚点是"行顶对齐"：上移半个行高，让当前行的**中心**落在视口正中。
        val halfLinePx = with(density) { (LyricLineHeight / 2).toPx() }
        val anchorDp = with(density) {
            (constraints.maxHeight * 0.5f - halfLinePx).coerceAtLeast(0f).toDp()
        }

        KaraokeLyricsView(
            listState = listState,
            lyrics = lyrics,
            currentPosition = clock,
            onLineClicked = { line -> onSeek(line.start.toLong().coerceAtLeast(0L)) },
            // 长按不再进入"抓行→拖到指示牌→二次确认"那套状态机，保留空实现即可。
            onLinePressed = {},
            modifier = Modifier.fillMaxSize(),
            normalLineTextStyle = normalStyle,
            translationTextStyle = translationStyle,
            accompanimentLineTextStyle = accompanimentStyle,
            textColor = textColor,
            blendMode = BlendMode.SrcOver,
            useBlurEffect = false,
            showPhonetic = false,
            anchor = LyricsAnchor.Fixed(anchorDp),
            // 边缘渐隐：顶部留长一点让歌词从"无"里浮出来；底部收短，
            // 否则下方一大块都是渐隐区，最后一句还没唱就先淡掉了。
            topFade = LyricsFade.Fixed(48.dp),
            bottomFade = LyricsFade.Fixed(24.dp),
            itemSpacing = LyricItemSpacing,
            scrollAnimationSpec = Motion.scaled(ScrollFollowMillis),
            autoScrollResumeDelayMillis = if (reduceMotion) 0L else AutoScrollResumeMillis,
            keepAliveZone = ChainKeepAliveZone,
            renderProfiles = listOf(profile),
            scrollChain = if (reduceMotion) null else RainScrollChain
        )
    }
}

/**
 * 关闭库内置的逐字发光 / 缩放 / 上浮：本项目动效语言只做位移与透明度，
 * 光学效果一律自绘且不与歌词区混用。扫光本身按音节时间推进，关掉这些不损失逐字效果。
 */
private class RainLyricsProfile : DefaultLyricsProfile() {
    override fun effects(units: List<ProfileTextUnit>, accompaniment: Boolean): ProfileGroupEffects =
        ProfileGroupEffects(scale = false, glow = false, lift = false, glowAsGroup = false)

    /**
     * 折行后两行必须**同起同落**。
     *
     * 库默认的 `wrap` 只是把一个超宽单元切成几段，时间仍按音节顺序往后排：
     * 于是同一句歌的第一行唱完才轮到第二行，读起来像两句歌词。
     * 这里在折行完成后把每一行的**自身时间区间**线性映射回整句的时间区间——
     * 两行各自仍按字序从左往右扫，但起止时刻完全相同。
     */
    override fun wrap(
        units: List<ProfileTextUnit>,
        measurer: TextMeasurer,
        maxWidth: Float
    ): List<List<ProfileTextUnit>> {
        val rows = super.wrap(units, measurer, maxWidth)
        if (rows.size <= 1) return rows

        val lineTimes = units.flatMap { it.timing }
        if (lineTimes.isEmpty()) return rows
        val lineStart = lineTimes.minOf { it.start }
        val lineEnd = lineTimes.maxOf { it.end }
        val lineSpan = lineEnd - lineStart
        if (lineSpan <= 0) return rows

        return rows.map { row ->
            val rowTimes = row.flatMap { it.timing }
            val rowStart = rowTimes.minOfOrNull { it.start } ?: lineStart
            val rowSpan = (rowTimes.maxOfOrNull { it.end } ?: lineEnd) - rowStart
            fun remap(value: Int): Int =
                if (rowSpan <= 0) lineStart
                else lineStart + ((value - rowStart).toFloat() / rowSpan * lineSpan).roundToInt()

            row.map { unit ->
                unit.copy(
                    timing = unit.timing.map { time ->
                        time.copy(start = remap(time.start), end = remap(time.end))
                    }
                )
            }
        }
    }
}
