package com.yunswing.lanmedia

import android.content.Context

class HostPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("lan_media", Context.MODE_PRIVATE)

    init {
        migrateLegacyDefaults()
    }

    /**
     * 历史默认写错过：190 / 29:8765 / 后又误把 .29 当 legacy 迁到 .28。
     * V5：把已知错误默认迁到当前 BuildConfig 默认（192.168.31.29:8091）。
     */
    private fun migrateLegacyDefaults() {
        if (prefs.getBoolean(KEY_MIGRATED_V5, false)) return
        val savedHost = prefs.getString("host", null)
        val hasPort = prefs.contains("port")
        val savedPort = if (hasPort) prefs.getInt("port", LEGACY_PORT) else null
        val hostIsBad = savedHost.isNullOrBlank() || savedHost in BAD_HOSTS
        val portIsBad = savedPort == null || savedPort == LEGACY_PORT
        val editor = prefs.edit()
            .putBoolean(KEY_MIGRATED_V5, true)
            .putBoolean(KEY_MIGRATED_V4, true)
        if (hostIsBad) editor.putString("host", BuildConfig.DEFAULT_HOST)
        if (portIsBad) editor.putInt("port", BuildConfig.DEFAULT_PORT)
        editor.apply()
    }

    fun loadHost(): String {
        val saved = prefs.getString("host", null)
        if (saved.isNullOrBlank()) return BuildConfig.DEFAULT_HOST
        return saved
    }

    fun loadPort(): Int {
        if (!prefs.contains("port")) return BuildConfig.DEFAULT_PORT
        return prefs.getInt("port", BuildConfig.DEFAULT_PORT)
    }

    fun save(host: String, port: Int) {
        prefs.edit()
            .putString("host", host.trim())
            .putInt("port", port)
            .putBoolean(KEY_MIGRATED_V4, true)
            .putBoolean(KEY_MIGRATED_V5, true)
            .apply()
    }

    companion object {
        private const val KEY_MIGRATED_V4 = "host_migrated_v4"
        private const val KEY_MIGRATED_V5 = "host_migrated_v5"
        private const val LEGACY_PORT = 8765
        /** 已知无效/历史错误默认，升级时覆盖为 BuildConfig.DEFAULT_HOST */
        private val BAD_HOSTS = setOf(
            "192.168.31.190",
            "192.168.31.28", // V4 误迁目标；本机 MediaDesk 在 .29
        )
    }
}
