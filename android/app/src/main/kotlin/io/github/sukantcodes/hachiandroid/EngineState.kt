package io.github.sukantcodes.hachiandroid

enum class Phase { STOPPED, STARTING, RUNNING, ERROR }

/** Process-wide engine status shown by the UI. The gateway token is memory-only. */
object EngineState {
    @Volatile var phase: Phase = Phase.STOPPED
        private set
    @Volatile var message: String = ""
        private set
    @Volatile var startedAtMs: Long = 0
        private set
    @Volatile var probeDetail: String = ""
        private set
    @Volatile var termuxReport: String = ""
        private set
    @Volatile var termuxFailed: Boolean = false
        private set
    @Volatile private var gatewayTokenValue: String? = null

    fun gatewayToken(): String? = gatewayTokenValue

    fun setGatewayToken(token: String?) {
        gatewayTokenValue = token
    }

    fun begin() {
        startedAtMs = System.currentTimeMillis()
        probeDetail = ""
        termuxReport = ""
        termuxFailed = false
        gatewayTokenValue = null
    }

    fun set(p: Phase, msg: String = "") {
        phase = p
        message = msg
    }

    fun probe(detail: String) {
        probeDetail = detail
    }

    fun termuxResult(report: String, failed: Boolean) {
        termuxReport = report
        termuxFailed = failed
    }
}
