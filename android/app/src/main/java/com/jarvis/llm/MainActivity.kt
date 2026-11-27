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
        val bg = 0xFF070B14.toInt()
        val panel = 0xFF111A2A.toInt()
        val blue = 0xFF55C8FF.toInt()
        val muted = 0xFF9AABC4.toInt()
        val white = 0xFFF2F7FF.toInt()
        fun rounded(color: Int, stroke: Int = 0): android.graphics.drawable.GradientDrawable =
            android.graphics.drawable.GradientDrawable().apply {
                setColor(color)
                cornerRadius = 24f
                if (stroke != 0) setStroke(1, stroke)
            }
        fun styleButton(button: Button, primary: Boolean = false) {
            button.setTextColor(if (primary) 0xFF06111D.toInt() else white)
            button.textSize = 14f
            button.isAllCaps = false
            button.background = rounded(if (primary) blue else 0xFF1A2940.toInt(), if (primary) 0 else 0xFF2A405D.toInt())
            button.setPadding(18, 14, 18, 14)
            button.minHeight = 52
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 14)
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { clipToPadding = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 16)
        }
        scroll.addView(content)

        fun label(text: String, size: Float = 13f, color: Int = muted, bold: Boolean = false) {
            content.addView(TextView(this).apply {
                this.text = text
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(2, 10, 2, 8)
            })
        }
        fun section(title: String, subtitle: String? = null) {
            label(title, 17f, white, true)
            if (subtitle != null) label(subtitle, 12f, muted)
        }
        fun addButton(text: String, primary: Boolean = false, action: () -> Unit): Button {
            val b = Button(this).apply {
                this.text = text
                styleButton(this, primary)
                setOnClickListener { action() }
            }
            content.addView(b, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            return b
        }
        fun gap(height: Int = 10) {
            content.addView(android.view.View(this), LinearLayout.LayoutParams(1, height))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(this).apply {
            text = "JARVIS"
            textSize = 27f
            setTextColor(white)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(TextView(this).apply {
            text = "● GROQ LINK"
            textSize = 11f
            setTextColor(0xFF72E6B0.toInt())
            setPadding(10, 8, 10, 8)
            background = rounded(0xFF102B2A.toInt())
        })
        content.addView(top)
        label("PERSONAL AI • VOICE & DEVICE CONTROL", 10f, muted, true)
        gap(12)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(20, 24, 20, 22)
            background = rounded(0xFF101F35.toInt(), 0xFF245078.toInt())
        }
        hero.addView(TextView(this).apply {
            text = "◉"
            textSize = 64f
            setTextColor(blue)
            gravity = android.view.Gravity.CENTER
        })
        hero.addView(TextView(this).apply {
            text = "Ready when you are"
            textSize = 21f
            setTextColor(white)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
        })
        hero.addView(TextView(this).apply {
            text = "Tap the microphone and speak naturally"
            textSize = 12f
            setTextColor(muted)
            gravity = android.view.Gravity.CENTER
            setPadding(0, 6, 0, 14)
        })
        content.addView(hero)
        gap(14)

        status = TextView(this).apply {
            text = "Setup required · Save your private Worker token"
            textSize = 12f
            setTextColor(blue)
            setPadding(14, 12, 14, 12)
            background = rounded(0xFF102033.toInt())
        }
        content.addView(status)
        gap(8)

        section("Talk to JARVIS", "English and Tamil voice recognition")
        commandInput = EditText(this).apply {
            hint = "Ask JARVIS or type a command…"
            setTextColor(white)
            setHintTextColor(muted)
            textSize = 15f
            setPadding(16, 14, 16, 14)
            background = rounded(panel, 0xFF2A405D.toInt())
        }
        content.addView(commandInput, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        gap(8)
        languageButton = addButton("Language · English (tap to switch to Tamil)") {
            language = if (language == "en-IN") "ta-IN" else "en-IN"
            languageButton.text = if (language == "en-IN") "Language · English" else "Language · தமிழ்"
        }
        listenButton = addButton("◉  Start listening", true) { startListening() }
        addButton("Send command to Groq") { understand(commandInput.text.toString()) }
        gap(8)

        section("Action approval", "Nothing happens on your phone without your approval")
        pending = TextView(this).apply {
            text = "No action waiting for approval."
            textSize = 14f
            setTextColor(white)
            setPadding(16, 16, 16, 16)
            background = rounded(panel, 0xFF2A405D.toInt())
        }
        content.addView(pending)
        gap(8)
        confirmButton = addButton("✓  Approve and execute", true) { executeApprovedAction() }
        confirmButton.isEnabled = false
        addButton("Cancel proposed action") {
            pendingAction = JSONObject()
            pending.text = "Action cancelled."
            confirmButton.isEnabled = false
        }
        gap(8)

        section("Quick controls")
        addButton("Enable phone controls") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addButton("Check Groq connection") { checkWorker() }

        section("Floating assistant")
        addButton("Enable floating JARVIS orb") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this@MainActivity)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                Toast.makeText(this@MainActivity, "Allow display over other apps, then return and tap Enable again.", Toast.LENGTH_LONG).show()
            } else {
                startService(Intent(this@MainActivity, FloatingOrbService::class.java))
                Toast.makeText(this@MainActivity, "Floating JARVIS Orb enabled.", Toast.LENGTH_SHORT).show()
            }
        }
        addButton("Disable floating JARVIS orb") {
            stopService(Intent(this@MainActivity, FloatingOrbService::class.java))
        }
        gap(8)

        section("Private connection", "Your client token is encrypted on this device")
        tokenInput = EditText(this).apply {
            hint = "JARVIS_CLIENT_TOKEN"
            setSingleLine(true)
            inputType = 0x00000081
            setTextColor(white)
            setHintTextColor(muted)
            textSize = 14f
            setPadding(16, 14, 16, 14)
            background = rounded(panel, 0xFF2A405D.toInt())
        }
        content.addView(tokenInput, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        addButton("Save token securely") {
            val token = tokenInput.text.toString().trim()
            if (token.isEmpty()) {
                Toast.makeText(this, "Enter the Worker client token first.", Toast.LENGTH_SHORT).show()
            } else {
                SecretStore.save(this, token)
                status.text = "Secure token saved · Worker connection ready to check"
                Toast.makeText(this, "Saved on this device.", Toast.LENGTH_SHORT).show()
            }
        }

        label("SAFETY  ·  JARVIS proposes actions; you approve each one. Screen access is limited to elements exposed by Android Accessibility. No background listening, messaging, calls, payments or destructive actions.", 11f, muted)
        root.addView(scroll, LinearLayout.LayoutParams.MATCH_PARENT, 0.0f.let { LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) })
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
