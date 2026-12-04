package com.rtcomm.app.ui.chat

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
import com.rtcomm.app.data.AppState
import com.rtcomm.app.ui.common.ExpandFlow
import com.rtcomm.app.ui.common.PaneSwitch
import com.rtcomm.app.ui.common.TwoPaneLayout

/**
 * 会话列表 → 聊天页 的转场。
 *
 * 两种模式：
 *  - **单栏（手机，默认）**：走 [ExpandFlow] 的共享元素展开动画。行为与之前完全一致，
 *    本组件只负责把会话列表与聊天页接上去。
 *  - **双栏（平板/折叠屏展开）**：旁路 [ExpandFlow]，用 [TwoPaneLayout] 把列表与聊天页并排，
 *    右栏常驻、切换会话时用 [PaneSwitch] 做轻量淡入。共享元素展开在双栏里没有意义
 *    （列表没有被盖住，标题也不需要飞行），因此不接它。
 *
 * @param twoPane 是否双栏。由 [com.rtcomm.app.ui.MainScaffold] 按内容区宽度判定后传入；
 *   手机端为 false，走原有单栏路径。
 */
@Composable
fun ConversationFlow(
    onOpenCalls: () -> Unit,
    /** 打开通讯录（好友）页面。 */
    onOpenFriends: () -> Unit = {},
    /**
     * 详情层可见性变化。
     * 单栏下表示 ExpandFlow 的覆盖层是否展开（MainScaffold 据此隐藏底栏/FAB）；
     * 双栏下恒为 false——右栏常驻，不遮挡任何东西。
     */
    onOverlayVisibleChange: (Boolean) -> Unit = {},
    /**
     * 底栏安全区。只作用于会话列表，**不能**作用到展开覆盖层，
     * 否则聊天页底部会被挤出一条空白。
     */
    listBottomPadding: Dp = 0.dp,
    twoPane: Boolean = false,
) {
    if (twoPane) {
        TwoPaneConversations(
            onOpenCalls = onOpenCalls,
            onOpenFriends = onOpenFriends,
            onOverlayVisibleChange = onOverlayVisibleChange,
            listBottomPadding = listBottomPadding,
        )
    } else {
        ExpandFlow(
            titleOf = ::conversationTitle,
            listBottomPadding = listBottomPadding,
            deepLink = AppState.pendingOpenConversationId,
            onDeepLinkConsumed = { AppState.pendingOpenConversationId.value = null },
            onOverlayVisibleChange = onOverlayVisibleChange,
            listContent = { onOpen, onBounds, onTitleBounds ->
                ConversationsScreen(
                    onOpenChat = { id -> onOpen(id, conversationTitle(id)) },
                    onOpenCalls = onOpenCalls,
                    onOpenFriends = onOpenFriends,
                    onConversationBounds = onBounds,
                    onConversationTitleBounds = onTitleBounds,
                )
            },
            detailContent = { id, progress, onHeaderTitleBounds, onClose ->
                ChatFlow(
                    conversationId = id,
                    onBack = onClose,
                    progress = progress,
                    onHeaderTitleBounds = onHeaderTitleBounds,
                )
            },
        )
    }
}

/**
 * 双栏会话页：左列表 + 右聊天页。
 *
 * 选中态驱动右栏：点左栏任意会话 → `selectedId` 变化 → 右栏 [PaneSwitch] 淡入。
 * 右栏**始终**有内容（未选中时是占位提示），不会出现「右半边突然空白」。
 */
@Composable
private fun TwoPaneConversations(
    onOpenCalls: () -> Unit,
    onOpenFriends: () -> Unit,
    onOverlayVisibleChange: (Boolean) -> Unit,
    listBottomPadding: Dp,
) {
    // 不用 rememberSaveable：与 ExpandFlow 一致，切标签/旋转时不自动恢复上次打开的会话，
    // 避免「回到会话标签就莫名打开一个会话」。
    var selectedId by remember { mutableStateOf<String?>(null) }

    // 双栏下右栏常驻，不存在覆盖层；显式上报 false，保证从单栏切到双栏时底栏/FAB 状态被复位。
    LaunchedEffect(Unit) { onOverlayVisibleChange(false) }

    // 通知点击深链 / 通讯录「发消息」：双栏下直接在右栏打开，不切回单栏动画。
    LaunchedEffect(Unit) {
        AppState.pendingOpenConversationId.collect { id ->
            if (id != null) {
                selectedId = id
                AppState.pendingOpenConversationId.value = null
            }
        }
    }

    // 会话被删除/退出后，右栏不应停留在一个不存在的会话上。
    val convs = AppState.conversations
    LaunchedEffect(selectedId) {
        val id = selectedId ?: return@LaunchedEffect
        // 首帧 AppState 可能还没装载完成，这里只在「已加载且确实找不到」时才清空。
        if (convs.value.isNotEmpty() && convs.value.none { it.id == id }) selectedId = null
    }

    // 系统返回键 / 返回手势：双栏下不经过 ExpandFlow（那条路径的 BackHandler 不会挂载），
    // 若不在这里接管，在顶层路由按返回会直接退出 App——界面明明还停在双栏里，很错位。
    // 规则：右栏有选中 → 先清空右栏（回到占位态）；右栏为空 → 放行，交给 NavHost 正常处理。
    androidx.activity.compose.BackHandler(enabled = selectedId != null) {
        selectedId = null
    }

    TwoPaneLayout(
        placeholder = "从左侧选择一个会话",
        list = {
            // 双栏只在有 rail 的大窗口里生效，此时 listBottomPadding 通常为 0；
            // 仍显式留出，避免将来出现「无 rail 的双栏窗口」时列表末项压到系统导航栏。
            Column(Modifier.fillMaxSize().padding(bottom = listBottomPadding)) {
                ConversationsScreen(
                    onOpenChat = { id -> selectedId = id },
                    onOpenCalls = onOpenCalls,
                    onOpenFriends = onOpenFriends,
                    twoPane = true,
                    selectedId = selectedId,
                )
            }
        },
        detail = {
            val id = selectedId
            if (id != null) {
                PaneSwitch(key = id) { activeId ->
                    // 用 targetState（而非闭包里的 id）构造内容：切换期间新旧两帧各画各的会话。
                    val cid = activeId as? String ?: return@PaneSwitch
                    ChatScreen(
                        conversationId = cid,
                        // 双栏没有「返回列表」的概念：右栏常驻，顶栏不画返回箭头。
                        onBack = { selectedId = null },
                        // 不需要共享元素展开的入场动画，进度直接为 1（内容不做淡入/位移）。
                        progress = { 1f },
                        inline = true,
                    )
                }
            }
        },
        detailVisible = { selectedId != null },
    )
}

/** 会话标题（私聊取对端昵称，群聊取群名）。 */
private fun conversationTitle(id: String): String {
    val conv = AppState.conversations.value.firstOrNull { it.id == id } ?: return "聊天"
    val meId = AppState.currentUser.value?.id
    if (conv.type == "direct") {
        conv.members.firstOrNull { it.id != meId }?.displayName?.let { return it }
    }
    return conv.name?.takeIf { it.isNotBlank() } ?: if (conv.type == "direct") "私聊" else "群组"
}
