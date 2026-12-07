package io.github.sukantcodes.hachiandroid

enum class Phase { STOPPED, STARTING, RUNNING, ERROR }

/** Process-wide engine status shown by the UI. */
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

    fun begin() {
        startedAtMs = System.currentTimeMillis()
        probeDetail = ""
        termuxReport = ""
        termuxFailed = false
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
