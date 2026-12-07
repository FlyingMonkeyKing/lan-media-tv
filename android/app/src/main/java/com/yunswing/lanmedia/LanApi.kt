package com.yunswing.lanmedia

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class MediaEntry(
    val name: String,
    val path: String,
    val type: String,
)

data class BrowseResult(
    val path: String,
    val parent: String,
    val entries: List<MediaEntry>,
)

class LanApi(private val host: String, private val port: Int) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun baseUrl() = "http://$host:$port"

    fun fileUrl(relPath: String): String {
        val encoded = relPath.split('/').joinToString("/") { segment ->
            java.net.URLEncoder.encode(segment, Charsets.UTF_8.name()).replace("+", "%20")
        }
        return "${baseUrl()}/file/$encoded"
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
                    add(
                        MediaEntry(
                            name = o.getString("name"),
                            path = o.getString("path"),
                            type = o.getString("type"),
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
}