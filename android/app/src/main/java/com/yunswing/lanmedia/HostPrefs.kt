package com.yunswing.lanmedia

import android.content.Context

class HostPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("lan_media", Context.MODE_PRIVATE)

    init {
        migrateLegacyDefaults()
    }

    /**
     * 旧版默认写错了 Media Desk 地址（190 / 29:8765），升级后一次性迁到当前 BuildConfig 默认。
     * 用户之后若手动改回其它 IP/端口，不会再被覆盖。
     */
    private fun migrateLegacyDefaults() {
        if (prefs.getBoolean(KEY_MIGRATED_V4, false)) return
        val savedHost = prefs.getString("host", null)
        val hasPort = prefs.contains("port")
        val savedPort = if (hasPort) prefs.getInt("port", LEGACY_PORT) else null
        val hostIsLegacy = savedHost.isNullOrBlank() || savedHost in LEGACY_HOSTS
        val portIsLegacy = savedPort == null || savedPort == LEGACY_PORT
        val editor = prefs.edit().putBoolean(KEY_MIGRATED_V4, true)
        if (hostIsLegacy) editor.putString("host", BuildConfig.DEFAULT_HOST)
        if (portIsLegacy) editor.putInt("port", BuildConfig.DEFAULT_PORT)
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
            .apply()
    }

    companion object {
        private const val KEY_MIGRATED_V4 = "host_migrated_v4"
        private const val LEGACY_PORT = 8765
        private val LEGACY_HOSTS = setOf("192.168.31.190", "192.168.31.29")
    }
}
