package com.rtcomm.app.ui.ai

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rtcomm.app.ui.common.ExpandFlow
import com.rtcomm.app.ui.common.PaneSwitch
import com.rtcomm.app.ui.common.TwoPaneLayout

/**
 * AI 机器人列表 → AI 会话页 的转场。
 *
 * 与 [com.rtcomm.app.ui.chat.ConversationFlow] 同构，两种模式：
 *  - **单栏（手机，默认）**：复用 [ExpandFlow] 的共享元素逻辑，观感与聊天列表一致。
 *  - **双栏（平板/折叠屏展开）**：旁路 [ExpandFlow]，[TwoPaneLayout] 左列表右会话，
 *    右栏常驻并用 [PaneSwitch] 做轻量淡入。
 *
 * @param twoPane 是否双栏，由 [com.rtcomm.app.ui.MainScaffold] 按内容区宽度判定后传入。
 */
@Composable
fun AiFlow(
    listBottomPadding: Dp = 0.dp,
    /** 详情层可见性：单栏表示展开覆盖层，双栏恒为 false（右栏不遮挡任何东西）。 */
    onOverlayVisibleChange: (Boolean) -> Unit = {},
    twoPane: Boolean = false,
) {
    if (twoPane) {
        TwoPaneAiFlow(
            listBottomPadding = listBottomPadding,
            onOverlayVisibleChange = onOverlayVisibleChange,
        )
    } else {
        ExpandFlow(
            listBottomPadding = listBottomPadding,
            onOverlayVisibleChange = onOverlayVisibleChange,
            listContent = { onOpen, onBounds, onTitleBounds ->
                AiScreen(
                    onOpenBot = onOpen,
                    onBotBounds = onBounds,
                    onBotTitleBounds = onTitleBounds,
                )
            },
            detailContent = { id, progress, onHeaderTitleBounds, onClose ->
                AiChatScreen(
                    botId = id,
                    onBack = onClose,
                    progress = progress,
                    onHeaderTitleBounds = onHeaderTitleBounds,
                )
            },
        )
    }
}

/**
 * 双栏 AI 页：左机器人列表 + 右 AI 会话。
 *
 * 与双栏会话页的差别：AI 页原本就没有深链 channel（新建机器人后走 onCreated 回调），
 * 因此选中态只由列表点击驱动。
 */
@Composable
private fun TwoPaneAiFlow(
    listBottomPadding: Dp,
    onOverlayVisibleChange: (Boolean) -> Unit,
) {
    // 不持久化：与 ExpandFlow 的单栏路径保持一致，切标签回来不自动打开上次的机器人。
    var selectedId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { onOverlayVisibleChange(false) }

    // 系统返回键：双栏不经过 ExpandFlow，这里必须自己接管，否则顶层路由按返回会直接退出 App。
    // 右栏有选中 → 先清空右栏；右栏为空 → 放行给 NavHost。
    androidx.activity.compose.BackHandler(enabled = selectedId != null) {
        selectedId = null
    }

    TwoPaneLayout(
        placeholder = "从左侧选择一个 AI 助手",
        list = {
            Column(Modifier.fillMaxSize().padding(bottom = listBottomPadding)) {
                AiScreen(
                    onOpenBot = { id, _ -> selectedId = id },
                    twoPane = true,
                    selectedId = selectedId,
                )
            }
        },
        detail = {
            val id = selectedId
            if (id != null) {
                PaneSwitch(key = id) { activeId ->
                    // 用 targetState（而非闭包里的 id）构造内容：切换期间新旧两帧各画各的机器人。
                    val bid = activeId as? String ?: return@PaneSwitch
                    AiChatScreen(
                        botId = bid,
                        // 右栏常驻：顶栏不画返回箭头。
                        onBack = { selectedId = null },
                        progress = { 1f },
                        inline = true,
                    )
                }
            }
        },
        detailVisible = { selectedId != null },
    )
}
