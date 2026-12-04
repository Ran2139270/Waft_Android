package com.rtcomm.app.ui.common

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 伪 3D 深度系统（pseudo-3D）。
 *
 * Compose 没有真 3D 场景图，但「有纵深」的观感只依赖三件事，这里全部用绘制实现，
 * 零额外布局、零额外图层，动画期只在绘制期读写 float：
 *
 *  1. **光源方向**：光从左上打下来（[LocalLightDirection]，分量越大越靠近该方向）。
 *     表面边缘左上亮、右下暗；投影则反向投往右下。这与 Material elevation 阴影的
 *     「永远正下方」不同，所以本系统**不用 Material 阴影**表达纵深，避免两套光照打架。
 *  2. **高度轴**：[rememberLift] 的 0..1 表示面板相对「桌面」抬起的高度，
 *     同时驱动投影偏移/羽化与轻微缩放——抬得越高，影子越远越散、面板略微放大，
 *     这就是视差（parallax），也是按压反馈里「被指尖顶起来」的那一下。
 *  3. **材质层次**：玻璃面板 = 背景模糊副本 + 顶部高光渐变 + 1px 上亮下暗描边 +
 *     右下投影，叠起来像一块有厚度的毛玻璃，与 [GlassHeaderBox] 的模糊标题栏同一套语言。
 *
 * 不使用 `graphicsLayer.rotationX/rotationY`：低端机与软件层会走慢路径，
 * 与 RenderEffect 模糊叠在一起也容易糊。纵深改用「投影偏移 + 高光方向 + 微弱缩放」表达。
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

// ── 表面 ───────────────────────────────────────────────────────────────

/**
 * 伪 3D 表面：右下投影 + 顶部受光高光 + 右侧厚度暗边。
 *
 * 只负责「光照」，不负责填充/裁剪：颜色与圆角由调用方（Surface / background+clip）提供，
 * 这里所有绘制都在既有边界内完成，不会溢出父容器。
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
    return this
        .drawBehind {
            val dir = Offset(-light.x, -light.y)
            val r = radiusPx.toPx()
            val base = 2.5f.dp.toPx()
            val spread = dropDp.toPx() * lift
            val dx = dir.x * (base + spread)
            val dy = dir.y * (base + spread) * 1.15f
            val blur = 4f.dp.toPx() + 10f.dp.toPx() * lift
            val alpha = 0.10f + 0.10f * lift
            drawShadow(dx, dy, blur, alpha, r)
        }
        .drawWithContent {
            drawContent()
            val r = radiusPx.toPx()
            val hl = if (ambient.luminance() < 0.5f) {
                Color.White.copy(alpha = (0.10f - lift * 0.03f).coerceAtLeast(0.03f))
            } else {
                ambient.copy(alpha = (0.07f - lift * 0.02f).coerceAtLeast(0.02f))
            }
            val edge = 1.2f.dp.toPx()
            // 顶部高光：左端亮、右端几乎不可见（光源在左上）
            clipRect(top = 0f, bottom = edge * 3f) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(hl, Color.Transparent)),
                    topLeft = Offset.Zero,
                    size = Size(size.width, edge),
                )
            }
            // 右侧厚度暗边
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, lightShadow(ambient, hl)),
                ),
                topLeft = Offset(size.width - edge, r),
                size = Size(edge, (size.height - 2 * r).coerceAtLeast(0f)),
            )
        }
}

/** 背光侧颜色：深色主题用黑压暗，浅色主题用表面色再压一点，避免发灰。 */
private fun lightShadow(ambient: Color, light: Color): Color =
    if (ambient.luminance() < 0.5f) Color.Black.copy(alpha = 0.18f) else light.copy(alpha = light.alpha * 0.45f)

/** 画右下软投影（framework shadow layer，API 28+；低版本退化为单色圆角矩形，肉眼差别很小）。 */
internal fun DrawScope.drawShadow(dx: Float, dy: Float, blur: Float, alpha: Float, radiusPx: Float) {
    // Compose 的 DrawScope 没有 setShadowLayer 的等价 API，必须借 framework canvas。
    // 只画一块圆角矩形并让它自带阴影，不调用 save/restore（避免污染外部画布状态）。
    drawIntoCanvas { canvas ->
        val native: android.graphics.Canvas = canvas.nativeCanvas
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        if (Build.VERSION.SDK_INT >= 28) {
            paint.color = android.graphics.Color.TRANSPARENT
            paint.setShadowLayer(blur, dx, dy, (alpha.coerceIn(0f, 1f) * 255).toInt().shl(24))
        } else {
            // API 28 以下没有 setShadowLayer 的硬件加速支持，退化为一块淡色偏移块。
            paint.color = android.graphics.Color.argb((alpha.coerceIn(0f, 1f) * 255).toInt(), 0, 0, 0)
        }
        native.drawRoundRect(dx, dy, size.width + dx, size.height + dy, radiusPx, radiusPx, paint)
    }
}

// ── 玻璃面板 ───────────────────────────────────────────────────────────

/**
 * 伪 3D 玻璃面板：局部背景模糊 + 表面着色 + 顶部高光 + 受光描边 + 右下投影。
 *
 * 与 [GlassHeaderBox] 共享降级策略（SDK<31 / 低内存 / 用户关闭「减少透明」时退化为半透明着色），
 * 区别是这里额外叠了深度光照，即使关闭模糊也有「一块浮起的板」的观感。
 * 模糊是用 [Modifier.blur] 实现的**局部**离屏，只覆盖面板面积，不是全屏往返。
 *
 * @param lift 0..1，抬升量
 * @param corner 圆角
 * @param tintAlpha 着色不透明度；默认按明暗自动取
 */
@Composable
fun DepthGlassPanel(
    modifier: Modifier = Modifier,
    lift: Float = 0f,
    corner: Dp = 20.dp,
    tintAlpha: Float = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) 0.42f else 0.58f,
    blurRadius: Dp = 20.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val glassOn = rememberGlassEnabled()
    val light = LocalLightDirection.current
    val surface = MaterialTheme.colorScheme.surface
    val tint = surface.copy(alpha = tintAlpha)
    val shape: Shape = remember(corner) { RoundedCornerShape(corner) }
    val radiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { corner.toPx() }

    Box(modifier) {
        Box(
            Modifier
                .matchParentSize()
                .then(if (glassOn) Modifier.blur(blurRadius) else Modifier)
                .clip(shape)
                .drawBehind { drawRect(tint) },
        )
        // 深度光照层：投影 + 高光 + 描边
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    val dir = Offset(-light.x, -light.y)
                    val spread = 12f.dp.toPx() * lift
                    drawShadow(
                        dx = dir.x * (3f.dp.toPx() + spread),
                        dy = dir.y * (4f.dp.toPx() + spread) * 1.15f,
                        blur = 6f.dp.toPx() + 14f.dp.toPx() * lift,
                        alpha = 0.16f + 0.12f * lift,
                        radiusPx = radiusPx,
                    )
                }
                .drawWithContent {
                    drawContent()
                    // 左上高光渐变
                    val glow = (0.16f * (-light.y)).coerceIn(0f, 0.18f)
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.White.copy(alpha = glow), Color.Transparent),
                            start = Offset.Zero,
                            end = Offset(size.width * 0.4f, size.height * 0.6f),
                        ),
                    )
                    // 受光描边：左上亮 → 右下暗
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.30f - lift * 0.06f),
                                Color.White.copy(alpha = 0.10f),
                                Color.Black.copy(alpha = 0.14f),
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        ),
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                        style = Stroke(width = 1f.dp.toPx()),
                    )
                },
        )
        content()
    }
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
    /** 推入：新页从「远一点、低一点」浮到眼前。 */
    const val PushStartScale = 0.94f
    const val PushStartOffsetFraction = 0.05f
    const val PushInMs = 320
    const val PushOutMs = 260

    /** 被覆盖页后退：缩小并压暗。 */
    const val CoverEndScale = 0.94f
    const val CoverDim = 0.12f

    val PushEasing = FastOutSlowInEasing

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
 * 视差滚动进度：从 [LazyListState.payload] 里取「已经滚过多少个像素 / 屏幕高度」，
 * 交给 [Modifier.parallaxDepth] 使用。
 *
 * 返回派生 State，只在滚动时按帧读，不触发重组；到顶时为 0、滚过一屏时为 1。
 */
@Composable
private fun lazyScrollFraction(state: androidx.compose.foundation.lazy.LazyListState): () -> Float {
    val h = androidx.compose.ui.platform.LocalDensity.current
    val heightPx = remember { mutableStateOf(1f) }
    val derived = remember(state) {
        androidx.compose.runtime.derivedStateOf {
            if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / heightPx.value.coerceAtLeast(1f)).coerceIn(0f, 1f)
        }
    }
    return { derived.value }
}

/**
 * 列表滚动视差：越靠近列表顶部的内容「越远」，滚动时位移/缩放得更少；
 * 越靠下的内容「越近」，位移更快。这是伪 3D 最直观的一招——
 * 视差差速本身就等于告诉眼睛「这两层不在同一深度」。
 *
 * 只改 graphicsLayer，不触发重组、不额外布局。减少动态效果时为原样。
 *
 * @param scrollFraction 0 = 列表在顶部；1 = 已滚过一屏（用 [rememberLazyScrollFraction]）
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
