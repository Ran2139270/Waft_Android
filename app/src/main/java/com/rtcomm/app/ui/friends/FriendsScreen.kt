package com.rtcomm.app.ui.friends

import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rtcomm.app.data.Api
import com.rtcomm.app.data.AppState
import com.rtcomm.app.data.FriendItem
import com.rtcomm.app.data.FriendRequestItem
import com.rtcomm.app.data.FriendRequestsResp
import com.rtcomm.app.data.WsBus
import com.rtcomm.app.ui.common.AppAlertDialog
import com.rtcomm.app.ui.common.AppTopBar
import com.rtcomm.app.ui.common.EmptyState
import com.rtcomm.app.ui.common.ErrorBanner
import com.rtcomm.app.ui.common.InitialsAvatar
import com.rtcomm.app.ui.common.LoadingBox
import com.rtcomm.app.ui.common.motionPress
import com.rtcomm.app.ui.common.ConfirmDialog
import com.rtcomm.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 通讯录：好友列表 + 待处理申请 + 添加好友。
 *
 * 数据来自 `/api/friends` 与 `/api/friends/requests`；WS 的 friend:* 事件到达时自动刷新。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendsScreen(onBack: () -> Unit, onOpenChat: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var loading by remember { mutableStateOf(true) }
    var friends by remember { mutableStateOf<List<FriendItem>>(emptyList()) }
    var requests by remember { mutableStateOf(FriendRequestsResp()) }
    var err by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var showRequests by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<FriendItem?>(null) }

    suspend fun reload() {
        err = null
        val friendsRes = withContext(Dispatchers.IO) { runCatching { Api.friends() } }
        val reqRes = withContext(Dispatchers.IO) { runCatching { Api.friendRequests() } }
        friendsRes.onSuccess { friends = it }
        reqRes.onSuccess {
            requests = it
            // 进入通讯录即视为已读：顶部会话页的红点归零。
            AppState.pendingFriendRequests.value = it.incoming.size
        }
        friendsRes.onFailure { err = Api.userMessage(it) }
        reqRes.onFailure { err = Api.userMessage(it) }
        loading = false
    }

    LaunchedEffect(Unit) { reload() }
    LaunchedEffect(Unit) {
        WsBus.events.collect { e -> if (e.type.startsWith("friend:")) reload() }
    }

    val visible = remember(friends, query) {
        val q = query.trim()
        if (q.isEmpty()) friends else friends.filter {
            it.displayName.contains(q, true) || it.username.contains(q, true)
        }
    }

    fun openChatWith(f: FriendItem) {
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { Api.createConversation("direct", null, listOf(f.id)) }
            }
            r.onSuccess { c ->
                if (c != null) {
                    AppState.upsertConversation(c)
                    detail = null
                    onOpenChat(c.id)
                } else {
                    snackbar.showSnackbar("创建会话失败")
                }
            }
            r.onFailure { snackbar.showSnackbar(Api.userMessage(it)) }
        }
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = "通讯录",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showAdd = true }) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = "添加好友")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (friends.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { showAdd = true },
                    icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                    text = { Text("添加好友") },
                )
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.fillMaxWidth().heightIn(max = 980.dp).padding(horizontal = 12.dp)) {
                if (requests.incoming.isNotEmpty()) {
                    Card(
                        Modifier.fillMaxWidth().padding(top = 8.dp).motionPress(0.99f).clickable { showRequests = true },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.GroupAdd, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${requests.incoming.size} 条好友申请",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "点击查看并处理",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("搜索好友") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                // 错误必须带重试：之前只是一行红字，加载失败时列表停在旧数据/空列表，
                // 用户会误以为「没有好友」，且没有任何恢复入口。
                ErrorBanner(err, onRetry = { scope.launch { loading = true; reload() } })
                Spacer(Modifier.height(8.dp))
                when {
                    // 首屏用骨架而不是单个转圈，和会话/设备列表保持一致。
                    loading -> LoadingBox(Modifier.fillMaxSize())
                    visible.isEmpty() -> EmptyState(
                        icon = Icons.Filled.PersonAdd,
                        title = if (query.isBlank()) "还没有好友" else "没有匹配的好友",
                        subtitle = if (query.isBlank()) "点击右上角「添加好友」，用用户名或 ID 搜索" else null,
                    )
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(visible, key = { it.id }) { f ->
                            // 与其它列表一致：插入/删除/重排走官方 animateItem，不再硬跳。
                            Column(Modifier.animateItem()) {
                                FriendRow(f) { detail = f }
                                HorizontalDivider(Modifier.padding(start = 60.dp))
                            }
                        }
                        item { Spacer(Modifier.height(80.dp)) }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddFriendDialog(
            onDismiss = { showAdd = false },
            onDone = { msg ->
                showAdd = false
                scope.launch { snackbar.showSnackbar(msg) }
                scope.launch { reload() }
            },
        )
    }

    if (showRequests) {
        RequestsDialog(
            initial = requests,
            onDismiss = { showRequests = false },
            onChanged = { scope.launch { reload() } },
        )
    }

    detail?.let { f ->
        FriendDetailDialog(
            friend = f,
            onDismiss = { detail = null },
            onOpenChat = { openChatWith(f) },
            onChanged = { scope.launch { reload() } },
        )
    }
}

@Composable
private fun FriendRow(f: FriendItem, onClick: () -> Unit) {
    Row(
        // 按压跟手抬升：好友列表是全 App 唯一此前没有按压反馈的列表。
        Modifier.fillMaxWidth().motionPress(0.99f).clickable(onClick = onClick, role = Role.Button).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InitialsAvatar(f.displayName, size = 44.dp, online = f.isOnline, avatarUrl = f.avatarUrl)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                f.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "@" + f.username,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            if (f.isOnline) "在线" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** 添加好友：输入用户名或 ID + 验证消息。 */
@Composable
private fun AddFriendDialog(onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AppAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("添加好友") },
        text = {
            Column {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; err = null },
                    label = { Text("用户名或用户 ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Space.sm))
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("验证消息（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                err?.let {
                    Spacer(Modifier.height(Space.sm))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && input.isNotBlank(),
                onClick = {
                    val q = input.trim()
                    busy = true
                    scope.launch {
                        // 纯数字/uuid 形式按 ID，其余按用户名（服务端两种都能解析）。
                        val looksLikeId = q.length >= 20 && !q.contains("@") && q.none { it.isWhitespace() }
                        val r = withContext(Dispatchers.IO) {
                            runCatching {
                                if (looksLikeId) Api.sendFriendRequest(userId = q, message = message)
                                else Api.sendFriendRequest(username = q, message = message)
                            }
                        }
                        busy = false
                        r.onSuccess { res ->
                            onDone(if (res.accepted) "你们已成为好友" else "好友申请已发送")
                        }
                        r.onFailure { err = Api.userMessage(it) }
                    }
                },
            ) { Text(if (busy) "发送中…" else "发送申请") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") } },
    )
}

/** 申请处理：收到（接受/拒绝）+ 发出（取消）。 */
@Composable
private fun RequestsDialog(
    initial: FriendRequestsResp,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var incoming by remember { mutableStateOf(initial.incoming) }
    var outgoing by remember { mutableStateOf(initial.outgoing) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun refresh() {
        val r = withContext(Dispatchers.IO) { runCatching { Api.friendRequests() } }
        r.onSuccess { incoming = it.incoming; outgoing = it.outgoing }
        r.onFailure { err = Api.userMessage(it) }
        onChanged()
    }

    AppAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("好友申请") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                if (incoming.isEmpty() && outgoing.isEmpty()) {
                    Text("暂无待处理的好友申请", style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn {
                        if (incoming.isNotEmpty()) {
                            item { Text("收到的申请", style = MaterialTheme.typography.labelLarge) }
                            items(incoming, key = { "in-" + it.id }) { r ->
                                RequestRow(r, busy) { accept ->
                                    scope.launch {
                                        busy = true
                                        val res = withContext(Dispatchers.IO) {
                                            runCatching {
                                                if (accept) Api.acceptFriendRequest(r.id)
                                                else { Api.rejectFriendRequest(r.id); null }
                                            }
                                        }
                                        busy = false
                                        res.onFailure { err = Api.userMessage(it) }
                                        refresh()
                                    }
                                }
                            }
                        }
                        if (outgoing.isNotEmpty()) {
                            item { Text("发出的申请", style = MaterialTheme.typography.labelLarge) }
                            items(outgoing, key = { "out-" + it.id }) { r ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        r.peer?.displayName ?: "-",
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    TextButton(
                                        enabled = !busy,
                                        onClick = {
                                            scope.launch {
                                                busy = true
                                                val res = withContext(Dispatchers.IO) {
                                                    runCatching { Api.cancelFriendRequest(r.id) }
                                                }
                                                busy = false
                                                res.onFailure { err = Api.userMessage(it) }
                                                refresh()
                                            }
                                        },
                                    ) { Text("取消") }
                                }
                            }
                        }
                    }
                }
                err?.let {
                    Spacer(Modifier.height(Space.sm))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("关闭") } },
    )
}

@Composable
private fun RequestRow(r: FriendRequestItem, busy: Boolean, onAction: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val peer = r.peer
        InitialsAvatar(peer?.displayName ?: "-", size = 36.dp, avatarUrl = peer?.avatarUrl)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(peer?.displayName ?: "-", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            r.message?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(enabled = !busy, onClick = { onAction(true) }) {
            Icon(Icons.Filled.Check, contentDescription = "接受", tint = MaterialTheme.colorScheme.primary)
        }
        IconButton(enabled = !busy, onClick = { onAction(false) }) {
            Icon(Icons.Filled.Close, contentDescription = "拒绝", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 好友详情：备注 / 发消息 / 删除。 */
@Composable
private fun FriendDetailDialog(
    friend: FriendItem,
    onDismiss: () -> Unit,
    onOpenChat: () -> Unit,
    onChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var remark by remember { mutableStateOf(friend.remark ?: "") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(friend.displayName) },
        text = {
            Column {
                Text("@" + friend.username, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Space.md))
                OutlinedTextField(
                    value = remark,
                    onValueChange = { remark = it },
                    label = { Text("备注名（仅自己可见）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                err?.let {
                    Spacer(Modifier.height(Space.sm))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            val r = withContext(Dispatchers.IO) {
                                runCatching { Api.setFriendRemark(friend.id, remark.trim().ifBlank { null }) }
                            }
                            busy = false
                            r.onFailure { err = Api.userMessage(it) }
                            r.onSuccess { onChanged(); onDismiss() }
                        }
                    },
                ) { Text("保存备注") }
                Button(
                    enabled = !busy,
                    onClick = onOpenChat,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
                ) { Text("发消息") }
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = !busy, onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss, enabled = !busy) { Text("关闭") }
            }
        },
    )

    if (confirmDelete) {
        ConfirmDialog(
            title = "删除好友",
            message = "删除后你们将不再互为好友，但聊天记录仍保留。",
            confirmText = "删除",
            busy = busy,
            busyText = "删除中…",
            onConfirm = {
                scope.launch {
                    busy = true
                    val r = withContext(Dispatchers.IO) { runCatching { Api.deleteFriend(friend.id) } }
                    busy = false
                    r.onSuccess {
                        // 成功才收起确认框与详情弹层；失败则留在原地，错误写在详情弹层的 err 行。
                        confirmDelete = false
                        onChanged()
                        onDismiss()
                    }
                    r.onFailure { err = Api.userMessage(it) }
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
