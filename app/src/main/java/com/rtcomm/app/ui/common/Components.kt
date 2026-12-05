package com.rtcomm.app.ui.common

import com.rtcomm.app.ui.theme.Corner

import com.rtcomm.app.ui.theme.Alpha
import com.rtcomm.app.ui.theme.Elevation
import com.rtcomm.app.ui.theme.Space
import com.rtcomm.app.R

import androidx.compose.ui.res.stringResource

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.rtcomm.app.data.Api
import com.rtcomm.app.data.WsState
import com.rtcomm.app.ui.theme.AppColors

/** 群头像堆叠所需的最小信息。 */
data class AvatarSeed(val name: String, val avatarUrl: String? = null)

private fun colorFor(seed: String): Color {
    if (seed.isEmpty()) return AppColors.AvatarPalette[0]
    val idx = (seed.hashCode() and 0x7fffffff) % AppColors.AvatarPalette.size
    return AppColors.AvatarPalette[idx]
}

private fun initials(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?"
    return trimmed.first().uppercaseChar().toString()
}

/** 拼出可加载的头像完整地址；空串/相对路径都能处理。 */
/**
 * 是否使用圆角方形头像。由主题根部注入一次，避免每个头像各自订阅 StateFlow
 * （长列表里每行一个订阅会带来可观开销，也是会话列表滚动卡顿的诱因）。
 */
val LocalRoundedAvatars = androidx.compose.runtime.staticCompositionLocalOf { false }

private fun avatarRequest(context: android.content.Context, avatarUrl: String?): ImageRequest? =
    avatarUrl?.takeIf { it.isNotBlank() }?.let { path ->
        val full = if (path.startsWith("http")) path else Api.baseUrl.trimEnd('/') + path
        ImageRequest.Builder(context).data(full).crossfade(150).build()
    }

/**
 * 首字母头像（无网络图片依赖），可选在线小圆点、机器人标记与自定义头像。
 *
 * [group] 非空时渲染群头像：把成员头像拼成 2×2 网格（最多 4 个），
 * 与 QQ/微信的群聊头像一致；没有成员头像时退回首字母。
 * [onClick] 非空时整块可点击（用于打开头像查看/修改弹层）。
 */
@Composable
fun InitialsAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    online: Boolean? = null,
    isBot: Boolean = false,
    /** 自定义头像地址（相对 `/api/...` 或完整 URL）；为空时显示首字母。 */
    avatarUrl: String? = null,
    /** 群头像成员列表；非空时忽略 [avatarUrl] 走拼图。 */
    group: List<AvatarSeed>? = null,
    onClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val roundedAvatars = LocalRoundedAvatars.current
    val avatarShape: androidx.compose.ui.graphics.Shape =
        if (roundedAvatars) RoundedCornerShape(size * 0.3f) else CircleShape
    // 可点击头像必须带可读标签与按钮角色，否则 TalkBack 会读成「未命名的可点区域」。
    val clickModifier = if (onClick != null) {
        Modifier
            .clickable(onClickLabel = "查看头像", role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name }
    } else {
        Modifier
    }
    Box(modifier = modifier.size(size).then(clickModifier)) {
        val groupCover = remember(avatarUrl) { avatarRequest(context, avatarUrl) }
        if (group != null && group.isNotEmpty()) {
            // 群已设置自定义头像时优先展示，否则回退成员拼图。
            GroupAvatar(members = group, size = size, cover = groupCover)
        } else {
            val avatarModel = remember(avatarUrl) { avatarRequest(context, avatarUrl) }
            Box(
                Modifier.size(size).clip(avatarShape).background(colorFor(name)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isBot) "\uD83E\uDD16" else initials(name),
                    color = com.rtcomm.app.ui.theme.onAvatarColor(colorFor(name)),
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.42f).sp,
                )
            }
            // 自定义头像覆盖在首字母之上；加载失败/未完成时自然露出首字母兜底。
            if (avatarModel != null) {
                AsyncImage(
                    model = avatarModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize().clip(avatarShape),
                )
            }
        }
        if (online != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.28f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .semantics { contentDescription = if (online) "在线" else "离线" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(size * 0.20f)
                        .clip(CircleShape)
                        .background(if (online) AppColors.Online else AppColors.Offline),
                )
            }
        }
    }
}

/** 群头像：最多 4 个成员头像的 2×2 拼图；设置了自定义群头像时直接显示整图。 */
@Composable
private fun GroupAvatar(members: List<AvatarSeed>, size: Dp, cover: Any? = null) {
    val context = LocalContext.current
    val roundedAvatars = LocalRoundedAvatars.current
    val avatarShape: androidx.compose.ui.graphics.Shape =
        if (roundedAvatars) RoundedCornerShape(size * 0.3f) else CircleShape
    val shown = members.take(4)
    Box(Modifier.size(size).clip(avatarShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (cover != null) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
        Column(Modifier.fillMaxSize()) {
            for (row in 0 until 2) {
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    for (col in 0 until 2) {
                        val idx = row * 2 + col
                        val seed = shown.getOrNull(idx)
                        Box(
                            Modifier.weight(1f).fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (seed == null) {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
                            } else {
                                val req = remember(seed.avatarUrl) { avatarRequest(context, seed.avatarUrl) }
                                Box(
                                    Modifier.fillMaxSize().background(colorFor(seed.name)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        initials(seed.name),
                                        color = com.rtcomm.app.ui.theme.onAvatarColor(colorFor(seed.name)),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = (size.value * 0.20f).sp,
                                    )
                                }
                                if (req != null) {
                                    AsyncImage(
                                        model = req,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

/** 只读元信息标签（provider / personality / 在线状态等），不可点击，避免误导。 */
@Composable
fun MetadataTag(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceVariant,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(color = container, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** 空状态：图标 + 标题 + 副标题，淡入。 */
@Composable
fun EmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val reducedMotion = rememberReducedMotion()
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(visible = true, enter = fadeIn(tween(if (reducedMotion) 0 else 240))) {
            // 图标/标题/副标题合并成一个语义节点，TalkBack 读一句完整描述而不是逐段跳。
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.semantics(mergeDescendants = true) {},
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Space.md))
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(Space.xs))
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                if (action != null) { Spacer(Modifier.height(Space.lg)); action() }
            }
        }
    }
}

/**
 * 列表加载骨架屏：几条占位行 + 缓慢扫过的微光，代替单个转圈。
 * 骨架贴合列表行结构（头像圆 + 两行文本），内容出现时视觉更连续。
 */
@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    // 减弱动画时根本不启动无限动画（旧实现只是把值固定，动画仍在后台空转）。
    // 保持为 State：在绘制期读取，动画每帧只重绘、不重组。
    val progress: State<Float> = if (reduced) {
        remember { mutableStateOf(0.35f) }
    } else {
        val transition = rememberInfiniteTransition(label = "skeleton")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
            label = "skeleton-sweep",
        )
    }
    val base = MaterialTheme.colorScheme.surfaceVariant
    val highlight = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)

    // 微光画在 drawWithCache 里：进度在绘制期读取，Brush 按尺寸缓存，避免每帧重组+重建 Brush。
    fun Modifier.shimmer(shape: Shape): Modifier = this
        .clip(shape)
        .drawWithCache {
            onDrawBehind {
                val p = progress.value
                val w = size.width
                val cx = (p * 2f - 0.5f) * w
                drawRect(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        colors = listOf(base, highlight, base),
                        start = androidx.compose.ui.geometry.Offset(cx - w / 2f, 0f),
                        end = androidx.compose.ui.geometry.Offset(cx + w / 2f, size.height),
                    ),
                )
            }
        }

    Column(modifier.fillMaxSize().padding(top = 6.dp)) {
        // 骨架屏之上叠一条官方 Material 3 线性波纹进度条：
        // 骨架只说明「结构会长这样」，波纹才明确告诉用户「正在加载」。
        WaftWavyLine(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            amplitude = 0.7f,
        )
        repeat(7) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).shimmer(CircleShape))
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth(0.55f).height(14.dp).shimmer(RoundedCornerShape(7.dp)))
                    Spacer(Modifier.height(Space.sm))
                    Box(Modifier.fillMaxWidth(0.82f).height(11.dp).shimmer(RoundedCornerShape(Corner.chip)))
                }
            }
        }
    }
}

/**
 * 错误横幅：出现时轻微 shake 强调，可附重试 / 关闭。
 *
 * [message] 允许为 null，**调用点必须常驻组合**（不要再用 `if (err != null)` 包住它）：
 * 内部用 `AnimatedVisibility` 驱动淡入 + 展开 / 淡出 + 收起，错误消失时才会有退场动画。
 * 之前 12/13 个调用点用条件组合，把 `visible` 置 false 的瞬间整棵子树被卸载，
 * 退场从结构上不可能发生——与已修复的 `DialogAppear` 是同一类问题。
 *
 * [onDismiss] 传了就显示关闭按钮，供「没有重试入口」的错误使用。
 */
@Composable
fun ErrorBanner(
    message: String?,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean? = null,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val motionReduced = reducedMotion ?: rememberReducedMotion()
    val offsetX = remember { Animatable(0f) }
    // 退场期间 message 已变 null，仍需要上一段文案把横幅画完，避免文字先消失再收起。
    var lastMessage by remember { mutableStateOf(message.orEmpty()) }
    if (!message.isNullOrBlank()) lastMessage = message
    LaunchedEffect(message) {
        if (motionReduced || message.isNullOrBlank()) return@LaunchedEffect
        val steps = listOf(-8f, 8f, -6f, 6f, -3f, 3f, 0f)
        for (s in steps) offsetX.animateTo(s, tween(45, easing = LinearEasing))
    }
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(tween(if (motionReduced) 0 else 180)) +
            expandVertically(tween(if (motionReduced) 0 else 220)),
        exit = fadeOut(tween(if (motionReduced) 0 else 140)) +
            shrinkVertically(tween(if (motionReduced) 0 else 180)),
    ) {
        Row(
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(Corner.thumb))
                .background(MaterialTheme.colorScheme.errorContainer)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .offset(x = offsetX.value.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                lastMessage,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** 连接状态胶囊（颜色随状态过渡）。 */
@Composable
fun ConnectionChip(state: WsState, modifier: Modifier = Modifier) {
    val reducedMotion = rememberReducedMotion()
    val (label, dot) = when (state) {
        WsState.Connected -> stringResource(R.string.status_online) to AppColors.Online
        WsState.Connecting -> "连接中" to AppColors.Warning
        WsState.Disconnected -> stringResource(R.string.status_offline) to AppColors.Offline
    }
    val animColor by animateColorAsState(dot, tween(if (reducedMotion) 0 else 220), label = "conn")
    // 视觉尺寸不变（胶囊约 24dp 高），但整行撑到 48dp 的最小触控高度，
    // 并把热区横向量补偿回去：胶囊本身仍是 10dp 内距，不能因为放大热区而显胖。
    // 断网时这是全 App 唯一的手动重连入口，之前实际可点高度约 24dp，最难点中。
    Row(
        modifier
            .heightIn(min = 48.dp)
            .then(
                // 连接中对齐：已连接时不可点（避免无意义操作），也不占用无障碍焦点。
                if (state != WsState.Connected) {
                    Modifier.clickable(
                        onClickLabel = "重新连接",
                        onClick = { com.rtcomm.app.ws.WsClient.start() },
                    )
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(animColor))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 三点“正在输入 / AI 生成中”动画。 */
@Composable
fun TypingDots(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    reducedMotion: Boolean = false,
) {
    if (reducedMotion) {
        Text("…", modifier = modifier, color = color)
        return
    }
    val transition = rememberInfiniteTransition(label = "typing")
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        for (i in 0..2) {
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(600, delayMillis = i * 160, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot$i",
            )
            Box(
                Modifier
                    .padding(horizontal = 2.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = alpha)),
            )
        }
    }
}

/**
 * 统一对话框：在平台 `Dialog` 之上自绘，提供「淡入 + 轻微放大」的入场动画。
 *
 * 平台 `AlertDialog` 的出现动画由系统窗口决定、无法自定义；这里用 [DialogAppear]
 * 包裹自绘 Surface，让兑换、确认、表单等弹窗都有统一的入场手感。
 * 参数与 Material3 `AlertDialog` 的基础用法保持一致，便于替换。
 */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = RoundedCornerShape(Corner.extra),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    // ── 退场编排（关键）───────────────────────────────────────────────
    // 调用方都是 if (show) { AppAlertDialog(...) } 这种「按需挂载」写法：它们把 show 置 false
    // 的瞬间，本组件连同整个 Dialog 窗口就被卸载了，窗口里的退场动画根本没机会播。
    //
    // 所以窗口的生命周期必须由本组件自己持有：
    //   1. 首次组合 → 开窗；此后无论父级是否还在，都保持窗口存在（seen=true 记住这件事）；
    //   2. 收到关闭请求（onDismissRequest / 返回键 / 点外部）→ 只播退场，不立刻关窗；
    //   3. 退场播完 → 调用父级的 onDismissRequest 让它把 show 置 false，同时关窗。
    //
    // 副作用：关闭动画期间本组件会短暂「orphan」（父级已不再渲染它，但它还在组合里）。
    // 由于父级的状态此时已经不再变化，这是安全的；窗口最多多存活一个动画时长（~140ms）。
    var seen by remember { mutableStateOf(false) }
    SideEffect { seen = true }
    var dismissStarted by remember { mutableStateOf(false) }
    // 是否还需要保持窗口：只要调用方还在渲染我们，或者退场还没播完，就开着。
    val visible = remember(seen, dismissStarted) { mutableStateOf(true) }

    if (visible.value) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {
                if (!dismissStarted) dismissStarted = true
            },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            DialogAppear(
                dismissing = dismissStarted,
                onDismissFinished = {
                    visible.value = false
                    onDismissRequest()
                },
            ) {
                Surface(
                    shape = shape,
                    color = containerColor,
                    // 浮层层级统一从 Elevation 刻度取，不再各写 4/6/8。
                    tonalElevation = Elevation.dialog,
                    modifier = modifier.widthIn(min = 280.dp, max = 560.dp).fillMaxWidth(0.92f),
                ) {
                    // 内距收敛到 Space 刻度：标题/正文 24（xl），按钮行 8（sm）。
                    Column(Modifier.padding(top = Space.xl)) {
                        if (title != null) {
                            Box(Modifier.padding(start = Space.xl, end = Space.xl, bottom = Space.lg)) { title() }
                        }
                        if (text != null) {
                            Box(Modifier.padding(start = Space.xl, end = Space.xl, bottom = Space.xl)) { text() }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(start = Space.sm, end = Space.sm, bottom = Space.sm),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            dismissButton?.invoke()
                            confirmButton()
                        }
                    }
                }
            }
        }
    }
}

/**
 * 统一的破坏性操作二次确认对话框：文案需写明影响面。
 * 防误触（作废邀请码 / 踢下线 / 清空缓存 / 切换服务器等）。
 *
 * **关闭语义**：点「确认」后对话框**不再自动关闭**，由调用方在操作成功后自行收起
 * （`onConfirm` 里通常 `scope.launch { ...; if (成功) onDismiss() }`）。
 * 旧实现是「先 onDismiss() 再 onConfirm()」，于是删账号 / 踢下线 / 作废码 / 清缓存
 * 一旦失败，对话框已经消失，错误提示无处可落，多数调用方只弹个 snackbar 或完全沉默。
 *
 * 需要「忙碌中禁用确认键 + 改名文案」的调用方传 [busy]（或直接 [confirmEnabled]），
 * 这样连点不会发出两次请求。
 *
 * @param confirmEnabled 确认键是否可点；默认 true，与旧行为兼容。
 * @param busy 操作进行中：确认键禁用、文案显示 [busyText]；与 [confirmEnabled] 取与。
 * @param busyText 忙碌时确认键上的文案。
 * @param dismissOnConfirm 是否保持旧语义（点了就关）；仅用于「本机操作、不会失败」的调用方。
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String = "确认",
    destructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    busy: Boolean = false,
    busyText: String = "处理中…",
    dismissOnConfirm: Boolean = false,
) {
    AppAlertDialog(
        // 忙碌期间屏蔽外部点击/返回关窗，避免请求还在飞时弹层被关掉、结果无处呈现。
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(
                enabled = confirmEnabled && !busy,
                onClick = {
                    // 默认不自动关闭：等调用方在成功回调里 onDismiss()，失败时弹层与错误一起留在原地。
                    if (dismissOnConfirm) onDismiss()
                    onConfirm()
                },
            ) {
                Text(
                    if (busy) busyText else confirmText,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * 状态淡切：在「加载骨架 / 空状态 / 内容」之间做交叉淡入淡出，替代 `when` 的瞬间切换。
 * 传入一个可比较的状态键（如 "loading"/"empty"/"content"），内容随之淡变。
 *
 * 在纯 alpha 之外再叠一点**纵向微位移与本页缩放**（旧内容上浮淡出、新内容下沉淡入），
 * 让「加载→内容」的切换读起来是「内容落位」而不是「图片换页」。位移/缩放量取自
 * [Motion.StageShift] / [Motion.PageEnterScale]；减少动态效果时全部归零。
 */
@Composable
fun <T> FadeSwap(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val reduced = rememberReducedMotion()
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = { stageSwapSpec(reduced) },
        label = "fadeSwap",
    ) { content(it) }
}

/**
 * 状态切换的转场规格（[FadeSwap] 与自定义 `AnimatedContent` 共用）。
 *
 * 方向固定为「新内容从下方落位、旧内容向上让位」，位移量 = [Motion.StageShift]（8dp），
 * 因此同一状态反复切换不会出现方向漂移。减少动态效果时返回 0 时长淡变（瞬时）。
 */
fun stageSwapSpec(reduced: Boolean): ContentTransform = if (reduced) {
    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
} else {
    (fadeIn(tween(Motion.Standard, easing = Motion.StandardEasing)) +
        slideInVertically(animationSpec = tween(Motion.Standard, easing = Motion.StandardEasing)) {
            Motion.StageShift
        }) togetherWith
        (fadeOut(tween(Motion.Quick, easing = Motion.StandardEasing)) +
            slideOutVertically(animationSpec = tween(Motion.Quick, easing = Motion.StandardEasing)) {
                -Motion.StageShift
            })
}

/**
 * 展开/收起的显隐动画：用于「点开关后出现的二级内容」（设置子项、回复栏、搜索框等），
 * 以纵向展开 + 淡入代替瞬间出现；系统「减少动态效果」时退化为瞬时。
 */
@Composable
fun Reveal(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reduced = rememberReducedMotion()
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(if (reduced) 0 else 180)) + expandVertically(tween(if (reduced) 0 else 220)),
        exit = fadeOut(tween(if (reduced) 0 else 140)) + shrinkVertically(tween(if (reduced) 0 else 180)),
    ) { content() }
}

/** 顶部内容淡入包装（页面进入动画）。 */
@Composable
fun FadeInColumn(content: @Composable () -> Unit) {
    val reducedMotion = rememberReducedMotion()
    AnimatedVisibility(
        visible = true,
        enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 12 },
    ) {
        content()
    }
}

/**
 * 自实现弹层的统一进出场：**淡入 + 0.92→1 缩放 + 8dp 上浮**，退场严格反向。
 *
 * 平台 `AlertDialog` 的出现/消失动画由系统窗口决定且无法自定义，这里只服务自绘弹层
 * （实时终端、头像全屏、加载遮罩、AppAlertDialog 等），避免它们「啪」地出现或消失。
 *
 * **进退场由同一个进度驱动**：progress 0→1 为进场、1→0 为退场，
 * 三条属性（alpha / scale / rise）共用一次插值，不会出现三者相位不齐。
 *
 * @param dismissing 是否正在退场。[AppAlertDialog] 用它把「用户点了关闭」和
 *   「窗口真正卸载」拆成两个时刻：先置 true 播退场，播完再卸载窗口。
 *   为 null 时退场由父级直接移除窗口负责（此时只有进场）。**滚动时不要传**。
 * @param onDismissFinished 退场动画播完后回调一次（`reduced` 时也保证回调，只是立即）。
 *
 * 实现要点（保证没有重组抖动）：
 *  - 进度值只在 `graphicsLayer` 的 lambda 里读，**永远不进组合**，动画期间 content 不重组；
 *  - 弹簧用临界阻尼（[Motion.SpringEnterDamping]），落定不抖；
 *  - 减少动态效果时进度直接到位，不建动画。
 */
@Composable
fun DialogAppear(
    modifier: Modifier = Modifier,
    dismissing: Boolean? = null,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val reduced = rememberReducedMotion()
    val startScale = Motion.dialogEnterScale(reduced)
    val rise = Motion.dialogRise(reduced)
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    // 进场只跑一次。
    LaunchedEffect(Unit) {
        if (!reduced && progress.value < 1f) progress.animateTo(1f, dialogEnterSpec(false))
    }
    // 退场：只有调用方显式说要退场时才反向播放，播完通知调用方卸载窗口。
    // 先 snap 到当前值再 animate，避免进场还没跑完就点关闭时出现「跳一下」。
    LaunchedEffect(dismissing) {
        if (dismissing == true) {
            if (reduced) {
                progress.snapTo(0f)
            } else {
                progress.animateTo(0f, dialogExitSpec(false))
            }
            onDismissFinished?.invoke()
        }
    }
    Box(
        modifier.graphicsLayer {
            // 只在这里读进度：动画期不触发 content 重组，仅重绘。
            val p = progress.value
            alpha = p
            val s = startScale + (1f - startScale) * p
            scaleX = s
            scaleY = s
            translationY = (1f - p) * rise.dp.toPx()
        },
    ) { content() }
}

/**
 * 统一开关：选中滑块用表面色（浅色主题近白 / 深色主题深灰），
 * 避免品牌色主题下 Material3 默认的 `onPrimary`（可能是深墨色）出现「黑滑块」。
 */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.surface,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedBorderColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            uncheckedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}

// ══════════════════════════════════════════════════════════════════════════════
// 统一 bottom sheet：AppSheet
// ══════════════════════════════════════════════════════════════════════════════

/**
 * 统一底部弹层：把 `ModalBottomSheet` 的**容器圆角 / 容器色 / 拖拽把手 / 内容内距 /
 * 减少动态效果**一次性定死，调用点只管内容。
 *
 * 之前 9 个调用点各自 `ModalBottomSheet(...)`，圆角、容器色、拖拽把手全靠 Material 默认值，
 * 与对话框（[AppAlertDialog]）的 24dp 圆角 + surfaceContainerHigh 并不一致；
 * 且「减少动态效果」时弹层依旧用 Material 默认的弹簧滑入。
 *
 * 本封装保证：
 *  - 顶角 [Corner.sheetTop]（22dp），容器色 surfaceContainerHigh，与对话框同一套「浮层」语义；
 *  - [DragHandle] 恒为居中把手，不再由各调用点决定有无；
 *  - 「减少动态效果」时内部内容动画全部归零（见 [rememberReducedMotion]），不会有二次动效；
 *  - 内容默认内距 [Space.dialogHorizontal] / [Space.dialogVertical]；需要贴边滚动的页面传
 *    `contentPadding = PaddingValues(0.dp)` 自行处理。
 *
 * @param sheetState 外部传入以支持「先 hide() 播完再执行动作」（见 ActionSheet 的写法）
 * @param title 可选标题：传了就在内容上方统一排版
 * @param showDragHandle 全屏型弹层可关掉，自定义头部
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    title: String? = null,
    showDragHandle: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(
        start = Space.dialogHorizontal,
        end = Space.dialogHorizontal,
        bottom = Space.dialogVertical,
    ),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = Corner.sheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        // 把手的配色随容器色（默认取自 surfaceContainerHighest，在自定义容器色上会发灰）。
        dragHandle = if (showDragHandle) {
            {
                BottomSheetDefaults.DragHandle(
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = Alpha.disabled),
                )
            }
        } else {
            null
        },
        // 说明：当前 material3（1.3.0）的 ModalBottomSheet 没有 sheetMotionEnabled 参数，
        // 因此「减少动态效果」时无法关掉 Material 内置的滑入弹簧；这里靠两件事把自动动画降到最小：
        //  1) 容器圆角/色/把手统一（视觉一致性）；
        //  2) 内容侧的 FadeSwap / Reveal / DialogAppear 等自绘动画在 reduced 下全部为 0ms，
        //     不会出现「弹层滑入 + 内部还各自再动一遍」的叠加。
        // 若后续 material3 升到带 sheetMotionEnabled 的版本，只需在此加一行开关即可。
    ) {
        Column(Modifier.fillMaxWidth().padding(contentPadding)) {
            if (!title.isNullOrBlank()) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = Space.sm),
                )
            }
            content()
        }
    }
}
