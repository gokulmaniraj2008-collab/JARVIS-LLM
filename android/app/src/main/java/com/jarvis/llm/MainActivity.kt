package com.jarvis.llm

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.speech.tts.TextToSpeech
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var tokenInput: EditText
    private lateinit var commandInput: EditText
    private lateinit var status: TextView
    private lateinit var pending: TextView
    private lateinit var listenButton: Button
    private lateinit var confirmButton: Button
    private lateinit var languageButton: Button
    private var language = "en-IN"
    private var pendingAction = JSONObject()
    private lateinit var orbView: TextView
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val workerUrl = "https://jarvis-groq-proxy.gokulmaniraj2008.workers.dev"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        tokenInput.setText(SecretStore.read(this))
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41)
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF050914.toInt())
        }
        status = TextView(this)
        pending = TextView(this)
        commandInput = EditText(this)
        tokenInput = EditText(this)
        listenButton = Button(this)
        confirmButton = Button(this)
        languageButton = Button(this)
        orbView = TextView(this).apply {
            text = "J"
            textSize = 48f
            gravity = Gravity.CENTER
            setTextColor(0xFFEAF8FF.toInt())
            background = orbBackground(0xFF087EBD.toInt())
            elevation = 24f
            contentDescription = "JARVIS. Tap to speak. Long press for setup."
            setOnClickListener { startListening() }
            setOnLongClickListener { showSetup(); true }
        }
        val diameter = (176 * resources.displayMetrics.density).toInt()
        root.addView(orbView, LinearLayout.LayoutParams(diameter, diameter))
        setContentView(root)
        tts = TextToSpeech(this) { result ->
            ttsReady = result == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale("en", "IN")
        }
    }

    private fun orbBackground(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke((3 * resources.displayMetrics.density).toInt(), 0xFF8ADFFF.toInt())
    }

    private fun setOrbState(state: String) {
        if (!::orbView.isInitialized) return
        val color = when (state) {
            "listening" -> 0xFF16A6A0.toInt()
            "thinking" -> 0xFF7655C9.toInt()
            "speaking" -> 0xFF087EBD.toInt()
            "executing" -> 0xFF27865D.toInt()
            "approval" -> 0xFFB7791F.toInt()
            "error" -> 0xFFB83D50.toInt()
            else -> 0xFF087EBD.toInt()
        }
        orbView.background = orbBackground(color)
        orbView.text = when (state) {
            "listening" -> "•••"
            "thinking" -> "◌"
            "speaking" -> ")))"
            "executing" -> "✓"
            "approval" -> "?"
            "error" -> "!"
            else -> "J"
        }
    }

    private fun speakReply(message: String) {
        if (message.isBlank()) return
        setOrbState("speaking")
        if (ttsReady) {
            val locale = if (language == "ta-IN") Locale("ta", "IN") else Locale("en", "IN")
            val result = tts?.setLanguage(locale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale("en", "IN"))
            }
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
        } else {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
        orbView.postDelayed({ if (!isFinishing) setOrbState("idle") }, 2500)
    }

    private fun showSetup() {
        val token = EditText(this).apply {
            hint = "JARVIS client token"
            setSingleLine(true)
            inputType = 0x00000081
            setText(SecretStore.read(this@MainActivity))
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("JARVIS setup")
            .setView(token)
            .setPositiveButton("Save token") { _, _ ->
                val value = token.text.toString().trim()
                if (value.isNotBlank()) {
                    SecretStore.save(this, value)
                    speakReply("Secure token saved.")
                } else speakReply("Please enter your client token.")
            }
            .setNeutralButton("Enable screen control") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speakReply("Speech recognition is unavailable on this device.")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41)
            return
        }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        status.text = "Listening…"
        listenButton.isEnabled = false
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { setOrbState("listening") }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { setOrbState("thinking") }
            override fun onError(error: Int) {
                setOrbState("error")
                speakReply("I could not hear that clearly. Please try again.")
                listenButton.isEnabled = true
                recognizer.destroy()
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                commandInput.setText(spoken)
                setOrbState("thinking")
                recognizer.destroy()
                listenButton.isEnabled = true
                understand(spoken)
            }
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        recognizer.startListening(intent)
    }

    private fun understand(command: String) {
        if (command.isBlank()) {
            speakReply("Please say a command.")
            return
        }
        val token = SecretStore.read(this)
        if (token.isBlank()) {
            speakReply("Long press the JARVIS circle to add your secure connection token.")
            return
        }
        setOrbState("thinking")
        listenButton.isEnabled = false
        val screenSnapshot = PhoneControlService.active?.screenContext()
            ?: "Accessibility service is not enabled; screen elements cannot be inspected yet."
        executor.execute {
            try {
                val messages = JSONArray()
                    .put(JSONObject().put("role", "system").put(
                        "content",
                        """You are JARVIS, a safe Android screen assistant. Understand English, Tamil and Tanglish. You receive the user's command and the current screen's accessibility tree. Return ONLY JSON keys action, app_name, target_text, input_text, response. Allowed actions: open_app, back, home, scroll_down, scroll_up, click_text, type_text, describe_screen, none. Use click_text only when a matching visible clickable element exists; set target_text to its exact visible label or accessibility description. Use type_text only when the user explicitly dictates text; put only that dictated text in input_text. Use describe_screen for questions about visible screen contents or where controls are; give a concise grounded answer in response. Never invent elements not present in the screen tree. Never propose messaging, calls, payments, deleting data, security changes or other sensitive actions. For unclear requests use action none and explain briefly in response. You only propose; Android executes after user approval."""
                    ))
                    .put(JSONObject().put("role", "user").put("content", "User command: " + command + "\\n\\nCurrent screen accessibility tree:\\n" + screenSnapshot))
                val payload = JSONObject()
                    .put("model", "openai/gpt-oss-20b")
                    .put("messages", messages)
                    .put("temperature", 0)
                    .put("max_tokens", 120)
                val response = postJson("$workerUrl/api/chat/completions", token, payload)
                val answer = response.getJSONArray("choices")
                    .getJSONObject(0).getJSONObject("message").getString("content")
                val jsonText = answer.substringAfter("{", "").substringBeforeLast("}", "")
                val parsed = JSONObject("{$jsonText}")
                runOnUiThread {
                    pendingAction = parsed
                    val action = parsed.optString("action", "none")
                    val app = parsed.optString("app_name", "")
                    val target = parsed.optString("target_text", "")
                    val responseText = parsed.optString("response", "")
                    if (action == "describe_screen") {
                        pending.text = responseText.ifBlank { "I can only describe elements exposed by Android accessibility." }
                        confirmButton.isEnabled = false
                    } else if (action == "none" || action !in setOf("open_app", "back", "home", "scroll_down", "scroll_up", "click_text", "type_text")) {
                        pending.text = responseText.ifBlank { "I couldn't safely identify that command. Try again." }
                        confirmButton.isEnabled = false
                    } else {
                        pending.text = when (action) {
                            "open_app" -> "Proposed: Open $app"
                            "click_text" -> "Proposed: Click visible element '$target'"
                            "type_text" -> "Proposed: Type dictated text into the first visible text field"
                            else -> "Proposed: ${action.replace('_', ' ')}"
                        }
                        confirmButton.isEnabled = true
                    }
                    status.text = "Screen checked by Groq. Review before approving."
                    listenButton.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setOrbState("error")
                    speakReply("I could not connect to JARVIS. Please check your internet connection.")
                    listenButton.isEnabled = true
                }
            }
        }
    }

    private fun postJson(endpoint: String, token: String, body: JSONObject): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val responseText = stream.bufferedReader().use { it.readText() }
        connection.disconnect()
        if (code !in 200..299) throw IllegalStateException("Worker HTTP $code: $responseText")
        return JSONObject(responseText)
    }

    private fun executeApprovedAction() {
        val action = pendingAction.optString("action")
        if (action == "open_app") {
            val requested = pendingAction.optString("app_name").trim()
            val match = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
                .map { app -> app to app.loadLabel(packageManager).toString() }
                .firstOrNull { (_, label) ->
                    label.equals(requested, ignoreCase = true) ||
                        label.contains(requested, ignoreCase = true) ||
                        requested.contains(label, ignoreCase = true)
                }
            val launch = match?.let { packageManager.getLaunchIntentForPackage(it.first.packageName) }
            if (launch == null) {
                status.text = "Couldn't find an installed app matching: $requested"
            } else {
                startActivity(launch)
                status.text = "Opened ${match.second}."
            }
        } else {
            val service = PhoneControlService.active
            if (service == null) {
                status.text = "Enable JARVIS Phone Control in Android Accessibility settings first."
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                return
            }
            val success = when (action) {
                "click_text" -> service.clickByLabel(pendingAction.optString("target_text"))
                "type_text" -> service.typeIntoFocusedOrFirstField(pendingAction.optString("input_text"))
                else -> service.runApprovedAction(action)
            }
            status.text = if (success) "Approved action completed." else "Action couldn't be completed; check that the target is visible."
        }
        pendingAction = JSONObject()
        pending.text = "No action waiting for approval."
        confirmButton.isEnabled = false
    }

    private fun checkWorker() {
        executor.execute {
            try {
                val connection = (URL("$workerUrl/health").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                }
                val responseText = connection.inputStream.bufferedReader().use { it.readText() }
                connection.disconnect()
                val configured = JSONObject(responseText).optBoolean("configured")
                runOnUiThread {
                    status.text = if (configured) "Worker online and secrets configured." else "Worker online, but add both Cloudflare secrets."
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Worker check failed: ${e.message}" }
            }
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
