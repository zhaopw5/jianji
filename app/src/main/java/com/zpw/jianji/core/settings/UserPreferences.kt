package com.zpw.jianji.core.settings

import android.content.Context

/** Only navigation metadata; no record body, passwords or API keys. All I/O is off main. */
class UserPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("record-ui", Context.MODE_PRIVATE)
    data class State(val section: String?, val month: String?, val editorId: String?, val blockId: String?, val cursor: Int)
    fun read() = State(prefs.getString("section", null), prefs.getString("month", null), prefs.getString("editor", null), prefs.getString("block", null), prefs.getInt("cursor", 0))
    fun write(section: String, month: String, editorId: String?, blockId: String?, cursor: Int) {
        check(prefs.edit().putString("section", section).putString("month", month).putString("editor", editorId)
            .putString("block", blockId).putInt("cursor", cursor).commit()) { "页面位置保存失败" }
    }
}
