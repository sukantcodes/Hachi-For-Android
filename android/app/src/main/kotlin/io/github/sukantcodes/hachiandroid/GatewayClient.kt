package io.github.sukantcodes.hachiandroid

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Health(val alive: Boolean, val detail: String)

/** Liveness probe against the upstream gateway (`GET /health`, unauthenticated upstream). */
object GatewayClient {
    fun health(baseUrl: String, timeoutMs: Int = 2000): Health = try {
        val c = URL("$baseUrl/health").openConnection() as HttpURLConnection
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
}
