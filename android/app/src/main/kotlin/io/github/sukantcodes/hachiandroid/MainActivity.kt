package io.github.sukantcodes.hachiandroid

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors

/** Minimal native controller and first real chat surface; the full UI remains a later stage. */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var prompt: EditText
    private lateinit var sendButton: Button
    private lateinit var geminiKeyInput: EditText
    private lateinit var providerStatus: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var historyLoading = false
    @Volatile private var historyLoaded = false

    private val refresh = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1000)
        }
    }

    private val preferences by lazy { getSharedPreferences("hachi_chat", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        status = TextView(this).apply { textSize = 14f }
        transcript = TextView(this).apply {
            textSize = 15f
            setPadding(pad / 2, pad, pad / 2, pad)
            text = "Start the Hachi engine, then send a message to your agent."
        }
        prompt = EditText(this).apply {
            hint = "Message Hachi…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 2
            maxLines = 5
        }
        sendButton = button("Send") { sendMessage() }.apply { isEnabled = false }
        geminiKeyInput = EditText(this).apply {
            hint = "Google AI Studio API key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        providerStatus = TextView(this).apply {
            textSize = 13f
            text = if (hasGeminiKey()) "Gemini key: saved securely on this device" else "Gemini key: not configured"
        }

        root.addView(TextView(this).apply {
            text = "Hachi for Android (unofficial port)"
            textSize = 20f
        })
        root.addView(status)
        root.addView(TextView(this).apply {
            text = "AI provider setup"
            textSize = 18f
            setPadding(0, pad, 0, pad / 2)
        })
        root.addView(TextView(this).apply {
            text = "Google AI Studio · Gemini (default). Your key is encrypted with Android Keystore and is never sent to this app's server."
            textSize = 13f
        })
        root.addView(geminiKeyInput)
        root.addView(button("Save Gemini API key") { saveGeminiKey() })
        root.addView(providerStatus)
        root.addView(button("Grant permissions") { requestNeededPermissions() })
        root.addView(button("Start engine") { start() })
        root.addView(button("Stop engine") {
            startService(Intent(this, EngineService::class.java).setAction(EngineService.ACTION_STOP))
        })
        root.addView(TextView(this).apply {
            text = "Agent chat"
            textSize = 18f
            setPadding(0, pad, 0, pad / 2)
        })
        root.addView(transcript, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (resources.displayMetrics.heightPixels * 0.34f).toInt(),
        ))
        root.addView(prompt, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        root.addView(sendButton)
        root.addView(button("New conversation") {
            preferences.edit().remove(KEY_SESSION_ID).apply()
            historyLoaded = true
            transcript.text = "New conversation. Send a message to begin."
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

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun secretStore() = EncryptedSecretStore(
        java.io.File(filesDir, "secrets.json"),
        AesGcmCipher { KeystoreKey.get() },
    )

    private fun hasGeminiKey(): Boolean = try {
        !secretStore().get("hachi", "GEMINI_API_KEY").isNullOrBlank()
    } catch (_: Exception) {
        false
    }

    private fun saveGeminiKey() {
        val key = geminiKeyInput.text.toString().trim()
        if (key.isEmpty()) {
            providerStatus.text = "Enter your Google AI Studio API key first."
            return
        }
        try {
            secretStore().set("hachi", "GEMINI_API_KEY", key)
            geminiKeyInput.setText("")
            providerStatus.text = "Gemini key saved securely. Stop the engine if running, then tap Start engine."
        } catch (e: Exception) {
            providerStatus.text = "Could not save the key: ${e.message ?: "secure storage error"}"
        }
    }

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
        sendButton.isEnabled = EngineState.phase == Phase.RUNNING
        maybeLoadHistory()
    }

    private fun maybeLoadHistory() {
        val sessionId = preferences.getString(KEY_SESSION_ID, null) ?: return
        if (EngineState.phase != Phase.RUNNING || historyLoading || historyLoaded) return
        val token = EngineState.gatewayToken() ?: return
        historyLoading = true
        io.execute {
            try {
                val messages = GatewayClient.getMessages(GATEWAY_URL, token, sessionId)
                handler.post {
                    transcript.text = messages.joinToString("\n\n") { message ->
                        val speaker = if (message.role == "user") "You" else "Hachi"
                        "$speaker:\n${message.content}"
                    }.ifBlank { "Conversation restored. Send a message to continue." }
                    historyLoaded = true
                    historyLoading = false
                }
            } catch (e: Exception) {
                handler.post {
                    if (e is GatewayException && e.statusCode == 404) {
                        preferences.edit().remove(KEY_SESSION_ID).apply()
                        transcript.text = "The saved conversation no longer exists on the engine. A fresh conversation will be created when you send your next message."
                    } else {
                        transcript.text = "Could not restore this conversation: ${e.message ?: "gateway error"}"
                    }
                    historyLoaded = true
                    historyLoading = false
                }
            }
        }
    }

    private fun sendMessage() {
        val text = prompt.text.toString().trim()
        if (text.isEmpty() || EngineState.phase != Phase.RUNNING) return
        val token = EngineState.gatewayToken() ?: run {
            appendTranscript("System", "Gateway authentication is not ready. Restart the engine.")
            return
        }
        prompt.setText("")
        sendButton.isEnabled = false
        appendTranscript("You", text)
        appendTranscript("Hachi", "Working…")
        io.execute {
            try {
                var sessionId = preferences.getString(KEY_SESSION_ID, null)
                    ?.takeIf { it.isNotBlank() }
                    ?: GatewayClient.createSession(GATEWAY_URL, token).also {
                        preferences.edit().putString(KEY_SESSION_ID, it).apply()
                    }
                val answer = try {
                    GatewayClient.sendMessage(GATEWAY_URL, token, sessionId, text)
                } catch (e: GatewayException) {
                    if (e.statusCode != 404) throw e
                    // The engine may have restarted and discarded its in-memory session.
                    // Replace only the stale session ID; keep the user's message and key.
                    sessionId = GatewayClient.createSession(GATEWAY_URL, token)
                    preferences.edit().putString(KEY_SESSION_ID, sessionId).apply()
                    GatewayClient.sendMessage(GATEWAY_URL, token, sessionId, text)
                }
                handler.post {
                    replaceWorkingReply(answer.ifBlank { "(Hachi returned an empty response.)" })
                    historyLoaded = true
                    sendButton.isEnabled = EngineState.phase == Phase.RUNNING
                }
            } catch (e: Exception) {
                handler.post {
                    replaceWorkingReply("Request failed: ${e.message ?: e.javaClass.simpleName}")
                    sendButton.isEnabled = EngineState.phase == Phase.RUNNING
                }
            }
        }
    }

    private fun appendTranscript(speaker: String, text: String) {
        val current = transcript.text.toString()
        transcript.text = if (current.isBlank()) "$speaker:\n$text" else "$current\n\n$speaker:\n$text"
    }

    private fun replaceWorkingReply(text: String) {
        val current = transcript.text.toString()
        val marker = "\n\nHachi:\nWorking…"
        transcript.text = if (current.endsWith(marker)) {
            current.removeSuffix(marker) + "\n\nHachi:\n" + text
        } else {
            "$current\n\nHachi:\n$text"
        }
    }

    private companion object {
        const val RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
        const val GATEWAY_URL = "http://127.0.0.1:${EngineService.GATEWAY_PORT}"
        const val KEY_SESSION_ID = "active_session_id"
    }
}
