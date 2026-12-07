package io.github.sukantcodes.hachiandroid

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Receives the command result Termux sends through the PendingIntent given in RUN_COMMAND. */
class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val b = intent.getBundleExtra("result") ?: return
        val r = TermuxResult(
            stdout = b.getString("stdout"),
            stderr = b.getString("stderr"),
            exitCode = if (b.containsKey("exitCode")) b.getInt("exitCode") else null,
            err = if (b.containsKey("err")) b.getInt("err") else null,
            errmsg = b.getString("errmsg"),
        )
        EngineState.termuxResult(r.summary(), r.failed())
    }
}
