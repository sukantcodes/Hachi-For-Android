package io.github.sukantcodes.hachiandroid

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Minimal status/control screen. The real UI is Stage 5; this exists to run and diagnose the engine lifecycle. */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        status = TextView(this).apply { textSize = 15f }
        root.addView(TextView(this).apply { text = "Hachi for Android (unofficial port)"; textSize = 20f })
        root.addView(status)
        root.addView(button("Grant permissions") { requestNeededPermissions() })
        root.addView(button("Start engine") { start() })
        root.addView(button("Stop engine") {
            startService(Intent(this, EngineService::class.java).setAction(EngineService.ACTION_STOP))
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresh)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun requestNeededPermissions() {
        val wanted = mutableListOf(RUN_COMMAND)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        requestPermissions(wanted.toTypedArray(), 1)
    }

    private fun start() {
        startForegroundService(Intent(this, EngineService::class.java))
    }

    private fun render() {
        val termux = TermuxLauncher.isInstalled(packageManager)
        val sb = StringBuilder()
        sb.appendLine("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.MODEL}")
        sb.appendLine("Termux installed: $termux")
        sb.appendLine("RUN_COMMAND permission: ${granted(RUN_COMMAND)}")
        if (Build.VERSION.SDK_INT >= 33) sb.appendLine("Notifications permission: ${granted(Manifest.permission.POST_NOTIFICATIONS)}")
        sb.appendLine()
        sb.appendLine("Engine: ${EngineState.phase} ${EngineState.message}")
        if (EngineState.startedAtMs > 0 && (EngineState.phase == Phase.STARTING || EngineState.phase == Phase.RUNNING)) {
            sb.appendLine("Elapsed: ${(System.currentTimeMillis() - EngineState.startedAtMs) / 1000}s")
        }
        if (EngineState.probeDetail.isNotEmpty()) sb.appendLine(EngineState.probeDetail)
        if (EngineState.termuxReport.isNotEmpty()) sb.appendLine("Termux result: ${EngineState.termuxReport}")
        if (!termux || !granted(RUN_COMMAND)) {
            sb.appendLine()
            sb.appendLine("Setup: install Termux (F-Droid/GitHub), then in Termux run:")
            sb.appendLine("mkdir -p ~/.termux && echo 'allow-external-apps=true' >> ~/.termux/termux.properties")
            sb.appendLine("and restart Termux. Then tap 'Grant permissions'.")
        }
        status.text = sb.toString()
    }

    private companion object {
        const val RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
    }
}
