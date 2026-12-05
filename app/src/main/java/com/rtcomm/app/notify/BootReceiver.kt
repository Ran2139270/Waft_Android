package com.rtcomm.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.rtcomm.app.data.AuthStore

/**
 * 开机 / 应用更新 / 厂商快速开机广播：自动拉起实时消息前台服务。
 *
 * ## 为什么必须要有它
 * 没有这个接收器时，手机重启（或应用被更新覆盖）之后，进程里没有任何东西会去连 WebSocket，
 * 用户必须**手动点开一次 App** 才能恢复收消息——在此之前所有新消息都收不到。
 * 对「即时通讯」而言这是硬伤，而不是体验问题。
 *
 * ## 触发条件（全部满足才拉起）
 *  1. 已登录有 token（`auth.token()` 非空）；
 *  2. 用户开着「自动连接实时通道」（autoConnectWs）；
 *  3. 用户开着通知总开关（notificationsEnabled）——关掉通知的人不该被后台常驻服务消耗电量。
 *
 * 不满足条件时静默返回：不做任何提示、不弹通知，避免开机时打扰。
 *
 * ## 兼容
 * - Android 8+ 禁止后台直接 startService，必须 startForegroundService；
 * - Android 12+ 从 BOOT_COMPLETED 起前台服务同样受后台启动限制，故 startForegroundService
 *   包在 runCatching 里，失败时静默放弃（下次打开 App 会正常启动），绝不因开机广播崩溃；
 * - 部分厂商（MIUI/EMUI/ColorOS）用私有 action 发快速开机广播，一并监听。
 *
 * 注意：本接收器**不做网络请求**，只负责把服务拉起来；实际连接与重连由 RealtimeService 负责。
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        // 只处理明确相关的广播；其它 action 一律忽略（避免被第三方显式拉起）。
        if (action !in HANDLED_ACTIONS) return

        val app = context.applicationContext
        val auth = AuthStore(app)
        // 三项条件任意不满足就不启动：未登录 / 关掉自动连接 / 关掉通知。
        if (auth.token().isBlank()) return
        if (!auth.autoConnectWs) return
        if (!auth.notificationsEnabled) return

        // 失败时静默：后台启动前台服务在部分 ROM 上会被拒，属系统行为，不是缺陷。
        runCatching { RealtimeService.start(app) }
    }

    private companion object {
        val HANDLED_ACTIONS = setOf(
            // 标准开机完成
            Intent.ACTION_BOOT_COMPLETED,
            // 应用被覆盖安装/更新后（升级后服务需要重新拉起）
            Intent.ACTION_MY_PACKAGE_REPLACED,
            // 部分国产 ROM 的快速开机广播
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
        )
    }
}
