package io.github.sukantcodes.hachiandroid

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.KeyGenerator

/** Runs contract/bridge_v1.json (shared with the Python suite) against the real handler and the real HTTP server. */
class BridgeContractTest {
    @get:Rule val tmp = TemporaryFolder()

    private val contract = JSONObject(File(System.getProperty("contract.dir"), "bridge_v1.json").readText())
    private val setup = contract.getJSONObject("setup")
    private val cases = contract.getJSONArray("cases")
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun handler() = BridgeHandler(
        setup.getString("bridge_token"),
        LaunchInfo(setup.getString("gateway_token"), setup.getInt("gateway_port")),
        EncryptedSecretStore(tmp.newFile("c${System.nanoTime()}.json").also { it.delete() }, AesGcmCipher { key }),
    )

    private fun assertJson(name: String, expected: JSONObject, actual: String) {
        // JSONObject.similar compares structure and values, including JSONObject.NULL.
        assert(expected.similar(JSONObject(actual))) { "$name: expected $expected got $actual" }
    }

    @Test fun handlerFollowsContract() {
        val h = handler()
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val auth = if (c.getBoolean("auth")) "Bearer ${setup.getString("bridge_token")}" else null
            val body = if (c.isNull("body")) null else c.getString("body")
            val r = h.handle(c.getString("method"), c.getString("path"), auth, body)
            assertEquals(c.getString("name"), c.getInt("status"), r.status)
            assertJson(c.getString("name"), c.getJSONObject("json"), r.body)
        }
    }

    @Test fun serverFollowsContractOverRealHttp() {
        val server = BridgeServer(handler())
        server.start(5000, false)
        try {
            for (i in 0 until cases.length()) {
                val c = cases.getJSONObject(i)
                val conn = URL(server.url + c.getString("path")).openConnection() as HttpURLConnection
                conn.requestMethod = c.getString("method")
                if (c.getBoolean("auth")) conn.setRequestProperty("Authorization", "Bearer ${setup.getString("bridge_token")}")
                if (!c.isNull("body")) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(c.getString("body").toByteArray()) }
                }
                val status = conn.responseCode
                val text = (if (status < 400) conn.inputStream else conn.errorStream).bufferedReader().readText()
                assertEquals(c.getString("name"), c.getInt("status"), status)
                assertJson(c.getString("name"), c.getJSONObject("json"), text)
            }
        } finally {
            server.stop()
        }
    }
}
