package com.rtcomm.app.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.rtcomm.app.ui.theme.Alpha
import com.rtcomm.app.ui.theme.Space

/**
 * 平板 / 折叠屏展开后的 List-Detail 双栏。
 *
 * 只依赖 `LocalConfiguration.screenWidthDp`，不引入 androidx.window 或
 * material3-adaptive（本项目不新增依赖）。手机端完全不进入这套布局：
 * 双栏开关在 [com.rtcomm.app.ui.MainScaffold] 里按「扣除导航栏后的内容宽度」判定，
 * 判定为假时走的仍是原来的 [ExpandFlow] 共享元素单栏路径。
 */
object TwoPaneSpec {
    /** 双栏的最小窗口宽度（与 Material 3「expanded」窗口档一致）。 */
    val WindowMinWidth: Dp = 840.dp

    /**
     * 左侧列表宽度区间。
     *
     * 下限 300dp 而不是 280dp：会话行固定开销约 140dp（左右内边距 28 + 头像 40 + 两处间距 20
     * + 右侧时间/角标 52），280dp 时标题只剩 ~140dp，中文会被省略到看不出是哪个会话；
     * 300dp 能留出 ~160dp，至少放得下 7~8 个汉字。
     */
    val PaneMinWidth: Dp = 300.dp
    val PaneMaxWidth: Dp = 400.dp

    /** 右侧详情最小宽度：小于它就不值得拆双栏，列表干脆占满。 */
    val DetailMinWidth: Dp = 420.dp

    /** 中间分隔线。 */
    val DividerWidth: Dp = 1.dp

    /**
     * 兜底分支的宽度下限（口径 C）。
     *
     * 双栏不是「窗口够宽就上」，而是「左右两栏各自可用才是双栏」：
     *  - 只认 840dp：rail 存在时必须 924dp 窗口才进双栏，把小尺寸平板推开了；
     *  - 只认「左栏最小 + 右栏最小」(= 300 + 420 + 1 = 721dp)：小尺寸平板会被放进来，
     *    而且门槛太贴近「刚好够用」，边缘宽度下观感毛刺。
     * 取两者较大者 = 740dp：既保留小尺寸平板的双栏能力，又留出一段余量
     * （阈值处左栏 300dp、右栏 439dp，两栏都还宽松）。
     */
    val FallbackMinWidth: Dp
        get() = maxOf(PaneMinWidth + DetailMinWidth + DividerWidth, WindowMinWidth - 100.dp)
}

/**
 * 双栏判定：传入**已经扣掉 NavigationRail** 的内容区宽度。
 *
 * 规则：
 *  1. 内容宽度 ≥ [TwoPaneSpec.WindowMinWidth]（840dp）→ 双栏。840 是本任务的既定门槛；
 *  2. 否则再用兜底分支 [TwoPaneSpec.FallbackMinWidth]（= max(721, 740) = 740dp）判定，
 *     覆盖「窗口总宽略小于 840、但左右两栏依然各自够用」的小尺寸平板/折叠屏
 *     （对应窗口约 824dp 起）；
 *  3. 再窄一律单栏，手机行为完全不变。
 *
 * 注意：不要为兜底分支额外加「横向/竖屏」条件——C 口径下门槛已是 740dp，
 * 典型横屏手机（756×360，内容宽 672dp）差得远，本来就进不来。
 *
 * @param availableWidth 已扣除 rail 后的内容区宽度。
 */
fun twoPaneEnabled(availableWidth: Dp): Boolean =
    availableWidth >= TwoPaneSpec.WindowMinWidth ||
        availableWidth >= TwoPaneSpec.FallbackMinWidth

/**
 * 计算左栏宽度：取可用宽度的 35%，夹在 [TwoPaneSpec.PaneMinWidth]±[TwoPaneSpec.PaneMaxWidth]，
 * 且必须给右栏留够 [TwoPaneSpec.DetailMinWidth]。结果按 1dp 取整，
 * 避免亚像素宽度让分隔线与两侧内容之间出现半透明缝。
 */
fun twoPaneListWidth(availableWidth: Dp, enabled: Boolean): Dp {
    if (!enabled) return availableWidth
    val preferred = availableWidth * 0.35f
    val maxAllowed = (availableWidth - TwoPaneSpec.DetailMinWidth - TwoPaneSpec.DividerWidth)
        .coerceAtLeast(TwoPaneSpec.PaneMinWidth)
    val width = preferred
        .coerceAtMost(TwoPaneSpec.PaneMaxWidth)
        .coerceAtMost(maxAllowed)
        .coerceAtLeast(TwoPaneSpec.PaneMinWidth)
        .coerceAtMost(availableWidth)
    return width.value.toInt().dp
}

/**
 * 双栏容器：左列表 / 1dp 分隔线 / 右详情。
 *
 * 左栏宽度用 [BoxWithConstraints] 按**实际可用宽度**现算，而不是把 MainScaffold 的
 * screenWidthDp 直接透传下来——这样 rail 宽度变更、分屏、测试注入的窄窗口都不会让
 * 左右两栏挤出边界。
 *
 * **自兜底**：即便调用方（MainScaffold）判定为双栏，只要本组件实际拿到的宽度又窄回
 * 单栏门槛以下（用户把应用拖成小窗、折叠屏折回、分屏拖动中），这里会自己退回「整宽只画列表」，
 * 不会出现「左栏定死 + 右栏被挤成一条」的错位。
 *
 * 右栏切换转场由调用方用 [PaneSwitch] 负责，这里只管容器与分隔线，
 * 全程不参与 [ExpandFlow] 的共享元素展开。
 *
 * @param placeholder 右栏无内容时的提示文案；null 表示右栏保持空白
 * @param list 左栏（列表）
 * @param detail 右栏（详情）；null 或 [detailVisible] 返回 false 时展示 [placeholder]
 * @param detailVisible 右栏是否有实际内容（例如 selectedId != null）。读取该 lambda 是绘制外的
 *   普通调用，不触发额外重组，随调用方状态变化自然刷新。
 */
@Composable
fun TwoPaneLayout(
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    list: @Composable () -> Unit,
    detail: (@Composable () -> Unit)?,
    detailVisible: (() -> Boolean)? = null,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        // 宽度中途跌破门槛时退化为单栏：此时只在整宽展示列表，右栏不参与布局。
        // 列表与右栏各自的组合是分开的，退化不会把右栏状态（聊天草稿/滚动）打散到不可见处。
        if (!twoPaneEnabled(maxWidth)) {
            Box(Modifier.fillMaxSize()) { list() }
            return@BoxWithConstraints
        }
        val listWidth = twoPaneListWidth(maxWidth, enabled = true)
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.width(listWidth).fillMaxHeight()) { list() }
            PaneDivider()
            Box(Modifier.weight(1f).fillMaxHeight()) {
                // 注意：detail 常是「非 null 的 lambda，内部按 selectedId 决定画什么」。
                // 不能只看 detail 是否为 null 判断占位——否则首次进入双栏、还没选中任何会话时，
                // 右栏会是一片空白（用户不知道要点左边）。这里额外接受 detailVisible 显式信号。
                val showDetail = detail != null && (detailVisible?.invoke() ?: true)
                if (showDetail) detail!!.invoke() else if (placeholder != null) PanePlaceholder(placeholder)
            }
        }
    }
}

/** 两栏之间的 1dp 分隔线：outlineVariant 淡化后绘制，跟随主题。 */
@Composable
fun PaneDivider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .width(TwoPaneSpec.DividerWidth)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = Alpha.divider)),
    )
}

/** 右栏无内容时的占位态（平板首屏：「从左侧选择一个会话」）。 */
@Composable
private fun PanePlaceholder(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // 一枚淡化的对话图标，让空白右栏有明确的「这里是详情区」的语义，而不只是一行小字。
        Icon(
            imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.Chat,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = Alpha.hairline),
            modifier = Modifier.size(64.dp),
        )
        androidx.compose.foundation.layout.Spacer(Modifier.height(Space.md))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xl),
        )
    }
}

/**
 * 右栏切换转场：内容 key 变化时「淡入 + 轻微上浮」，减少动态效果时直接瞬时呈现。
 *
 * 与 [ExpandFlow] 的整屏共享元素展开相互独立——双栏模式不走 ExpandFlow，
 * 右栏始终常驻，只在切换会话 / 机器人时做这一次轻量转场。
 * 首次组合不做入场（直接呈现），避免「进页面时右栏自己闪一下」。
 */
@Composable
fun PaneSwitch(
    key: Any?,
    modifier: Modifier = Modifier,
    durationMs: Int = 180,
    /**
     * 右栏内容。**必须**用回调参数 `targetState` 构造内容，不能闭包捕获外层的 key：
     * AnimatedContent 在切换期间会同时组合「新内容」和「旧内容」两帧，
     * 若旧内容那帧也去读外层最新的 key，就会用新会话把旧会话重绘一遍（串页/闪烁）。
     */
    content: @Composable (targetState: Any?) -> Unit,
) {
    val reduced = rememberReducedMotion()
    AnimatedContent(
        targetState = key,
        modifier = modifier,
        transitionSpec = {
            if (reduced) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                // slideInVertically 的 spec 是 FiniteAnimationSpec<IntOffset>，与 fadeIn 的
                // FiniteAnimationSpec<Float> 不能共用一个变量，必须各写各的。
                (fadeIn(tween(durationMs, easing = Motion.StandardEasing)) +
                    slideInVertically(tween(durationMs, easing = Motion.EmphasizedEasing)) { it / 32 }) togetherWith
                    fadeOut(tween(durationMs / 2, easing = Motion.StandardEasing))
            }
        },
        label = "pane-switch",
    ) { targetState -> content(targetState) }
}

/**
 * 双栏模式下的嵌套滚动桥：把内层列表滚到顶部后的下拉动作直接交给外层
 * PullToRefreshBox，内层列表本身因此没有任何回弹/拖拽位移。
 *
 * 仅双栏列表使用；手机端列表保持原有下拉刷新手感（内层收回 → 外层接管的下沉动画），
 * 所以不把它做进默认路径。
 */
val TopOnlyNestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput) available else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity = available
}
