package com.yunswing.lanmedia

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

class ControlServer(
    private val context: Context,
    port: Int,
    private val onOpenUrl: (String) -> Unit,
    private val currentUrlProvider: () -> String?,
) : NanoHTTPD(port) {

    @Volatile
    var lastError: String? = null
        private set

    override fun serve(session: IHTTPSession): Response {
        return try {
            when {
                session.method == Method.OPTIONS -> cors(newFixedLengthResponse(Response.Status.NO_CONTENT, MIME_PLAINTEXT, ""))
                session.uri == "/" || session.uri == "/index.html" -> serveAsset("control.html", "text/html; charset=utf-8")
                session.uri == "/api/health" && session.method == Method.GET -> json(200, mapOf("ok" to true))
                session.uri == "/api/status" && session.method == Method.GET -> {
                    val body = JSONObject()
                        .put("ok", true)
                        .put("currentUrl", currentUrlProvider() ?: "")
                        .put("ips", JSONArray(NetworkUtils.lanIpv4Addresses()))
                        .put("port", listeningPort)
                    cors(
                        newFixedLengthResponse(
                            Response.Status.OK,
                            "application/json; charset=utf-8",
                            body.toString(),
                        ),
                    )
                }
                session.uri == "/api/open" && session.method == Method.POST -> handleOpen(session)
                else -> json(404, mapOf("ok" to false, "error" to "not_found"))
            }
        } catch (e: Exception) {
            lastError = e.message
            json(500, mapOf("ok" to false, "error" to (e.message ?: "server_error")))
        }
    }

    private fun handleOpen(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        session.parseBody(files)
        val rawBody = files["postData"].orEmpty()
        val url = when {
            rawBody.isNotBlank() && rawBody.trimStart().startsWith("{") ->
                JSONObject(rawBody).optString("url").trim()
            else ->
                (files["url"] ?: session.parms["url"] ?: "").trim()
        }
        val normalized = normalizeUrl(url)
            ?: return json(400, mapOf("ok" to false, "error" to "invalid_url"))
        onOpenUrl(normalized)
        return json(200, mapOf("ok" to true, "url" to normalized))
    }

    private fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = when {
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> "https://$trimmed"
        }
        return try {
            val uri = java.net.URI(withScheme)
            if (uri.host.isNullOrBlank()) null else withScheme
        } catch (_: Exception) {
            null
        }
    }

    private fun serveAsset(name: String, mime: String): Response {
        val bytes = context.assets.open(name).use { it.readBytes() }
        val res = newFixedLengthResponse(
            Response.Status.OK,
            mime,
            ByteArrayInputStream(bytes),
            bytes.size.toLong(),
        )
        return cors(res)
    }

    private fun json(code: Int, body: Map<String, Any?>): Response {
        val status = Response.Status.lookup(code) ?: Response.Status.INTERNAL_ERROR
        val payload = JSONObject(body).toString()
        return cors(newFixedLengthResponse(status, "application/json; charset=utf-8", payload))
    }

    private fun cors(response: Response): Response {
        response.addHeader("Access-Control-Allow-Origin", "*")
        response.addHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        response.addHeader("Access-Control-Allow-Headers", "Content-Type")
        response.addHeader("Cache-Control", "no-store")
        return response
    }
}
