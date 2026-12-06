package io.github.sukantcodes.hachiandroid

enum class Phase { STOPPED, STARTING, RUNNING, ERROR }

/** Process-wide engine status shown by the UI. */
object EngineState {
    @Volatile var phase: Phase = Phase.STOPPED
        private set
    @Volatile var message: String = ""
        private set

    fun set(p: Phase, msg: String = "") {
        phase = p
        message = msg
    }
}
