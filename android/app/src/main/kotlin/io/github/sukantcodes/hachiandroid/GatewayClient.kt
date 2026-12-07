package io.github.sukantcodes.hachiandroid

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class Health(val alive: Boolean, val detail: String)
data class GatewayMessage(val role: String, val content: String, val timestamp: String? = null)

class GatewayException(val statusCode: Int, message: String) : IOException(message)

/** Authenticated client for the pinned upstream Hachi gateway API. */
object GatewayClient {
    fun health(baseUrl: String, timeoutMs: Int = 2000): Health = try {
        val c = URL("${baseUrl.trimEnd('/')}/health").openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        try {
            val code = c.responseCode
            Health(code == 200, "HTTP $code")
        } finally {
            c.disconnect()
        }
    } catch (e: IOException) {
        Health(false, e.message ?: "unreachable")
    }

    fun createSession(baseUrl: String, token: String): String {
        val body = JSONObject()
            .put("client_id", "hachi-android")
            .put("surface", "android")
            .put("protocol_version", "1.0")
            .put("capabilities", JSONArray())
        val response = request("POST", baseUrl, "/sessions", token, body)
        return JSONObject(response).getString("session_id")
    }

    fun sendMessage(baseUrl: String, token: String, sessionId: String, prompt: String): String {
        require(prompt.isNotBlank()) { "Message cannot be empty" }
        val body = JSONObject()
            .put("prompt", prompt)
            .put("attachment_ids", JSONArray())
            .put("idempotency_key", "android-${UUID.randomUUID()}")
        val path = "/sessions/${encodePathSegment(sessionId)}/messages"
        val response = request("POST", baseUrl, path, token, body)
        return JSONObject(response).optString("response", "")
    }

    fun getMessages(baseUrl: String, token: String, sessionId: String): List<GatewayMessage> {
        val path = "/sessions/${encodePathSegment(sessionId)}/messages?limit=200"
        val response = request("GET", baseUrl, path, token, null)
        val array = JSONObject(response).optJSONArray("messages") ?: JSONArray()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val role = item.optString("role", "")
                val content = item.optString("content", "")
                if (role in setOf("user", "assistant", "tool") && content.isNotBlank()) {
                    add(GatewayMessage(role, content, item.optString("timestamp").takeIf { it.isNotBlank() }))
                }
            }
        }
    }

    private fun request(
        method: String,
        baseUrl: String,
        path: String,
        token: String,
        body: JSONObject?,
    ): String {
        require(token.isNotBlank()) { "Gateway authentication is not available" }
        val connection = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = REQUEST_TIMEOUT_MS
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Accept", "application/json")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = try {
                    val error = JSONObject(payload)
                    val message = error.optString("message").ifBlank { error.optString("detail") }
                    val errorCode = error.optString("code")
                    val correlationId = error.optJSONObject("details")?.optString("correlation_id").orEmpty()
                    buildList {
                        if (errorCode.isNotBlank()) add(errorCode)
                        if (message.isNotBlank()) add(message)
                        if (correlationId.isNotBlank()) add("Reference: $correlationId")
                    }.joinToString(" — ")
                } catch (_: Exception) { "" }
                throw GatewayException(code, detail.ifBlank { "Hachi gateway returned HTTP $code" })
            }
            return payload
        } finally {
            connection.disconnect()
        }
    }

    private fun encodePathSegment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val REQUEST_TIMEOUT_MS = 300_000
}
