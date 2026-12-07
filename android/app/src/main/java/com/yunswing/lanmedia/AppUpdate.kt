package com.yunswing.lanmedia

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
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

    private fun apkCacheFile(context: Context): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        return File(dir, "lan-media-tv-update.apk")
    }

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${BuildConfig.UPDATE_META_URL}?t=${System.currentTimeMillis()}"
            val req = Request.Builder().url(url).get()
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext UpdateCheckResult.Error("无法读取更新信息（HTTP ${resp.code}）")
                val json = JSONObject(resp.body?.string().orEmpty())
                val available = json.optBoolean("available", false)
                if (!available) return@withContext UpdateCheckResult.Unavailable
                val latestCode = json.optInt("versionCode", 0)
                if (latestCode <= BuildConfig.VERSION_CODE) return@withContext UpdateCheckResult.Latest
                val notes = buildList {
                    val arr = json.optJSONArray("changeNotes")
                    if (arr != null) {
                        for (i in 0 until arr.length()) add(arr.optString(i))
                    }
                }
                val apkUrl = json.optString("apkUrl").ifBlank {
                    BuildConfig.UPDATE_APK_URL
                }
                val meta = UpdateMeta(
                    available = true,
                    version = json.optString("version", "?"),
                    versionCode = latestCode,
                    apkUrl = apkUrl,
                    changeNotes = notes,
                )
                UpdateCheckResult.Available(meta)
            }
        }.getOrElse {
            UpdateCheckResult.Error(it.message ?: "检查更新失败")
        }
    }

    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        onProgress: (written: Long, total: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val out = apkCacheFile(context)
            if (out.exists()) out.delete()
            val req = Request.Builder().url(apkUrl).get().build()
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
                out
            }
        }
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