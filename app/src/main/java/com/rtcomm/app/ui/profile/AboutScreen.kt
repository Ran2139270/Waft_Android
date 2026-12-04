package com.rtcomm.app.ui.profile

import com.rtcomm.app.ui.theme.Space
import com.rtcomm.app.R

import androidx.compose.ui.res.stringResource

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import com.rtcomm.app.ui.common.depthSurface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rtcomm.app.data.Api
import com.rtcomm.app.data.AppState
import com.rtcomm.app.data.AuthStore
import com.rtcomm.app.data.FileTransfer
import com.rtcomm.app.data.UploadBookmarks
import com.rtcomm.app.ui.common.AppAlertDialog
import com.rtcomm.app.ui.common.AppTopBar
import com.rtcomm.app.ui.common.ConfirmDialog
import com.rtcomm.app.ui.common.Reveal
import com.rtcomm.app.notify.Notify
import com.rtcomm.app.notify.RealtimeService
import com.rtcomm.app.ws.WsClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 关于页：版本 / 检查更新 / 诊断 / 服务器地址 / 许可。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(authStore: AuthStore, onBack: () -> Unit, onOpenChangelog: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showUpdate by remember { mutableStateOf(false) }
    var showServer by remember { mutableStateOf(false) }
    /** 已确认要切换到的服务器地址（等待二次确认）。 */
    var pendingServerUrl by remember { mutableStateOf<String?>(null) }
    var showLicense by remember { mutableStateOf(false) }
    var showCrash by remember { mutableStateOf(false) }
    var crashCount by remember { mutableStateOf(com.rtcomm.app.data.CrashLog.count(context)) }
    var info by remember { mutableStateOf<String?>(null) }

    /** 切换服务器：先以旧地址/旧令牌完成注销，再写入新地址并回到登录页。 */
    fun switchServer(newUrl: String) {
        val snapshot = authStore.snapshot()
        com.rtcomm.app.data.PrefsCache.clearAccount(context, authStore.currentAccountKey())
        authStore.forgetAccount(authStore.currentAccountKey())
        com.rtcomm.app.push.PushRegistrar.unregister()
        authStore.clearSession(); AppState.reset(); WsClient.stop()
        UploadBookmarks.clearAll()
        FileTransfer.clearLocalDownloads(context)
        RealtimeService.stop(context)
        Notify.cancelAll(context)
        authStore.serverUrl = newUrl
        scope.launch { withContext(Dispatchers.IO) { runCatching { Api.logout(snapshot.baseUrl, snapshot.token) } } }
        info = "服务器地址已更新，请重新登录"
    }

    Scaffold(
        topBar = {
            AppTopBar("关于", onBack = onBack)
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxWidth().widthIn(max = 720.dp).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(72.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_waft), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                    }
                    Spacer(Modifier.height(Space.md))
                    Text("风驿", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Waft · 让消息随风而至",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "版本 ${com.rtcomm.app.data.AppVersion.name(context)}（${com.rtcomm.app.data.AppVersion.code(context)}）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Reveal(info != null) {
                info?.let {
                    Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            SectionTitle("更新")
            GroupCard {
                NavRow(Icons.Filled.SystemUpdate, "检查更新", "当前版本 ${com.rtcomm.app.data.AppVersion.name(context)}") { showUpdate = true }
            }
            // 历史更新：用带纵深层的入口卡替代普通列表行——最近三版叠在一起，
            // 一眼看出「一共有几版、最近改了什么」，点击进 3D 层叠页。
            ChangelogEntry(onOpenChangelog)
            SectionTitle("诊断与支持")
            GroupCard {
                NavRow(Icons.Filled.BugReport, "复制诊断信息", "不包含聊天内容、账号或令牌；含最近崩溃记录") {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Waft diagnostics", com.rtcomm.app.data.AppDiagnostics.report(context)))
                    info = "诊断信息已复制，可粘贴到问题反馈中"
                }
                NavRow(Icons.Filled.CloudQueue, "服务器地址", authStore.serverUrl) { showServer = true }
                NavRow(
                    Icons.Filled.BugReport,
                    "崩溃日志",
                    if (crashCount > 0) "$crashCount 条记录 · 查看 / 复制" else "暂无崩溃记录",
                ) { showCrash = true }
                NavRow(Icons.Filled.Description, "开源许可", "第三方组件与许可") { showLicense = true }
            }
            Spacer(Modifier.height(28.dp))
        }
        }
    }

    if (showUpdate) UpdateDialog(onDismiss = { showUpdate = false })
    if (showServer) {
        ServerDialog(
            authStore = authStore,
            onDismiss = { showServer = false },
            onSave = { v -> showServer = false; pendingServerUrl = v },
        )
    }
    pendingServerUrl?.let { url ->
        ConfirmDialog(
            title = "切换服务器",
            message = "将切换到「$url」。本机会清空当前账号的聊天缓存与登录态，并需要重新登录，未完成的发送会丢失。",
            confirmText = "切换并退出登录",
            onConfirm = { switchServer(url) },
            onDismiss = { pendingServerUrl = null },
            // 纯本机操作（清会话/清缓存/写地址），不等待网络返回，保持「点了就关」。
            dismissOnConfirm = true,
        )
    }
    if (showLicense) {
        AppAlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text("开源许可") },
            text = {
                Text(
                    "本应用基于 Kotlin / Jetpack Compose 构建，使用了 AndroidX、OkHttp、Gson、Coil、Media3、Room 等开源组件，均遵循各自的开源许可（Apache-2.0 等）。",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = { TextButton(onClick = { showLicense = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
    if (showCrash) {
        // 一次只渲染一条：单条最多 48KB，八条全拼进一个 Text 会明显卡顿，所以做翻页。
        val crashLog = com.rtcomm.app.data.CrashLog
        val logs = remember(showCrash) { crashLog.entries(context) }
        var crashIndex by remember(showCrash) { mutableStateOf(0) }
        val current = logs.getOrNull(crashIndex)
        // 只在切换条目时读一次文件，避免无关重组反复读盘（单条最多 48KB）。
        val log = remember(current) { current?.let { crashLog.read(it) } }
        AppAlertDialog(
            onDismissRequest = { showCrash = false },
            title = {
                Column {
                    Text("崩溃日志")
                    if (current != null) {
                        Text(
                            "${crashLog.title(current)}（${crashIndex + 1}/${logs.size}）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            text = {
                if (log == null) {
                    Text("暂无崩溃记录。\n\n（仅记录异常堆栈、版本与机型，不含消息内容、账号或令牌。）")
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                            Text(log, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                        if (logs.size > 1) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                TextButton(enabled = crashIndex > 0, onClick = { crashIndex-- }) { Text("上一条") }
                                TextButton(
                                    enabled = crashIndex < logs.size - 1,
                                    onClick = { crashIndex++ },
                                ) { Text("下一条") }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = log != null,
                    onClick = {
                        log?.let {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Waft crash log", it))
                            info = "崩溃日志已复制，可粘贴到问题反馈中"
                        }
                        showCrash = false
                    },
                ) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = {
                    crashLog.clear(context)
                    crashCount = 0
                    showCrash = false
                }) { Text("清除") }
            },
        )
    }
}

/**
 * 「历史更新内容」入口卡（伪 3D 层叠）：
 * 下方垫两片逐级内收的薄层表示「压着的更早版本」，主卡带受压光照与最近两版摘要。
 */
@Composable
private fun ChangelogEntry(onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val press = com.rtcomm.app.ui.common.rememberPressLift(com.rtcomm.app.ui.common.LiftSpec.Card)
    val light = com.rtcomm.app.ui.common.LocalLightDirection.current
    val latest = com.rtcomm.app.ui.update.Changelog.versions
    if (latest.isEmpty()) return

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)) {
        Box {
            // 两片后退层：只露出底部边缘，形成「一叠卡」的厚度。
            listOf(2, 1).forEach { step ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = (step * 7).dp)
                        .height(18.dp)
                        .padding(top = 2.dp)
                        .background(scheme.onSurface.copy(alpha = 0.04f + step * 0.012f), RoundedCornerShape(com.rtcomm.app.ui.theme.Corner.medium)),
                )
            }
            com.rtcomm.app.ui.common.DepthGlassPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(press.modifier)
                    .clickable(onClick = onOpen),
                lift = press.lift(),
                corner = com.rtcomm.app.ui.theme.Corner.medium,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 立体版本牌
                    Box(
                        Modifier
                            .size(44.dp)
                            .depthSurface(
                                lift = 0.2f,
                                corner = com.rtcomm.app.ui.theme.Corner.small,
                                light = light,
                                ambient = scheme.onSurface,
                            )
                            .background(scheme.primary, RoundedCornerShape(com.rtcomm.app.ui.theme.Corner.small)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            latest.first().versionName.substringAfterLast('.'),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onPrimary,
                        )
                    }
                    Spacer(Modifier.width(Space.md))
                    Column(Modifier.weight(1f)) {
                        Text("历史更新内容", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            "${latest.size} 个版本 · 最新 ${latest.first().versionName}（${latest.first().date}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            latest.first().items.firstOrNull()?.text.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
