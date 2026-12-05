package com.rtcomm.app.ui.common

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput

/**
 * 全局「减少动态效果」开关。
 *
 * 由 [com.rtcomm.app.ui.theme.RtcommTheme] 在根部提供一次，
 * 组件直接读取即可。之前每个组件/每个列表项都调用 `Format.animationsReduced(context)`，
 * 会反复读 `Settings.Global`（列表项里是每行一次），既慢又容易不一致。
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** 读取全局减少动态效果标记（主题根部已注入）。 */
@Composable
fun rememberReducedMotion(): Boolean = LocalReducedMotion.current

/**
 * 气泡圆角样式（small/medium/large），由主题根部注入一次。
 * 之前每个气泡都 `AppState.bubbleCorner.collectAsState()`，长列表里每条消息一个订阅；
 * 圆角属于全局主题，用 CompositionLocal 下发即可，无需逐条订阅。
 */
val LocalBubbleCorner = staticCompositionLocalOf { "medium" }

/**
 * 全局「减少透明 / 毛玻璃」开关，由主题根部注入一次。
 * true = 关闭实时高斯模糊，标题栏退化为纯半透明着色（省一次全屏离屏合成 + 模糊）。
 */
val LocalReduceTransparency = staticCompositionLocalOf { false }

/**
 * App-wide motion durations. Keep transitions short enough to acknowledge an action
 * without delaying the next interaction.
 */
data class MotionSpec(
    val reduced: Boolean,
    val quick: Int,
    val standard: Int,
    val emphasized: Int,
)

@Composable
fun rememberMotionSpec(): MotionSpec {
    val reduced = LocalReducedMotion.current
    return remember(reduced) {
        MotionSpec(
            reduced = reduced,
            quick = if (reduced) 0 else Motion.Quick,
            standard = if (reduced) 0 else Motion.Standard,
            emphasized = if (reduced) 0 else Motion.Emphasized,
        )
    }
}

/**
 * 统一动效常量。所有时长/缓动集中在这里，避免各页面各写一套数字。
 * 时长参考 Material Motion：短反馈 ~120ms，常规过渡 ~200ms，强调 ~280-400ms。
 */
object Motion {
    const val Quick = 120
    const val Standard = 200
    const val Emphasized = 280
    const val Expand = 400

    /** 顶层 Tab 交叉淡入淡出：出入等时长，稍长于 [Standard] 以让交叠更顺滑。 */
    const val TabCrossfade = 220

    /**
     * 交互反馈弹簧参数：用于按压、选中、开关、发送键等可被快速打断的动作。
     * 阻尼略高（≈0.82）几乎不回弹，只让反馈“活”起来，不显得玩具化。
     */
    const val SpringDamping = 0.82f
    const val SpringStiffness = 900f

    /** 稍柔和的弹簧：用于尺寸/位置强调（展开、切换指示器），允许轻微回弹。 */
    const val SpringGentleDamping = 0.72f
    const val SpringGentleStiffness = 420f

    /**
     * 弹层进场弹簧：对话框 / bottom sheet 的「浮上来」手感。
     * 临界阻尼（1.0）不参与回弹——弹层是承重面，抖一下会显得廉价；
     * 刚度偏低，让 0.92→1.0 的缩放与 8dp 上浮有约 300ms 的落地缓和。
     */
    const val SpringEnterDamping = 1f
    const val SpringEnterStiffness = 380f

    /** 页面级移位的比例常量：位移量 = 屏宽/屏高 × 该比例。集中在这里，避免各写 1/4、1/8。 */
    const val PageParallaxFraction = 0.18f

    /** 被覆盖页的压暗上限：压太多会让人以为页面变灰失效，0.12 只做「退后一层」的暗示。 */
    const val PageCoveredDim = 0.12f

    /** 标准缓动（加速后减速）。 */
    val StandardEasing: Easing = FastOutSlowInEasing

    /** 强调出场：起步稍快、落位柔和。 */
    val EmphasizedEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** 进场：缓慢起步。 */
    val EnterEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** 出场：快速离开。 */
    val ExitEasing: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** 按减少动态效果降级时长。 */
    fun duration(reduced: Boolean, ms: Int): Int = if (reduced) 0 else ms

    // ── 页面转场规格（纯数值，无 Compose 依赖，供 MainScaffold / 各页直接引用） ──────

    /** 详情页推进：入场时长（淡入 + shared-axis X + 0.96→1 缩放）。 */
    const val PageEnter = 220

    /** 详情页退场时长：比入场略短，让「返回」干脆利落。 */
    const val PageExit = 180

    /** 页面进入时的初始缩放：0.96 → 1.0，只做「扑面而来」的一点点纵深，不做整页放大。 */
    const val PageEnterScale = 0.96f

    /** Tab 交叉淡变的纵向微位移上限（dp）：2–4dp，够感知方向又不产生「翻页」错觉。 */
    const val TabShift = 3

    /** 弹窗进场：缩放起点 0.92 → 1.0。 */
    const val DialogEnterScale = 0.92f

    /** 弹层退场时长（ms）：约进场的 60%，退场必须「利落」。 */
    const val DialogExit = 140

    /** 弹窗进场：上浮距离（dp），与缩放叠加形成「从下方抬起」。 */
    const val DialogRise = 8

    /** 舞台进入/退出的位移距离（dp）：状态切换时的轻微纵向滑动。 */
    const val StageShift = 8

    /**
     * 页面推进的缩放动画目标：减少动态效果时为静止值（不建动画）。
     * 返回 `(initial, target)`，调用方断言 `initial == target` 即视为「无动画」。
     */
    fun pageEnterScale(reduced: Boolean): Pair<Float, Float> =
        if (reduced) 1f to 1f else PageEnterScale to 1f

    /** Tab 切换的纵向微位移目标（dp）：减少动态效果时为 0。 */
    fun tabShift(reduced: Boolean): Float = if (reduced) 0f else TabShift.toFloat()

    /** 弹窗进场的缩放起点：减少动态效果时为 1（无缩放）。 */
    fun dialogEnterScale(reduced: Boolean): Float = if (reduced) 1f else DialogEnterScale

    /** 弹窗进场的上浮距离（dp）：减少动态效果时为 0。 */
    fun dialogRise(reduced: Boolean): Float = if (reduced) 0f else DialogRise.toFloat()

    /**
     * 「页面推进」的统一规格，由 [pageTransition] 生成：
     * 进入/返回严格互逆，减小动态效果时退化为零位移 / 无缩放 / 0 时长。
     * 供 MainScaffold 的 NavHost `enterTransition` / `popExitTransition` 直接消费。
     */
    data class PageTransition(
        val enterDuration: Int,
        val exitDuration: Int,
        val enterSlide: Float,
        val exitSlide: Float,
        val enterScaleFrom: Float,
        val enterScaleTo: Float,
        val parallax: Float,
    )

    /** 详情页推进规格；[reduced] 时所有数值退化为 0 位移 / 1 缩放 / 0 时长。 */
    fun pageTransition(reduced: Boolean): PageTransition = if (reduced) {
        PageTransition(
            enterDuration = 0,
            exitDuration = 0,
            enterSlide = 0f,
            exitSlide = 0f,
            enterScaleFrom = 1f,
            enterScaleTo = 1f,
            parallax = 0f,
        )
    } else {
        PageTransition(
            enterDuration = PageEnter,
            exitDuration = PageExit,
            enterSlide = 1f,
            exitSlide = 1f,
            enterScaleFrom = PageEnterScale,
            enterScaleTo = 1f,
            parallax = PageParallaxFraction,
        )
    }
}

/**
 * A small, low-cost press acknowledgement for cards and bubbles. It observes pointer
 * input without consuming it, therefore click, long-press and drag gestures still work.
 */
@Composable
fun Modifier.motionPress(pressedScale: Float = 0.985f): Modifier {
    // 用可组合扩展而不是 Modifier.composed{}：后者不可跳过（skippable），
    // 在长列表里每个气泡/卡片都会走一遍 composition。
    val motion = rememberMotionSpec()
    if (motion.reduced) return this
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Motion.SpringDamping,
            stiffness = Motion.SpringStiffness,
        ),
        label = "pressScale",
    )
    return this.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            pressed = true
            waitForUpOrCancellation()
            pressed = false
        }
    }.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// 页面 / 弹窗转场规格
//
// 下面全部是 **@Composable-free 的纯函数**：只吃 `reduced: Boolean`，吐
// `EnterTransition` / `ExitTransition` / `FiniteAnimationSpec`，不读 CompositionLocal、
// 不建 State。因此可以在 NavHost / Dialog / 任意地方直接调用，也可以被单测覆盖。
//
// 统一原则：
//   1. 减速动态（paused）时一律返回 `None` / 0 时长，绝不「靠 alpha 掩盖」；
//   2. 进入与返回严格互逆（进入 slide +1，返回 slide +1），方向感一致；
//   3. 页面动画的缩放与位移都由 Compose 的 transition 层驱动（NavHost 的
//      AnimatedContent / AnimatedVisibility 内部即 graphicsLayer），不额外建图层。
// ══════════════════════════════════════════════════════════════════════════════

/** 页面推进（shared-axis X + 淡入 + 0.96→1 轻微放大）——详情页新推入时使用。 */
fun sharedAxisXEnter(reduced: Boolean): EnterTransition {
    val spec = Motion.pageTransition(reduced)
    if (reduced) return EnterTransition.None
    return fadeIn(tween(spec.enterDuration, easing = Motion.StandardEasing)) +
        slideInHorizontally(
            animationSpec = tween(spec.enterDuration, easing = Motion.EmphasizedEasing),
        ) { it } +
        scaleIn(
            animationSpec = tween(spec.enterDuration, easing = Motion.StandardEasing),
            initialScale = spec.enterScaleFrom,
            transformOrigin = TransformOrigin(0.5f, 0.5f),
        )
}

/** 页面返回：当前页向右滑出（时长更短），与 [sharedAxisXEnter] 互逆。 */
fun sharedAxisXExit(reduced: Boolean): ExitTransition {
    val spec = Motion.pageTransition(reduced)
    if (reduced) return ExitTransition.None
    return fadeOut(tween(spec.exitDuration, easing = Motion.StandardEasing)) +
        slideOutHorizontally(
            animationSpec = tween(spec.exitDuration, easing = Motion.EmphasizedEasing),
        ) { it } +
        scaleOut(
            animationSpec = tween(spec.exitDuration, easing = Motion.StandardEasing),
            targetScale = spec.enterScaleFrom,
            transformOrigin = TransformOrigin(0.5f, 0.5f),
        )
}

/** 被覆盖的页面：向左退一小段（视差），并轻微缩到 0.96，形成纵深。 */
fun sharedAxisXCoveredExit(reduced: Boolean): ExitTransition {
    val spec = Motion.pageTransition(reduced)
    if (reduced) return ExitTransition.None
    return fadeOut(tween(spec.enterDuration, easing = Motion.StandardEasing)) +
        slideOutHorizontally(
            animationSpec = tween(spec.enterDuration, easing = Motion.StandardEasing),
        ) { -(it * spec.parallax).toInt() } +
        scaleOut(
            animationSpec = tween(spec.enterDuration, easing = Motion.StandardEasing),
            targetScale = spec.enterScaleFrom,
            transformOrigin = TransformOrigin(0.5f, 0.5f),
        )
}

/** 返回时被露出的页面：从左侧小幅滑回原位并放大回 1.0。 */
fun sharedAxisXRevealEnter(reduced: Boolean): EnterTransition {
    val spec = Motion.pageTransition(reduced)
    if (reduced) return EnterTransition.None
    return fadeIn(tween(spec.enterDuration, easing = Motion.StandardEasing)) +
        slideInHorizontally(
            animationSpec = tween(spec.enterDuration, easing = Motion.EmphasizedEasing),
        ) { -(it * spec.parallax).toInt() } +
        scaleIn(
            animationSpec = tween(spec.enterDuration, easing = Motion.StandardEasing),
            initialScale = spec.enterScaleFrom,
            transformOrigin = TransformOrigin(0.5f, 0.5f),
        )
}

/**
 * 顶层 Tab 切换：只做交叉淡变 + 纵向微位移（2–4dp），不做横向滑入。
 *
 * Tab 之间没有层级关系，横向滑动会误导方向感；纵向微位移只是让「新旧画面」
 * 在交叠时有一点错位感，比纯 alpha 更「厚」。出入时长一致才算真正的交叉淡变。
 *
 * @param upward true = 新页从下方 3dp 升上来（Tab 切换用这种）；false = 从上方落下。
 */
fun tabCrossfadeEnter(reduced: Boolean, upward: Boolean = true): EnterTransition {
    if (reduced) return EnterTransition.None
    val easing = Motion.StandardEasing
    return fadeIn(tween(Motion.TabCrossfade, easing = easing)) +
        slideInVertically(animationSpec = tween(Motion.TabCrossfade, easing = easing)) {
            Motion.TabShift * (if (upward) 1 else -1)
        }
}

/** [tabCrossfadeEnter] 的对称退场。 */
fun tabCrossfadeExit(reduced: Boolean, upward: Boolean = true): ExitTransition {
    if (reduced) return ExitTransition.None
    val easing = Motion.StandardEasing
    return fadeOut(tween(Motion.TabCrossfade, easing = easing)) +
        slideOutVertically(animationSpec = tween(Motion.TabCrossfade, easing = easing)) {
            Motion.TabShift * (if (upward) -1 else 1)
        }
}

/**
 * 弹窗/弹层进场弹簧（淡入 + 0.92→1 缩放 + 8dp 上浮）。
 *
 * 给 `DialogAppear` 以及任何「自绘浮层」复用；减少动态效果时返回 0 时长 tween，
 * 调用方拿到的目标值也会退化为静止值，因此不会出现「原地空转」的动画。
 */
fun dialogEnterSpec(reduced: Boolean): FiniteAnimationSpec<Float> =
    if (reduced) {
        tween(durationMillis = 0)
    } else {
        spring(
            dampingRatio = Motion.SpringEnterDamping,
            stiffness = Motion.SpringEnterStiffness,
        )
    }

/**
 * 弹层**退场**规格：比进场更快、更「利落」。
 *
 * 退场不能用弹簧：阻尼弹簧在归零时会「过冲再回弹」，表现为弹窗已经该消失时又弹回来一下。
 * 所以退场用短 tween + 出场缓动（[Motion.ExitEasing]，先快后慢），时长约进场的 60%。
 * 减少动态效果时为 0ms。
 */
fun dialogExitSpec(reduced: Boolean): FiniteAnimationSpec<Float> =
    if (reduced) {
        tween(durationMillis = 0)
    } else {
        tween(durationMillis = Motion.DialogExit, easing = Motion.ExitEasing)
    }

// ══════════════════════════════════════════════════════════════════════════════
// Material 3 官方 MotionScheme 接入
//
// material3 1.5.0 的 MaterialTheme 新增 motionScheme 参数，一次覆盖 62 个 M3 组件
//（ModalBottomSheet / Chip / FAB / 各类状态切换）的内置动效，不必逐个组件调参。
// 本 App 统一注入 expressive()；减少动态效果时注入全 0ms 的退化版本——
// 这也是 material3 1.5.0 下让 ModalBottomSheet 在 reduced-motion 下静止的正确做法
//（该版本仍没有 sheetMotionEnabled 参数，见 ANDROID.md §11.3.2 的结论）。
// ══════════════════════════════════════════════════════════════════════════════

/** 全 0ms：所有 M3 组件内置动效瞬时到位（减少动态效果时使用）。 */
private object InstantMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = tween<T>(durationMillis = 0)
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = tween<T>(durationMillis = 0)
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = tween<T>(durationMillis = 0)
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = tween<T>(durationMillis = 0)
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = tween<T>(durationMillis = 0)
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = tween<T>(durationMillis = 0)
}

/**
 * 当前主题应注入的官方 MotionScheme。
 *
 * - 正常：`MotionScheme.expressive()` —— M3 Expressive 的弹性、有方向的默认动效；
 * - 减少动态效果：全 0ms 退化版，保证任何 M3 组件都不再自己动。
 *
 * 只该由 [com.rtcomm.app.ui.theme.RtcommTheme] 在根部调用一次。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberMotionScheme(): MotionScheme {
    val reduced = LocalReducedMotion.current
    return remember(reduced) { if (reduced) InstantMotionScheme else MotionScheme.expressive() }
}
