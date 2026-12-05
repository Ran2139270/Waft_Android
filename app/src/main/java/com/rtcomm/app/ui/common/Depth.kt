package com.rtcomm.app.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 伪 3D 深度系统（pseudo-3D）。
 *
 * Compose 没有真 3D 场景图，但「有纵深」的观感只依赖三件事，这里全部用绘制实现：
 *
 *  1. **光源方向**：光从左上打下来（[LocalLightDirection]）。
 *     表面边缘左上亮、右下暗；投影则反向投往右下。这与 Material elevation 阴影的
 *     「永远正下方」不同，所以本系统**不用 Material 阴影**表达纵深，避免两套光照打架。
 *  2. **高度轴**：[rememberLift] 的 0..1 表示面板相对「桌面」抬起的高度，
 *     驱动投影偏移与轻微缩放，也就是按压反馈里「被指尖顶起来」的那一下。
 *  3. **材质层次**：玻璃面板 = 背景模糊副本 + 顶部高光 + 细描边 + 右下柔和投影。
 *
 * ## 关于投影的实现方式（踩过的坑，务必不要再改回去）
 *
 * **不要用 `Paint.setShadowLayer`**。它表面上能画出柔和投影，但在硬件渲染下对
 * 「透明图形」的行为不可控：透明形状本身不参与合成，可 shadow layer 仍会被画出来，
 * 实测渲染成**一块偏移的实心深色块**，而不是投影（2.4.1 真机上「一坨阴影」就是它）。
 * 更麻烦的是它在 Robolectric 的软件渲染里完全不显示，导致截图基线看不出问题、真机才炸。
 * 所以统一改用 [drawSoftShadow]：纯 Compose 渐变叠层，结果可预期、跨平台一致。
 *
 * ## 关于 `graphicsLayer.rotationX/rotationY`
 *
 * 早期这里写的是「一律不用」——那是对**每帧都在变的动画属性**的判断（旋转每帧重算会走慢路径）。
 * 但**静态纵深排布**（卡片按其在视口中的位置决定倾角，只在滚动时更新）是可控的，
 * 也是唯一能表达「卡片插进空间里」的手段，投影+缩放替代不了。见 [Modifier.depthPerspective]。
 * 该类用法仅限列表卡片的纵深排布，不要用于高频动画属性。
 *
 * 所有 API 在「减少动态效果」开启时退化为零位移，只保留静态光照。
 */

// ── 光照 ───────────────────────────────────────────────────────────────

/** 光源方向（屏幕坐标系）。默认左上：x<0、y<0。 */
val LocalLightDirection = compositionLocalOf { Offset(-0.45f, -0.6f) }

/** 抬升手感参数：卡片轻、面板稳、抬高层最缓。 */
data class LiftSpec(
    val damping: Float = 0.74f,
    val stiffness: Float = 480f,
    /** 抬升时的最大缩放（视差感）：1.008 ≈ 浮起一张卡的厚度。 */
    val maxScale: Float = 1.008f,
    /** 抬升时投影最大偏移（dp）。 */
    val maxDrop: Dp = 10.dp,
) {
    companion object {
        val Card = LiftSpec(maxScale = 1.008f, maxDrop = 10.dp)
        val Panel = LiftSpec(damping = 0.80f, stiffness = 360f, maxScale = 1.012f, maxDrop = 18.dp)
        val Raised = LiftSpec(damping = 0.82f, stiffness = 320f, maxScale = 1.02f, maxDrop = 28.dp)

        /** 减少动态效果 / 无深度需求时的静止规格。 */
        val None = LiftSpec(damping = 1f, stiffness = 1e6f, maxScale = 1f, maxDrop = 0.dp)
    }
}

/**
 * 抬升量 0..1（可动画）。驱动投影、缩放的唯一来源，按压/聚焦/选中状态传进来即可。
 * 减少动态效果时恒为 0。
 */
@Composable
fun rememberLift(lifted: Boolean, spec: LiftSpec = LiftSpec.Card): Float {
    val reduced = rememberReducedMotion()
    val target = rememberUpdatedState(if (reduced) 0f else if (lifted) 1f else 0f)
    val anim = remember { Animatable(0f) }
    LaunchedEffect(reduced, lifted) {
        anim.animateTo(
            targetValue = target.value,
            animationSpec = if (reduced) {
                tween(0)
            } else {
                spring(dampingRatio = spec.damping, stiffness = spec.stiffness)
            },
        )
    }
    return anim.value
}

// ── 柔和投影 ───────────────────────────────────────────────────────────

/**
 * 画一块柔和的右下投影（纯 Compose 渐变叠层，可预测、跨平台一致）。
 *
 * 原理：在主体下方叠 3 层圆角矩形渐变，由内到外逐渐变大、变淡，
 * 近似多级高斯模糊的衰减轮廓。不用 `setShadowLayer` 的原因见文件头注释。
 *
 * @param depth 0..1 抬升量，越大投影越远越散
 * @param dark 深色主题下投影更淡——深色底上黑投影几乎不可见，层次主要靠高光表达
 */
internal fun DrawScope.drawSoftShadow(
    dx: Float,
    dy: Float,
    radiusPx: Float,
    depth: Float,
    dark: Boolean,
) {
    if (dx == 0f && dy == 0f) return
    val baseAlpha = if (dark) 0.20f else 0.09f
    val layers = 3
    for (i in layers downTo 1) {
        // 由内到外：越来越大、越来越淡
        val grow = (i - 1) * (1.5f + depth * 3f).dp.toPx() + 0.5f.dp.toPx()
        val spread = (3f + i * 2.5f + depth * 6f).dp.toPx()
        val alpha = baseAlpha * (0.30f + 0.12f * (layers - i)) * (0.75f + depth * 0.5f)
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = alpha),
                    Color.Black.copy(alpha = alpha * 0.55f),
                ),
                startY = dy,
                endY = dy + size.height + spread,
            ),
            topLeft = Offset(dx - grow, dy - grow),
            size = Size(size.width + grow * 2, size.height + grow * 2 + spread * 0.35f),
            cornerRadius = CornerRadius(radiusPx + grow),
        )
    }
}

// ── 表面 ───────────────────────────────────────────────────────────────

/**
 * 伪 3D 表面：柔和投影 + 顶部受光高光。
 *
 * 只负责「光照」，不负责填充/裁剪：颜色与圆角由调用方（Surface / background+clip）提供，
 * 所有绘制都在既有边界内完成，不会溢出父容器。
 *
 * 注意投影画在 `drawBehind`：**不能画在 `drawWithContent` 里**，否则深色会盖在卡片本体上，
 * 整张卡发灰（这也是真机上「一坨阴影」的另一个成因）。
 *
 * @param lift 0..1，抬升量（[rememberLift]）
 * @param corner 与容器一致的圆角，保证投影跟着圆角走
 * @param light 光源方向（从 CompositionLocal 取好再传进来，绘制期无法读 CompositionLocal）
 */
fun Modifier.depthSurface(
    lift: Float,
    corner: Dp,
    light: Offset,
    ambient: Color,
    maxDrop: Dp = 10.dp,
): Modifier {
    val radiusPx = corner
    val dropDp = maxDrop
    val dark = ambient.luminance() < 0.5f
    return this
        .drawBehind {
            val dir = Offset(-light.x, -light.y)
            val base = 1.5f.dp.toPx()
            val spread = dropDp.toPx() * 0.35f * lift
            // 偏移刻意很小：纵深靠「高光 + 微投影」表达，不是靠大块投影。
            val dx = dir.x * (base + spread) * 0.5f
            val dy = dir.y * (base + spread)
            drawSoftShadow(dx, dy, radiusPx.toPx(), lift, dark)
        }
        .drawWithContent {
            drawContent()
            // 高光只在顶部一条细边，不做整块渐变覆盖，避免把卡片刷灰。
            val hlAlpha = if (dark) 0.14f else 0.32f
            val hl = Color.White.copy(alpha = hlAlpha * (1f - lift * 0.25f))
            val edge = 1f.dp.toPx()
            clipRect(top = 0f, bottom = radiusPx.toPx()) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(hl, Color.Transparent),
                        startX = 0f,
                        endX = size.width * 0.7f,
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, edge),
                )
            }
        }
}

// ── 玻璃面板 ───────────────────────────────────────────────────────────

/**
 * 伪 3D 玻璃面板：局部背景模糊 + 表面着色 + 顶部高光 + 细描边 + 右下柔和投影。
 *
 * 与 [GlassHeaderBox] 共享降级策略（SDK<31 / 低内存 / 用户关闭「减少透明」时退化为半透明着色），
 * 区别是这里额外叠了深度光照。模糊用 [Modifier.blur] 做**局部**离屏，只覆盖面板面积。
 *
 * @param lift 0..1，抬升量
 * @param corner 圆角
 * @param tintAlpha 着色不透明度；默认接近不透明，避免透出背景形成灰调
 */
@Composable
fun DepthGlassPanel(
    modifier: Modifier = Modifier,
    lift: Float = 0f,
    corner: Dp = 20.dp,
    tintAlpha: Float = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) 0.88f else 0.94f,
    blurRadius: Dp = 20.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val glassOn = rememberGlassEnabled()
    val light = LocalLightDirection.current
    val surface = MaterialTheme.colorScheme.surface
    val dark = surface.luminance() < 0.5f
    val tint = surface.copy(alpha = tintAlpha)
    val shape: Shape = remember(corner) { RoundedCornerShape(corner) }
    val radiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { corner.toPx() }

    Box(modifier) {
        // 1) 底色层：局部模糊（若可用）+ 着色
        Box(
            Modifier
                .matchParentSize()
                .then(if (glassOn) Modifier.blur(blurRadius) else Modifier)
                .clip(shape)
                .drawBehind { drawRect(tint) },
        )
        // 2) 光照层：投影（drawBehind，落在面板外侧）+ 高光 + 描边
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    val dir = Offset(-light.x, -light.y)
                    val spread = 5f.dp.toPx() * lift
                    drawSoftShadow(
                        dx = -dir.x * (1f.dp.toPx() + spread),
                        dy = -dir.y * (1.5f.dp.toPx() + spread),
                        radiusPx = radiusPx,
                        depth = lift,
                        dark = dark,
                    )
                }
                .drawWithContent {
                    drawContent()
                    // 顶部高光：只贴顶部一条
                    val glow = if (dark) 0.10f else 0.30f
                    drawRect(
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = glow * (1f - lift * 0.3f)), Color.Transparent),
                            startY = 0f,
                            endY = (radiusPx * 1.4f).coerceAtLeast(1f),
                        ),
                    )
                    // 受光描边：左上亮 → 右下暗，细一点，粗了会显脏
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.22f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.06f),
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        ),
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                        style = Stroke(width = 0.75f.dp.toPx()),
                    )
                },
        )
        content()
    }
}

// ── 列表纵深排布（3D 透视） ────────────────────────────────────────────

/**
 * 卡片在列表中的纵深排布参数。
 *
 * 思路：列表不是一摞平铺的卡片，而是**一排插进屏幕深处的卡片**。
 * 每张卡按它在视口中的位置绕 X 轴倾斜，形成「越靠边越往后退」的透视。
 *
 * 参数刻意克制：倾角 10° 左右、缩放 ≥0.93。再大就滑向「3D 相册」的炫技感。
 */
data class DepthPerspective(
    /** 离视口中心最远处的倾角（度）。正值 = 朝视口外方向后倒。 */
    val edgeTilt: Float = 11f,
    /** 最远处的缩放。1f = 不缩。 */
    val edgeScale: Float = 0.93f,
    /** 相机距离倍数（以 density 为单位）。越大透视越平缓，13–20 观感自然。 */
    val cameraDistanceFactor: Float = 16f,
    /**
     * 正视区半径（0..1，按视口半高归一化）。
     *
     * 卡片可见中心落在「视口中心 ± deadZone×半高」内时**完全正对、不缩放**，
     * 超出后才逐渐进入纵深。这个死区很关键：没有它，屏幕正中的主阅读卡片也会被
     * 倾斜/缩小，文字随之变形——观感不是「有纵深」，而是「整页变小了、有点花」。
     */
    val deadZone: Float = 0.34f,
) {
    companion object {
        /** 收敛：适合长列表，边缘只轻微后退。 */
        val Subtle = DepthPerspective(edgeTilt = 6f, edgeScale = 0.96f)

        /** 标准：历史更新页使用。 */
        val Standard = DepthPerspective(edgeTilt = 11f, edgeScale = 0.93f)

        /** 关闭。 */
        val None = DepthPerspective(edgeTilt = 0f, edgeScale = 1f)
    }
}

/**
 * 按「卡片可见区域相对视口中心的位置」施加 3D 透视。
 *
 * @param fraction 0..1 → 可见区域中心在视口中的相对位置（0=顶部，0.5=正中，1=底部）。
 *   由调用方用 `LazyListState.layoutInfo` + [fractionOf] 计算，读取发生在绘制期，不触发重组。
 * @param spec 排布参数
 * @param reducedMotion 减少动态效果时整体退化为平面
 */
fun Modifier.depthPerspective(
    fraction: () -> Float,
    spec: DepthPerspective = DepthPerspective.Standard,
    reducedMotion: Boolean = false,
): Modifier {
    if (reducedMotion) return this
    if (spec.edgeTilt == 0f && spec.edgeScale == 1f) return this
    return this.graphicsLayer {
        // fraction → 距视口中心的归一化距离（-1..1）
        val d = (fraction().coerceIn(0f, 1f) - 0.5f) * 2f
        val raw = kotlin.math.abs(d)
        // 死区内的卡片完全正对
        val t = ((raw - spec.deadZone) / (1f - spec.deadZone)).coerceIn(0f, 1f)
        if (t <= 0f) {
            rotationX = 0f
            scaleX = 1f
            scaleY = 1f
            return@graphicsLayer
        }
        // 倾角方向：
        //  - 视口**下方**的卡片被俯视 → 上边缘更远、下边缘更近 → rotationX 取负；
        //  - 视口**上方**的卡片被仰视 → 方向相反，取正。
        // 两侧都朝「远离视口中心」的方向倒，整体形成一面弧墙，而不是统一同向倾斜。
        rotationX = if (d >= 0f) -spec.edgeTilt * t else spec.edgeTilt * t
        cameraDistance = spec.cameraDistanceFactor * density
        val s = 1f - (1f - spec.edgeScale) * t
        scaleX = s
        scaleY = s
        transformOrigin = TransformOrigin(0.5f, 0.5f)
    }
}

/**
 * 计算某张卡**可见部分**在视口中的位置，返回 0..1（0=贴视口顶，0.5=正中，1=贴视口底）。
 *
 * 为什么用「可见区域中心」而不是「整卡中心」：
 * 更新记录这类卡片很高（一张可达 600px 以上），整卡中心几乎必然落在视口中心附近，
 * 位置驱动的倾角会因此被压成 1–2°，纵深等于没有。改用可见区域中心后：
 *  - 一张卡占满视口时，可见中心≈视口中心 → 倾角 0，正视，静止时最自然；
 *  - 卡片只从视口底部露出一角时，可见中心明显偏下 → 倾角增大，
 *    看起来就是「从深处升起来」；滚动过程中倾角连续变化，翻动感由此而来。
 * 对矮卡片与高卡片都成立。
 */
fun androidx.compose.foundation.lazy.LazyListLayoutInfo.fractionOf(
    key: Any?,
    viewportStartPx: Int,
    viewportHeightPx: Int,
): Float {
    if (viewportHeightPx <= 0) return 0.5f
    val item = visibleItemsInfo.firstOrNull { it.key == key } ?: return 0.5f
    val viewportEnd = viewportStartPx + viewportHeightPx
    // 可见区域（item 可能只露出一部分）
    val visibleTop = maxOf(item.offset, viewportStartPx).toFloat()
    val visibleBottom = minOf(item.offset + item.size, viewportEnd).toFloat()
    if (visibleBottom <= visibleTop) return 0.5f
    val visibleCenter = (visibleTop + visibleBottom) / 2f
    val viewportCenter = viewportStartPx + viewportHeightPx / 2f
    val halfHeight = viewportHeightPx / 2f
    return (0.5f + (visibleCenter - viewportCenter) / (2f * halfHeight)).coerceIn(0f, 1f)
}

// ── 交互 ───────────────────────────────────────────────────────────────

/**
 * 抬升后的视差缩放。只做缩放，不消费触摸事件——长按、滑动、点击照常工作。
 * 减少动态效果或未抬起时是空操作，不产生额外图层。
 */
@Composable
fun Modifier.depthScale(lift: () -> Float, spec: LiftSpec = LiftSpec.Card): Modifier {
    if (rememberReducedMotion()) return this
    return this.graphicsLayer {
        val s = 1f + (spec.maxScale - 1f) * lift().coerceIn(0f, 1f)
        scaleX = s
        scaleY = s
    }
}

// ── 页面转场数值 ───────────────────────────────────────────────────────

/**
 * 页面进退的「纵深」数值规格，供 NavHost / ExpandFlow 直接复用。
 * 纯函数 + 常量，不引入 Composable 层，动画期零重组。
 */
object DepthMotion {
    /**
     * 数值唯一来源：[Motion]。Depth.kt 的 depthPageEnter/Covered 是给「自绘页面进度」
     * 用的低层实现，NavHost 转场走 Motion.kt 的 sharedAxisX*，两者共用同一组常量，
     * 不再各自维护第三套硬编码（缩放/时长/缓动都从这里引）。
     */
    /** 推入：新页从「远一点、低一点」浮到眼前。 */
    const val PushStartScale = Motion.PageEnterScale
    const val PushStartOffsetFraction = 0.05f
    const val PushInMs = Motion.PageEnter
    const val PushOutMs = Motion.PageExit

    /** 被覆盖页后退：缩小并压暗。 */
    const val CoverEndScale = Motion.PageEnterScale
    const val CoverDim = Motion.PageCoveredDim

    val PushEasing = Motion.StandardEasing

    /** 推入进度 → 缩放（线性取值，缓动交给动画规格，保证与位移同曲线）。 */
    fun pushScale(p: Float): Float = PushStartScale + (1f - PushStartScale) * p.coerceIn(0f, 1f)

    /** 推入进度 → 纵向下落像素。 */
    fun pushOffset(p: Float, heightPx: Float): Float =
        heightPx * PushStartOffsetFraction * (1f - p.coerceIn(0f, 1f))

    /** 被覆盖进度 → 后退缩放。 */
    fun coverScale(p: Float): Float = 1f - (1f - CoverEndScale) * p.coerceIn(0f, 1f)

    /** 被覆盖进度 → 压暗 alpha。 */
    fun coverDim(p: Float): Float = CoverDim * p.coerceIn(0f, 1f)
}

/**
 * 页面推入层：浮起 + 淡入。只操作 graphicsLayer，不触发重组。
 * [progress] 从 0 到 1；[reduced] 为 true 时完全不介入。
 */
@Composable
fun Modifier.depthPageEnter(progress: () -> Float, reduced: Boolean): Modifier {
    if (reduced) return this
    return this.graphicsLayer {
        val p = progress().coerceIn(0f, 1f)
        val s = DepthMotion.pushScale(p)
        scaleX = s
        scaleY = s
        alpha = 0.45f + 0.55f * p
        translationY = DepthMotion.pushOffset(p, size.height)
        transformOrigin = TransformOrigin(0.5f, 0.5f)
    }
}

/** 被覆盖页：后退缩小 + 压暗（蒙层画在本层末尾，不额外加 Box）。 */
@Composable
fun Modifier.depthPageCovered(progress: () -> Float, reduced: Boolean): Modifier {
    if (reduced) return this
    return this
        .graphicsLayer {
            val s = DepthMotion.coverScale(progress())
            scaleX = s
            scaleY = s
            transformOrigin = TransformOrigin(0.5f, 0.5f)
        }
        .drawWithContent {
            drawContent()
            val dim = DepthMotion.coverDim(progress())
            if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
        }
}

// ── 全局底板 ───────────────────────────────────────────────────────────

/**
 * 全局纵深底板：铺在背景层之上、内容之下，给整屏一个「内容浮在空间中」的基底。
 * 单层渐变，成本可忽略；不画网格/噪点，避免抢内容。
 * 深色主题：受光侧提亮、背光侧加深 + 极淡暗角；浅色主题：只在顶部加一层极淡提亮。
 */
@Composable
fun DepthBackdrop(modifier: Modifier = Modifier) {
    val bg = MaterialTheme.colorScheme.background
    val light = LocalLightDirection.current
    val dark = bg.luminance() < 0.5f
    Box(
        modifier.drawBehind {
            if (dark) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.045f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.22f),
                        ),
                        start = Offset(size.width * (0.5f + light.x * 0.25f), 0f),
                        end = Offset(size.width * 0.5f, size.height),
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f)),
                        center = Offset(size.width * 0.5f, size.height * 0.45f),
                        radius = size.maxDimension * 0.72f,
                    ),
                )
            } else {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.5f), Color.Transparent),
                        startY = 0f,
                        endY = size.height * 0.4f,
                    ),
                )
            }
        },
    )
}

// ── 视差滚动 ───────────────────────────────────────────────────────────

/**
 * 视差滚动进度：到顶时为 0、滚过一屏时为 1。
 * 返回派生 State，只在滚动时按帧读，不触发重组。
 */
@Composable
private fun lazyScrollFraction(state: androidx.compose.foundation.lazy.LazyListState): () -> Float {
    val heightPx = remember { mutableStateOf(1f) }
    val derived = remember(state) {
        androidx.compose.runtime.derivedStateOf {
            if (state.firstVisibleItemIndex > 0) 1f
            else (state.firstVisibleItemScrollOffset / heightPx.value.coerceAtLeast(1f)).coerceIn(0f, 1f)
        }
    }
    return { derived.value }
}

/**
 * 列表滚动视差：越靠近列表顶部的内容「越远」，滚动时位移/缩放得更少；
 * 越靠下的内容「越近」，位移更快。视差差速本身就等于告诉眼睛「这两层不在同一深度」。
 *
 * 只改 graphicsLayer，不触发重组、不额外布局。减少动态效果时为原样。
 */
@Composable
fun Modifier.parallaxDepth(
    scrollFraction: () -> Float,
    /** 每单位滚动对应的额外位移比例（0.1 ≈ 10% 的视差）。 */
    amount: Float = 0.10f,
    /** 越靠近顶部缩放越小：顶部 0.985 → 底部 1.0。 */
    minScale: Float = 0.985f,
): Modifier {
    if (rememberReducedMotion()) return this
    return this.graphicsLayer {
        val f = scrollFraction().coerceIn(0f, 1f)
        translationY = -f * size.height * amount
        val s = minScale + (1f - minScale) * f
        scaleX = s
        scaleY = s
    }
}

/** [lazyScrollFraction] 的公开入口：返回 0..1 的滚动进度读取器。 */
@Composable
fun rememberLazyScrollFraction(state: androidx.compose.foundation.lazy.LazyListState): () -> Float =
    lazyScrollFraction(state)

// ── 按压抬升的外观状态 ─────────────────────────────────────────────────

/**
 * 一组「按压」外观状态的便捷封装：返回 [PressLift.lift] 读取器与要挂到组件上的 pointerInput 修饰符。
 *
 * 用法：
 * ```
 * val press = rememberPressLift(LiftSpec.Card)
 * Box(Modifier.then(press.modifier).depthSurface(lift = press.lift(), ...))
 * ```
 * 不消费任何触摸事件，点击/长按/滑动全部照常；抬起时投影变远 + 面板微放大。
 */
class PressLift internal constructor(
    val lift: () -> Float,
    val modifier: Modifier,
)

@Composable
fun rememberPressLift(spec: LiftSpec = LiftSpec.Card): PressLift {
    val reduced = rememberReducedMotion()
    val anim = remember { Animatable(0f) }
    if (reduced) return remember { PressLift({ 0f }, Modifier) }
    val mod = Modifier.pointerInput(spec) {
        // animateTo 是 suspend 函数，pointerInput 的 scope 里不能直接 suspend 调用，
        // 用 launch 起独立协程驱动动画；再次按下时新动画会顶掉旧的，天然可打断。
        coroutineScope {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                val up = launch { anim.animateTo(1f, spring(dampingRatio = spec.damping, stiffness = spec.stiffness)) }
                waitForUpOrCancellation()
                up.cancel()
                launch { anim.animateTo(0f, spring(dampingRatio = spec.damping, stiffness = spec.stiffness)) }
            }
        }
    }
    return remember(anim, mod) { PressLift({ anim.value }, mod) }
}
