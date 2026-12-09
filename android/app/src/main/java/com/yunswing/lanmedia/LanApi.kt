package com.yunswing.lanmedia

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class MediaEntry(
    val name: String,
    val path: String,
    /** 规范化后：dir / image / video / other */
    val type: String,
    /** 字节数；目录或未知为 null */
    val sizeBytes: Long? = null,
)

/** 列表右侧展示用：1.2 MB / 860 KB */
fun formatFileSize(bytes: Long?): String {
    if (bytes == null || bytes <= 0L) return ""
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        bytes >= gb -> String.format("%.2f GB", bytes / gb)
        bytes >= mb -> String.format("%.1f MB", bytes / mb)
        bytes >= kb -> String.format("%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

data class BrowseResult(
    val path: String,
    val parent: String,
    val entries: List<MediaEntry>,
)

class LanApi(
    private val host: String,
    private val port: Int,
    connectTimeoutSec: Long = 8,
    readTimeoutSec: Long = 30,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
        .callTimeout(connectTimeoutSec + 2, TimeUnit.SECONDS)
        .build()

    private fun baseUrl() = "http://$host:$port"

    fun fileUrl(relPath: String): String {
        // MediaDesk 只认 /api/file?path=…（支持 Range 流式），没有 /file/ 路由
        val encoded = java.net.URLEncoder.encode(relPath, Charsets.UTF_8.name()).replace("+", "%20")
        return "${baseUrl()}/api/file?path=$encoded"
    }

    fun browse(relPath: String): Result<BrowseResult> = runCatching {
        val q = if (relPath.isEmpty()) "" else "?path=${java.net.URLEncoder.encode(relPath, "UTF-8")}"
        val req = Request.Builder().url("${baseUrl()}/api/browse$q").get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val json = JSONObject(resp.body?.string().orEmpty())
            val arr = json.getJSONArray("entries")
            val entries = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val sizeRaw = o.optLong("size", -1L)
                    add(
                        MediaEntry(
                            name = o.getString("name"),
                            path = o.getString("path"),
                            type = normalizeEntryType(o),
                            sizeBytes = sizeRaw.takeIf { it > 0L },
                        ),
                    )
                }
            }
            BrowseResult(
                path = json.optString("path", ""),
                parent = json.optString("parent", ""),
                entries = entries,
            )
        }
    }

    fun health(): Boolean = runCatching {
        val req = Request.Builder().url("${baseUrl()}/api/health").get().build()
        client.newCall(req).execute().use { it.isSuccessful }
    }.getOrDefault(false)

    companion object {
        /**
         * MediaDesk 返回 type=file/root + kind=video/image/dir。
         * 旧客户端只读 type，会把视频当文件夹打开。
         */
        fun normalizeEntryType(o: JSONObject): String {
            val kind = o.optString("kind").lowercase()
            val type = o.optString("type").lowercase()
            val isDir = o.optBoolean("isDir", false) ||
                o.optBoolean("isDirectory", false) ||
                o.optBoolean("directory", false) ||
                o.optBoolean("folder", false) ||
                kind == "dir" ||
                type == "dir" ||
                type == "root" ||
                type == "folder" ||
                type == "drive"
            if (isDir) return "dir"
            return when {
                kind in setOf("image", "img", "photo") || type in setOf("image", "img", "photo") -> "image"
                kind in setOf("video", "movie", "media") || type in setOf("video", "movie", "media") -> "video"
                kind == "audio" || type == "audio" -> "other"
                type == "file" && kind.isNotBlank() -> kind
                else -> type.ifBlank { kind.ifBlank { "other" } }
            }
        }
    }
}
