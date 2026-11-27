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
            setPadding(24, 24, 24, 24)
            setBackgroundColor(0xFF0B1020.toInt())
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)

        fun heading(text: String, size: Float = 20f) {
            content.addView(TextView(this).apply {
                this.text = text
                textSize = size
                setTextColor(0xFFF3F6FF.toInt())
                setPadding(0, 12, 0, 10)
            })
        }
        fun addButton(text: String, action: () -> Unit): Button {
            val b = Button(this).apply {
                this.text = text
                setOnClickListener { action() }
            }
            content.addView(b, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            return b
        }

        heading("JARVIS", 30f)
        heading("Groq-powered phone voice control", 15f)
        status = TextView(this).apply {
            text = "Setup required: save your private Worker token."
            textSize = 14f
            setTextColor(0xFFB9C7E8.toInt())
        }
        content.addView(status)

        heading("Private connection token", 16f)
        tokenInput = EditText(this).apply {
            hint = "Paste JARVIS_CLIENT_TOKEN"
            setSingleLine(true)
            inputType = 0x00000081
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA8C7.toInt())
        }
        content.addView(tokenInput, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        addButton("Save token securely") {
            val token = tokenInput.text.toString().trim()
            if (token.isEmpty()) {
                Toast.makeText(this, "Enter the Worker client token first.", Toast.LENGTH_SHORT).show()
            } else {
                SecretStore.save(this, token)
                status.text = "Token saved using Android Keystore-backed encryption."
                Toast.makeText(this, "Saved on this device.", Toast.LENGTH_SHORT).show()
            }
        }

        heading("Voice command", 16f)
        commandInput = EditText(this).apply {
            hint = "Example: Open YouTube / Go back / Scroll down"
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA8C7.toInt())
        }
        content.addView(commandInput, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        languageButton = addButton("Language: English (tap to switch to Tamil)") {
            language = if (language == "en-IN") "ta-IN" else "en-IN"
            languageButton.text = if (language == "en-IN") {
                "Language: English (tap to switch to Tamil)"
            } else {
                "Language: தமிழ் (tap to switch to English)"
            }
        }
        listenButton = addButton("Listen") { startListening() }
        addButton("Understand command with Groq") { understand(commandInput.text.toString()) }

        heading("Approval", 16f)
        pending = TextView(this).apply {
            text = "No action waiting for approval."
            textSize = 15f
            setTextColor(0xFFF3F6FF.toInt())
            setPadding(0, 12, 0, 12)
        }
        content.addView(pending)
        confirmButton = addButton("Approve and execute") { executeApprovedAction() }
        confirmButton.isEnabled = false
        addButton("Cancel action") {
            pendingAction = JSONObject()
            pending.text = "Action cancelled."
            confirmButton.isEnabled = false
        }
        addButton("Enable JARVIS phone controls") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addButton("Check Worker connection") { checkWorker() }

        heading("Safety", 16f)
        content.addView(TextView(this).apply {
            text = "JARVIS proposes actions; you approve each one. This first version supports opening apps, Back, Home and scrolling only. No background listening, messaging, calls, payments or destructive actions."
            textSize = 13f
            setTextColor(0xFFB9C7E8.toInt())
        })

        val orbStart = Button(this).apply {
            text = "Enable floating JARVIS Orb"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    Toast.makeText(this@MainActivity, "Allow display over other apps, then return and tap Enable again.", Toast.LENGTH_LONG).show()
                } else {
                    startService(Intent(this@MainActivity, FloatingOrbService::class.java))
                    Toast.makeText(this@MainActivity, "Floating JARVIS Orb enabled.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        val orbStop = Button(this).apply {
            text = "Disable floating JARVIS Orb"
            setOnClickListener { stopService(Intent(this@MainActivity, FloatingOrbService::class.java)) }
        }
        root.addView(orbStart, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        root.addView(orbStop, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Speech recognition is unavailable on this device."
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
            override fun onReadyForSpeech(params: Bundle?) { status.text = "Listening…" }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { status.text = "Processing speech…" }
            override fun onError(error: Int) {
                status.text = "Speech recognition error ($error). Try again."
                listenButton.isEnabled = true
                recognizer.destroy()
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                commandInput.setText(spoken)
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
            status.text = "Speak or type a command first."
            return
        }
        val token = SecretStore.read(this)
        if (token.isBlank()) {
            status.text = "Save your JARVIS_CLIENT_TOKEN first."
            return
        }
        status.text = "Groq is understanding your command…"
        listenButton.isEnabled = false
        executor.execute {
            try {
                val screen = PhoneControlService.active?.screenContext()
                    ?: "Accessibility service is not enabled; screen elements cannot be inspected yet."
                val messages = JSONArray()
                    .put(JSONObject().put("role", "system").put(
                        "content",
                        """You are JARVIS, a safe Android screen assistant. Understand English, Tamil and Tanglish. You receive the user's command and the current screen's accessibility tree. Return ONLY JSON keys action, app_name, target_text, input_text, response. Allowed actions: open_app, back, home, scroll_down, scroll_up, click_text, type_text, describe_screen, none. Use click_text only when a matching visible clickable element exists; set target_text to its exact visible label or accessibility description. Use type_text only when the user explicitly dictates text; put only that dictated text in input_text. Use describe_screen for questions about visible screen contents or where controls are; give a concise grounded answer in response. Never invent elements not present in the screen tree. Never propose messaging, calls, payments, deleting data, security changes or other sensitive actions. For unclear requests use action none and explain briefly in response. You only propose; Android executes after user approval."""
                    ))
                    .put(JSONObject().put("role", "user").put("content", "User command: " + command + "\\n\\nCurrent screen accessibility tree:\\n" + screen))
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
                    status.text = "Groq error: ${e.message ?: "request failed"}"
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
        super.onDestroy()
    }
}
