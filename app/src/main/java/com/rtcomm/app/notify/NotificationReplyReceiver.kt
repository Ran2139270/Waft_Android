package com.rtcomm.app.notify

import androidx.core.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.rtcomm.app.data.Api
import com.rtcomm.app.data.AppState
import com.rtcomm.app.data.AuthStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 通知栏快捷回复：用户不打开 App，直接在通知上回一句。
 *
 * ## 为什么值得做
 * 应用外收到消息时，原本只有「点通知 → 打开 App → 等加载 → 进会话 → 打字 → 发送」这一条路，
 * 少说五步。快捷回复把它压成一步。对即时通讯来说这是把人留在对话里的关键能力。
 *
 * ## 实现约束（都是真实存在的坑）
 *  1. **必须走广播接收器**：通知上的操作由系统在应用外触发，没有 Activity 可依附；
 *  2. 接收器是短命的 `BroadcastReceiver`，`onReceive` 返回后进程可能被回收，
 *     因此用 [goAsync] 拿到一段有限的存活时间来做网络请求；
 *  3. 网络请求绝不能跑在主线程（会 ANR），切到 `Dispatchers.IO`；
 *  4. 回复失败时**不吞掉**：重新发一条通知说明失败原因，用户才知道消息没发出去；
 *  5. 登录态过期（token 失效）时同样要告知，而不是静默失败。
 *
 * ## 安全
 * - 接收器 `exported=false`：只接受本应用自己创建的通知里的 PendingIntent；
 * - 会话 id 从 PendingIntent 的 extras 里取，不接受任意外部输入。
 */
class NotificationReplyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val conversationId = intent.getStringExtra(EXTRA_CONVERSATION_ID) ?: return
        val result = RemoteInput.getResultsFromIntent(intent) ?: return
        val text = result.getCharSequence(KEY_REPLY)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return

        val app = context.applicationContext
        val pending = goAsync()
        // goAsync 已经把进程存活期延长到 finish()，这里用一个独立 scope 跑网络请求即可；
        // 不用 GlobalScope 是为了让「谁负责这次请求」显式可读，也便于将来替换成 app 级 scope。
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                val auth = AuthStore(app)
                auth.applyToApi()
                if (auth.token().isBlank()) {
                    notifyFailure(app, conversationId, "登录状态已失效，请打开应用重新登录")
                    return@launch
                }
                val sent = runCatching { Api.sendMessage(conversationId, text) }
                val ok = sent.isSuccess && sent.getOrNull() != null
                if (!ok) {
                    val reason = sent.exceptionOrNull()?.let {
                        com.rtcomm.app.data.Api.userMessage(it)
                    } ?: "网络异常"
                    notifyFailure(app, conversationId, "回复未发送：$reason")
                    return@launch
                }
                // 发送成功：把通知更新为「已回复」，并从通知栏移除，避免用户以为没发出去而重复发送。
                withContext(Dispatchers.Main) {
                    Notify.markReplied(app, conversationId)
                }
            } catch (t: Throwable) {
                notifyFailure(app, conversationId, "回复未发送：${t.message ?: "未知错误"}")
            } finally {
                pending.finish()
            }
        }
    }

    /** 失败反馈：重发一条通知（带声音），确保用户能感知到消息没发出去。 */
    private fun notifyFailure(context: Context, conversationId: String, reason: String) {
        runCatching {
            Notify.showSendFailure(
                context = context,
                conversationId = conversationId,
                reason = reason,
            )
        }
    }

    companion object {
        const val KEY_REPLY = "reply_text"
        const val EXTRA_CONVERSATION_ID = "reply_conversation_id"

        /** 构造给通知用的 RemoteInput（供 Notify 组装 action）。 */
        fun remoteInput(): RemoteInput = RemoteInput.Builder(KEY_REPLY)
            .setLabel("回复…")
            .build()
    }
}
