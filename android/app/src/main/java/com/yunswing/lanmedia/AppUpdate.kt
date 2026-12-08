package com.yunswing.lanmedia

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class UpdateMeta(
    val available: Boolean,
    val version: String,
    val versionCode: Int,
    val apkUrl: String,
    val changeNotes: List<String>,
)

sealed class UpdateCheckResult {
    data object Latest : UpdateCheckResult()
    data object Unavailable : UpdateCheckResult()
    data class Available(val meta: UpdateMeta) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object AppUpdate {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /**
     * 电视盒 DNS 经常挂（Unable to resolve host）。
     * 先试工具服 IP，再试域名；避免错误信息一直停在 DNS 失败上。
     */
    private val metaUrls = listOf(
        "http://1.116.121.227/ios-beta/lan-media-tv-meta.json",
        BuildConfig.UPDATE_META_URL,
    )

    private val apkFallbackUrls = listOf(
        "http://1.116.121.227/ios-beta/lan-media-tv.apk",
        BuildConfig.UPDATE_APK_URL,
    )

    private fun apkCacheFile(context: Context): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        return File(dir, "lan-media-tv-update.apk")
    }

    private fun friendlyNetworkError(t: Throwable): String {
        val msg = t.message.orEmpty()
        return when {
            t is UnknownHostException || msg.contains("Unable to resolve host", ignoreCase = true) ->
                "电视无法解析更新服务器域名。已尝试备用地址仍失败，请确认电视已联网（不只是局域网），或稍后再试。"
            msg.contains("Failed to connect", ignoreCase = true) ||
                msg.contains("Connection refused", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true) ->
                "连接更新服务器失败，请确认电视能访问外网后重试。"
            else -> t.message ?: "检查更新失败"
        }
    }

    private fun rewriteApkUrl(url: String): List<String> {
        val urls = linkedSetOf(url)
        if (url.contains("swingbook.cn", ignoreCase = true) ||
            url.contains("ios-beta/lan-media-tv.apk", ignoreCase = true)
        ) {
            urls.addAll(apkFallbackUrls)
        } else {
            urls.add(url)
            urls.addAll(apkFallbackUrls)
        }
        return urls.toList()
    }

    private fun fetchMeta(url: String): UpdateCheckResult {
        val req = Request.Builder().url("$url?t=${System.currentTimeMillis()}").get()
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return UpdateCheckResult.Error("无法读取更新信息（HTTP ${resp.code}）")
            val json = JSONObject(resp.body?.string().orEmpty())
            val available = json.optBoolean("available", false)
            if (!available) return UpdateCheckResult.Unavailable
            val latestCode = json.optInt("versionCode", 0)
            if (latestCode <= BuildConfig.VERSION_CODE) return UpdateCheckResult.Latest
            val notes = buildList {
                val arr = json.optJSONArray("changeNotes")
                if (arr != null) {
                    for (i in 0 until arr.length()) add(arr.optString(i))
                }
            }
            val apkUrl = json.optString("apkUrl").ifBlank {
                BuildConfig.UPDATE_APK_URL
            }
            return UpdateCheckResult.Available(
                UpdateMeta(
                    available = true,
                    version = json.optString("version", "?"),
                    versionCode = latestCode,
                    apkUrl = apkUrl,
                    changeNotes = notes,
                ),
            )
        }
    }

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        for (url in metaUrls) {
            try {
                return@withContext fetchMeta(url)
            } catch (t: Throwable) {
                lastError = t
                // 域名解析失败继续试 IP；其它错误也继续试备用地址
            }
        }
        UpdateCheckResult.Error(friendlyNetworkError(lastError ?: Exception("检查更新失败")))
    }

    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        onProgress: (written: Long, total: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        for (url in rewriteApkUrl(apkUrl)) {
            try {
                val out = apkCacheFile(context)
                if (out.exists()) out.delete()
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("下载失败 HTTP ${resp.code}")
                    val body = resp.body ?: error("空响应")
                    val total = body.contentLength().coerceAtLeast(0L)
                    out.outputStream().use { sink ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(64 * 1024)
                            var written = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                sink.write(buf, 0, n)
                                written += n
                                onProgress(written, total)
                            }
                        }
                    }
                    if (out.length() < 512 * 1024) error("安装包过小，可能下载不完整")
                    return@withContext Result.success(out)
                }
            } catch (t: Throwable) {
                lastError = t
            }
        }
        Result.failure(Exception(friendlyNetworkError(lastError ?: Exception("下载失败"))))
    }

    fun installApk(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            }
        }
        context.startActivity(intent)
    }

    fun metaToJson(meta: UpdateMeta): JSONObject = JSONObject().apply {
        put("available", meta.available)
        put("version", meta.version)
        put("versionCode", meta.versionCode)
        put("apkUrl", meta.apkUrl)
        put("changeNotes", JSONArray(meta.changeNotes))
    }
}
