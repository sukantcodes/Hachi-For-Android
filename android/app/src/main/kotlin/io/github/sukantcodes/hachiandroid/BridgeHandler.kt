package io.github.sukantcodes.hachiandroid

import org.json.JSONException
import org.json.JSONObject
import java.security.MessageDigest

data class LaunchInfo(val gatewayToken: String, val gatewayPort: Int)
data class BridgeResponse(val status: Int, val body: String)

/** Bridge protocol v1 (see contract/bridge_v1.json). Pure logic: no sockets, so it is unit-testable on the JVM. */
class BridgeHandler(
    private val bridgeToken: String,
    private val launch: LaunchInfo,
    private val store: EncryptedSecretStore,
) {
    fun handle(method: String, path: String, authorization: String?, body: String?): BridgeResponse {
        if (!authorized(authorization)) return json(401, JSONObject().put("error", "unauthorized"))
        return try {
            when {
                method == "GET" && path == "/v1/ping" -> json(200, JSONObject().put("ok", true))
                method == "GET" && path == "/v1/launch" -> json(
                    200,
                    JSONObject().put("v", 1).put("gateway_token", launch.gatewayToken).put("gateway_port", launch.gatewayPort),
                )
                method == "POST" && path.startsWith("/v1/secrets/") -> secrets(path.removePrefix("/v1/secrets/"), body)
                else -> json(404, JSONObject().put("error", "not found"))
            }
        } catch (e: JSONException) {
            json(400, JSONObject().put("error", "bad request"))
        } catch (e: IllegalStateException) {
            json(500, JSONObject().put("error", "store unavailable"))
        }
    }

    private fun secrets(op: String, body: String?): BridgeResponse {
        if (op !in setOf("get", "set", "delete")) return json(404, JSONObject().put("error", "not found"))
        if (body == null || body.length > MAX_BODY) return json(400, JSONObject().put("error", "bad request"))
        val req = JSONObject(body)
        val service = req.getString("service")
        val username = req.getString("username")
        return when (op) {
            "get" -> json(200, JSONObject().put("value", store.get(service, username) ?: JSONObject.NULL))
            "set" -> {
                store.set(service, username, req.getString("value"))
                json(200, JSONObject().put("ok", true))
            }
            else -> json(200, JSONObject().put("deleted", store.delete(service, username)))
        }
    }

    private fun authorized(header: String?): Boolean {
        val expected = "Bearer $bridgeToken".toByteArray()
        return header != null && MessageDigest.isEqual(header.toByteArray(), expected) // constant-time
    }

    private fun json(status: Int, obj: JSONObject) = BridgeResponse(status, obj.toString())

    private companion object {
        const val MAX_BODY = 1_000_000
    }
}
