package io.github.sukantcodes.hachiandroid

import fi.iki.elonen.NanoHTTPD
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherAndGatewayTest {
    private class StatusServer(private val status: NanoHTTPD.Response.IStatus) : NanoHTTPD("127.0.0.1", 0) {
        override fun serve(session: IHTTPSession): Response = newFixedLengthResponse(status, "text/plain", "")
    }

    @Test fun termuxArgumentsMatchPythonLauncherFlags() {
        assertArrayEquals(
            arrayOf("--bridge-url", "http://127.0.0.1:1234", "--bridge-token", "tok"),
            TermuxLauncher.buildArguments("http://127.0.0.1:1234", "tok"),
        )
    }

    @Test fun healthTrueOn200FalseOn503AndUnreachable() {
        val ok = StatusServer(NanoHTTPD.Response.Status.OK).also { it.start(2000, false) }
        val base = "http://127.0.0.1:${ok.listeningPort}"
        try {
            assertTrue(GatewayClient.health(base).alive)
        } finally {
            ok.stop()
        }
        assertFalse(GatewayClient.health(base, 500).alive) // server is now stopped

        val bad = StatusServer(NanoHTTPD.Response.Status.SERVICE_UNAVAILABLE).also { it.start(2000, false) }
        try {
            assertFalse(GatewayClient.health("http://127.0.0.1:${bad.listeningPort}").alive)
        } finally {
            bad.stop()
        }
    }

    private class ApiServer : NanoHTTPD("127.0.0.1", 0) {
        @Volatile var authOk = false
        @Volatile var receivedPrompt = ""
        override fun serve(session: IHTTPSession): Response {
            authOk = session.headers["authorization"] == "Bearer test-gateway-token"
            return when {
                session.method == Method.POST && session.uri == "/sessions" -> {
                    val body = HashMap<String, String>()
                    session.parseBody(body)
                    org.json.JSONObject(body["postData"] ?: "{}") // validate that the JSON body is parseable
                    newFixedLengthResponse(
                        Response.Status.OK,
                        "application/json",
                        org.json.JSONObject().put("accepted", true).put("session_id", "session-123")
                            .put("protocol_version", "1.0").put("server_capabilities", org.json.JSONArray()).toString(),
                    )
                }
                session.method == Method.POST && session.uri == "/sessions/session-123/messages" -> {
                    val body = HashMap<String, String>()
                    session.parseBody(body)
                    receivedPrompt = org.json.JSONObject(body["postData"] ?: "{}").optString("prompt")
                    newFixedLengthResponse(Response.Status.OK, "application/json", """{"response":"Agent reply"}""")
                }
                session.method == Method.GET && session.uri.startsWith("/sessions/session-123/messages") ->
                    newFixedLengthResponse(
                        Response.Status.OK,
                        "application/json",
                        """{"session_id":"session-123","messages":[{"role":"user","content":"Hi"},{"role":"assistant","content":"Hello","timestamp":"now"}]}""",
                    )
                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "application/json", """{"detail":"not found"}""")
            }
        }
    }

    @Test fun authenticatedSessionChatAndHistoryUseUpstreamGatewayContract() {
        val server = ApiServer().also { it.start(2000, false) }
        val base = "http://127.0.0.1:${server.listeningPort}"
        try {
            val sessionId = GatewayClient.createSession(base, "test-gateway-token")
            assertEquals("session-123", sessionId)
            val answer = GatewayClient.sendMessage(base, "test-gateway-token", sessionId, "Do the task")
            assertEquals("Agent reply", answer)
            assertEquals("Do the task", server.receivedPrompt)
            val history = GatewayClient.getMessages(base, "test-gateway-token", sessionId)
            assertEquals(2, history.size)
            assertEquals("user", history[0].role)
            assertEquals("Hello", history[1].content)
            assertTrue(server.authOk)
        } finally {
            server.stop()
        }
    }


    private class ErrorServer : NanoHTTPD("127.0.0.1", 0) {
        override fun serve(session: IHTTPSession): Response = newFixedLengthResponse(
            Response.Status.INTERNAL_ERROR,
            "application/json",
            """{"code":"internal_error","message":"An unexpected error occurred.","details":{"correlation_id":"diag-123"}}""",
        )
    }

    @Test fun gatewayErrorsExposeSafeCorrelationReference() {
        val server = ErrorServer().also { it.start(2000, false) }
        try {
            try {
                GatewayClient.sendMessage(
                    "http://127.0.0.1:${server.listeningPort}",
                    "test-gateway-token",
                    "session-123",
                    "Hi",
                )
                throw AssertionError("Expected GatewayException")
            } catch (e: GatewayException) {
                assertEquals(500, e.statusCode)
                assertTrue(e.message.orEmpty().contains("internal_error"))
                assertTrue(e.message.orEmpty().contains("diag-123"))
            }
        } finally {
            server.stop()
        }
    }

}


    @Test
    fun gatewayExceptionRetainsHttpStatusForSessionRecovery() {
        val missing = GatewayException(404, "session not found")
        val unavailable = GatewayException(503, "provider unavailable")
        assertEquals(404, missing.statusCode)
        assertEquals(503, unavailable.statusCode)
    }
