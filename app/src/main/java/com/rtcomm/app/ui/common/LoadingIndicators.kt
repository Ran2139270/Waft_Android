package com.rtcomm.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 统一加载指示器（Material 3 Expressive 官方组件，material3 1.5.0）。
 *
 * 官方给的三类加载视觉各有适用场景，**按场景选型而不是到处混用**：
 *
 * | 场景 | 组件 | 理由 |
 * |---|---|---|
 * | 列表首屏 / 骨架屏之上 | [WaftWavyLine] | 线性波纹最省纵向空间，说明「还在加载」又不抢结构 |
 * | 页面级等待（整页空白） | [WaftWavyCircle] | 圆形波纹视觉重心明确，替代普通转圈 |
 * | 按钮提交 / 行内短等待 | [WaftMorphLoading] | 多边形形变，尺寸固定不抖动，适合嵌在按钮行 |
 *
 * ## 参数要点（易错，改前先看）
 * - 线性的 `amplitude` 是 **0..1 的比例**，不是 dp；圆形的不确定版本也是 0..1 比例，
 *   确定性版本的 `amplitude` 才是 `(Float) -> Float`。
 * - `wavelength` / `waveSpeed` 是 **Dp**。
 * - 「减少动态效果」时把 `amplitude = 0f` 且 `waveSpeed = 0.dp`：波纹静止但保留进度语义，
 *   不会出现持续跳动引发不适。
 *
 * 这些组件需要 `@OptIn(ExperimentalMaterial3ExpressiveApi::class)`，已在文件内统一 opt-in。
 */

/**
 * 线性波纹进度条。
 *
 * @param progress null = 不确定进度（持续流动）；非 null = 确定性进度 0..1
 * @param amplitude 波纹比例 0..1
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WaftWavyLine(
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
    amplitude: Float = 0.8f,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    val reduced = rememberReducedMotion()
    val amp = if (reduced) 0f else amplitude
    val speed = if (reduced) 0.dp else 12.dp
    val m = modifier.fillMaxWidth()
    if (progress == null) {
        LinearWavyProgressIndicator(
            modifier = m,
            color = color,
            trackColor = trackColor,
            amplitude = amp,
            waveSpeed = speed,
        )
    } else {
        // 确定性版本的 amplitude 是 (Float) -> Float（随进度变化的振幅曲线），
        // 与不确定版本的 Float 参数不同，这里包一层常量 lambda。
        LinearWavyProgressIndicator(
            progress = progress,
            modifier = m,
            color = color,
            trackColor = trackColor,
            amplitude = { amp },
            waveSpeed = speed,
        )
    }
}

/**
 * 圆形波纹加载（不确定进度）：用于整页等待。
 * @param size 直径，默认 44dp
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WaftWavyCircle(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val reduced = rememberReducedMotion()
    Box(modifier, contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(
            modifier = Modifier.size(size),
            color = color,
            amplitude = if (reduced) 0f else 0.8f,
            waveSpeed = if (reduced) 0.dp else 12.dp,
        )
    }
}

/**
 * 形变加载器（不确定进度）：多边形在容器里连续变形，尺寸固定。
 * 适合按钮提交、对话框短等待——比波纹圆圈更「嵌得进去」。
 *
 * @param contained true = 带容器底色的胶囊外形；false = 裸形变
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WaftMorphLoading(
    modifier: Modifier = Modifier,
    contained: Boolean = true,
    size: Dp = 20.dp,
    indicatorColor: Color = MaterialTheme.colorScheme.onPrimary,
    containerColor: Color = MaterialTheme.colorScheme.primary,
) {
    if (contained) {
        ContainedLoadingIndicator(
            modifier = modifier.size(size * 1.9f),
            containerColor = containerColor,
            indicatorColor = indicatorColor,
        )
    } else {
        LoadingIndicator(
            modifier = modifier.size(size),
            color = indicatorColor,
        )
    }
}

/** 页面级居中加载态：圆形波纹 + 可选说明文字。 */
@Composable
fun WaftLoadingState(
    modifier: Modifier = Modifier,
    label: String? = null,
    indicatorSize: Dp = 44.dp,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            WaftWavyCircle(size = indicatorSize)
            if (!label.isNullOrBlank()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 顶部细进度条：页面在后台刷新时贴在内容顶部，不遮挡操作。 */
@Composable
fun WaftRefreshBar(modifier: Modifier = Modifier, visible: Boolean) {
    if (!visible) return
    Box(modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        WaftWavyLine(amplitude = 0.6f)
    }
}
