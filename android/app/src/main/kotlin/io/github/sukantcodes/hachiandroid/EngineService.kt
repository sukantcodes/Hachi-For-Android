package io.github.sukantcodes.hachiandroid

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import java.io.File
import java.security.SecureRandom
import java.util.Base64

/**
 * Owns the engine lifecycle: loopback bridge (Keystore secrets) -> start engine in Termux -> health monitoring.
 * Not implemented yet: automatic restart, backoff, log capture.
 */
class EngineService : Service() {
    @Volatile private var running = false
    private var server: BridgeServer? = null
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEngine()
            stopSelf()
            return START_NOT_STICKY
        }
        enterForeground()
        if (!running) startEngine()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopEngine()
        super.onDestroy()
    }

    private fun enterForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Hachi engine", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, CHANNEL)
            .setContentTitle("Hachi engine")
            .setContentText("Local agent engine is running")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun startEngine() {
        running = true
        EngineState.begin()
        EngineState.set(Phase.STARTING, "Starting secret bridge")
        worker = Thread({ runEngine() }, "engine-supervisor").also { it.start() }
    }

    private fun runEngine() {
        try {
            val store = EncryptedSecretStore(File(filesDir, "secrets.json"), AesGcmCipher { KeystoreKey.get() })
            if (store.get("hachi", "GEMINI_API_KEY").isNullOrBlank()) {
                return fail("Google AI Studio Gemini API key is not configured. Add it in AI provider setup, then start the engine again.")
            }
            val gatewayToken = store.get("hachi-app", "gateway-token")
                ?: randomToken().also { store.set("hachi-app", "gateway-token", it) }
            val bridgeToken = randomToken()
            val srv = BridgeServer(BridgeHandler(bridgeToken, LaunchInfo(gatewayToken, GATEWAY_PORT), store))
            srv.start(5000, false)
            server = srv

            EngineState.set(Phase.STARTING, "Asking Termux to start the engine")
            when (val r = TermuxLauncher.launch(this, srv.url, bridgeToken)) {
                is LaunchResult.Sent -> Unit
                is LaunchResult.NotInstalled -> return fail("Termux is not installed")
                is LaunchResult.PermissionDenied -> return fail("Termux RUN_COMMAND permission denied")
                is LaunchResult.Failed -> return fail("Launch failed: ${r.reason}")
            }

            val base = "http://127.0.0.1:$GATEWAY_PORT"
            val deadline = System.currentTimeMillis() + START_TIMEOUT_MS
            var probes = 0
            var alive = false
            while (running && System.currentTimeMillis() < deadline) {
                val h = GatewayClient.health(base)
                probes++
                EngineState.probe("health probe #$probes: ${h.detail}")
                EngineState.set(Phase.STARTING, "Waiting for the engine to answer on port $GATEWAY_PORT")
                if (h.alive) { alive = true; break }
                if (EngineState.termuxFailed) return fail("Termux command ended with an error: ${EngineState.termuxReport}")
                Thread.sleep(1000)
            }
            if (!running) return
            if (!alive) {
                val extra = if (EngineState.termuxReport.isNotEmpty()) " Termux said: ${EngineState.termuxReport}" else " Termux reported nothing (check allow-external-apps and the launcher path)."
                return fail("Engine did not become healthy in ${START_TIMEOUT_MS / 1000}s.$extra")
            }
            EngineState.setGatewayToken(gatewayToken)
            EngineState.set(Phase.RUNNING, "Gateway healthy on 127.0.0.1:$GATEWAY_PORT")

            var misses = 0
            while (running) {
                Thread.sleep(5000)
                misses = if (GatewayClient.health(base).alive) 0 else misses + 1
                if (misses >= 3) return fail("Engine stopped responding")
            }
        } catch (e: InterruptedException) {
            // stopping
        } catch (e: Exception) {
            fail("${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun fail(msg: String) {
        running = false
        EngineState.setGatewayToken(null)
        server?.stop() // do not leave the app-side bridge or Termux watchdog orphaned
        server = null
        EngineState.set(Phase.ERROR, msg)
    }

    private fun stopEngine() {
        running = false
        EngineState.setGatewayToken(null)
        worker?.interrupt()
        server?.stop() // engine's bridge watchdog then exits the gateway within ~30s
        server = null
        if (EngineState.phase != Phase.ERROR) EngineState.set(Phase.STOPPED)
    }

    private fun randomToken(): String {
        val b = ByteArray(32)
        SecureRandom().nextBytes(b)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    }

    companion object {
        const val ACTION_STOP = "io.github.sukantcodes.hachiandroid.STOP"
        const val GATEWAY_PORT = 8787
        private const val CHANNEL = "engine"
        private const val NOTIF_ID = 1
        private const val START_TIMEOUT_MS = 180_000L
    }
}
