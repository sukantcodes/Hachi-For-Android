package io.github.sukantcodes.hachiandroid

import fi.iki.elonen.NanoHTTPD
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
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
}
