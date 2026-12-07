package io.github.sukantcodes.hachiandroid

/** What Termux reports back (via our PendingIntent) when the launched command ends. */
data class TermuxResult(
    val stdout: String?,
    val stderr: String?,
    val exitCode: Int?,
    val err: Int?,
    val errmsg: String?,
) {
    /** A non-zero exit code or an error message from Termux itself. */
    fun failed(): Boolean = (exitCode ?: 0) != 0 || !errmsg.isNullOrBlank()

    /** Short human-readable report; keeps the END of long outputs because errors appear last. */
    fun summary(maxChars: Int = 1500): String = buildString {
        append("exit=").append(exitCode ?: "?")
        if (!errmsg.isNullOrBlank()) append(" errmsg=").append(errmsg)
        if (!stderr.isNullOrBlank()) append("\nstderr: ").append(tail(stderr, maxChars))
        if (!stdout.isNullOrBlank()) append("\nstdout: ").append(tail(stdout, maxChars))
    }

    private fun tail(s: String, n: Int) = if (s.length <= n) s.trim() else "…" + s.takeLast(n).trim()
}
