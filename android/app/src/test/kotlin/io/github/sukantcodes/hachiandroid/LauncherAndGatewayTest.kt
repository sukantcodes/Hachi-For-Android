package io.github.sukantcodes.hachiandroid

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

class LauncherAndGatewayTest {
    @Test fun termuxArgumentsMatchPythonLauncherFlags() {
        assertArrayEquals(
            arrayOf("--bridge-url", "http://127.0.0.1:1234", "--bridge-token", "tok"),
            TermuxLauncher.buildArguments("http://127.0.0.1:1234", "tok"),
        )
    }

    @Test fun healthTrueOn200FalseOn503AndUnreachable() {
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        srv.createContext("/health") { ex -> ex.sendResponseHeaders(200, -1); ex.close() }
        srv.start()
        val base = "http://127.0.0.1:${srv.address.port}"
        try {
            assertTrue(GatewayClient.health(base).alive)
        } finally {
            srv.stop(0)
        }
        assertFalse(GatewayClient.health(base, 500).alive) // now closed

        val bad = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        bad.createContext("/health") { ex -> ex.sendResponseHeaders(503, -1); ex.close() }
        bad.start()
        try {
            assertFalse(GatewayClient.health("http://127.0.0.1:${bad.address.port}").alive)
        } finally {
            bad.stop(0)
        }
    }
}
