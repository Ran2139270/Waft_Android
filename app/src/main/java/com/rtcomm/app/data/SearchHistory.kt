package com.rtcomm.app.data

import android.content.Context

/**
 * 会话搜索历史：本地 SharedPreferences 保存最近 10 条关键词（最近优先、去重）。
 * 纯本地、按设备保存，不上传服务器。
 */
object SearchHistory {
    private const val PREF = "waft_search_history"
    private const val KEY = "queries"
    private const val MAX = 10

    fun load(context: Context): List<String> =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY, null)
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            .orEmpty()

    fun add(context: Context, query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val next = (listOf(q) + load(context).filterNot { it == q }).take(MAX)
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, next.joinToString("\n")).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}
